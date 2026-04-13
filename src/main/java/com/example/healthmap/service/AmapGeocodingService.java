package com.example.healthmap.service;

import com.example.healthmap.config.AmapProperties;
import com.example.healthmap.entity.GeocodeStatus;
import com.example.healthmap.entity.HealthOrgRecord;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AmapGeocodingService {

    private static final Logger log = LoggerFactory.getLogger(AmapGeocodingService.class);

    private final RestTemplate restTemplate;
    private final AmapProperties amapProperties;

    private final Object requestThrottleLock = new Object();
    private final Map<String, GeocodeResult> successCache = new ConcurrentHashMap<>();
    private long lastRequestAt = 0L;

    public AmapGeocodingService(RestTemplate restTemplate, AmapProperties amapProperties) {
        this.restTemplate = restTemplate;
        this.amapProperties = amapProperties;
    }

    public GeocodeResult geocode(String orgName, String inputAddress, String manualAddress) {
        String target = resolveTargetAddress(orgName, inputAddress, manualAddress);
        if (!StringUtils.hasText(target)) {
            return GeocodeResult.failed("缺少可用于地理编码的单位名称或地址。", FailureType.NO_INPUT, true, null, null);
        }

        if (!isConfiguredKey(amapProperties.getWebServiceKey())) {
            return GeocodeResult.failed("高德 Web Service Key 未配置。", FailureType.CONFIG, false, null, null);
        }

        String cacheKey = buildCacheKey(orgName, inputAddress, manualAddress);
        GeocodeResult cached = successCache.get(cacheKey);
        if (cached != null) {
            return cached.withMessage("命中运行期缓存，无需重复调用高德接口。");
        }

        List<String> queries = buildQueryCandidates(target);
        List<String> failureMessages = new ArrayList<>();
        for (String query : queries) {
            GeocodeResult result = requestGeocodeWithRetry(query, cacheKey);
            if (result.isSuccess()) {
                successCache.put(cacheKey, result);
                return result;
            }

            if (StringUtils.hasText(result.message())) {
                failureMessages.add(result.message());
            }

            if (result.isQuotaLimited() || result.failureType() == FailureType.CONFIG) {
                return result;
            }
        }

        String message = failureMessages.isEmpty()
                ? "未找到匹配的地理编码结果。"
                : String.join("；", deduplicateMessages(failureMessages));
        return GeocodeResult.failed(message, FailureType.NO_MATCH, true, cacheKey, null);
    }

    public void applyGeocodeResult(HealthOrgRecord record, GeocodeResult result, String extraMessage) {
        if (result.status() == GeocodeStatus.SUCCESS) {
            record.setGeocodeStatus(GeocodeStatus.SUCCESS);
            record.setResolvedAddress(result.resolvedAddress());
            record.setLongitude(result.longitude());
            record.setLatitude(result.latitude());
        } else {
            record.setGeocodeStatus(GeocodeStatus.FAILED);
            record.clearResolvedLocation();
        }
        record.setGeocodeMessage(joinMessages(result.message(), extraMessage));
    }

    public String buildCacheKey(String orgName, String inputAddress, String manualAddress) {
        String target = resolveTargetAddress(orgName, inputAddress, manualAddress);
        return normalizeText(target);
    }

    private GeocodeResult requestGeocodeWithRetry(String query, String cacheKey) {
        int maxAttempts = Math.max(1, amapProperties.getQpsRetryCount() + 1);

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            throttleBeforeRequest();
            try {
                ResponseEntity<JsonNode> response = restTemplate.getForEntity(buildRequestUri(query), JsonNode.class);
                JsonNode root = response.getBody();
                if (!response.getStatusCode().is2xxSuccessful() || root == null) {
                    return GeocodeResult.failed(
                            "高德地理编码请求失败，HTTP 状态码：" + response.getStatusCode().value() + "。",
                            FailureType.TEMPORARY,
                            false,
                            cacheKey,
                            query
                    );
                }

                String status = root.path("status").asText();
                String info = root.path("info").asText("高德返回了未知错误。");
                String infoCode = root.path("infocode").asText("");
                if (!"1".equals(status)) {
                    if (isQpsLimit(info, infoCode)) {
                        if (attempt < maxAttempts) {
                            sleepQuietly(amapProperties.getQpsRetryBackoffMs() * attempt);
                            continue;
                        }
                        return GeocodeResult.failed(
                                "高德地理编码失败：访问频率过高，已触发 QPS 限流。请稍后批量重试，或降低重试批量。",
                                FailureType.QUOTA_LIMIT,
                                false,
                                cacheKey,
                                query
                        );
                    }

                    return GeocodeResult.failed(
                            mapAmapFailureMessage(info, infoCode),
                            mapFailureType(info, infoCode),
                            isCacheableFailure(info, infoCode),
                            cacheKey,
                            query
                    );
                }

                JsonNode geocodes = root.path("geocodes");
                if (!geocodes.isArray() || geocodes.isEmpty()) {
                    return GeocodeResult.failed(
                            "未找到匹配的地理编码结果，查询词：" + query,
                            FailureType.NO_MATCH,
                            true,
                            cacheKey,
                            query
                    );
                }

                JsonNode selected = selectBestCandidate(geocodes);
                String location = selected.path("location").asText("");
                String[] locationParts = location.split(",");
                if (locationParts.length != 2) {
                    return GeocodeResult.failed(
                            "高德返回的坐标格式无效，查询词：" + query,
                            FailureType.INVALID_RESPONSE,
                            false,
                            cacheKey,
                            query
                    );
                }

                BigDecimal longitude = new BigDecimal(locationParts[0].trim());
                BigDecimal latitude = new BigDecimal(locationParts[1].trim());
                String formattedAddress = selected.path("formatted_address").asText(query);
                return GeocodeResult.success(
                        formattedAddress,
                        longitude,
                        latitude,
                        "地理编码成功，查询词：" + query,
                        cacheKey,
                        query
                );
            } catch (NumberFormatException ex) {
                log.warn("高德坐标解析失败，query={}", query, ex);
                return GeocodeResult.failed(
                        "高德返回的坐标无法解析，查询词：" + query,
                        FailureType.INVALID_RESPONSE,
                        false,
                        cacheKey,
                        query
                );
            } catch (RestClientException ex) {
                log.warn("高德请求异常，query={}", query, ex);
                return GeocodeResult.failed(
                        "高德地理编码请求异常：" + ex.getMessage(),
                        FailureType.TEMPORARY,
                        false,
                        cacheKey,
                        query
                );
            }
        }

        return GeocodeResult.failed("地理编码重试后仍未成功。", FailureType.TEMPORARY, false, cacheKey, query);
    }

    private URI buildRequestUri(String query) {
        return UriComponentsBuilder.fromHttpUrl(amapProperties.getGeocodeUrl())
                .queryParam("key", amapProperties.getWebServiceKey())
                .queryParam("address", query)
                .queryParam("city", amapProperties.getCityName())
                .queryParam("output", "JSON")
                .build()
                .encode()
                .toUri();
    }

    private void throttleBeforeRequest() {
        long interval = Math.max(0L, amapProperties.getRequestIntervalMs());
        if (interval == 0L) {
            return;
        }

        synchronized (requestThrottleLock) {
            long now = System.currentTimeMillis();
            long waitMs = interval - (now - lastRequestAt);
            if (waitMs > 0) {
                sleepQuietly(waitMs);
            }
            lastRequestAt = System.currentTimeMillis();
        }
    }

    private List<String> buildQueryCandidates(String target) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        String normalizedTarget = normalizeText(target);
        if (!StringUtils.hasText(normalizedTarget)) {
            return List.of();
        }

        boolean alreadyContainsSuzhou = normalizedTarget.contains("苏州")
                || normalizedTarget.toLowerCase(Locale.ROOT).contains("suzhou");
        String searchPrefix = normalizeText(amapProperties.getSearchPrefix());
        String cityName = normalizeText(amapProperties.getCityName());

        if (alreadyContainsSuzhou) {
            candidates.add(normalizedTarget);
        } else {
            if (StringUtils.hasText(searchPrefix)) {
                candidates.add(searchPrefix + " " + normalizedTarget);
            }
            if (StringUtils.hasText(cityName)) {
                candidates.add(cityName + normalizedTarget);
                candidates.add(cityName + " " + normalizedTarget);
            }
            candidates.add(normalizedTarget);
        }

        String simplified = simplifyQuery(normalizedTarget);
        if (StringUtils.hasText(simplified)) {
            if (alreadyContainsSuzhou) {
                candidates.add(simplified);
            } else {
                if (StringUtils.hasText(searchPrefix)) {
                    candidates.add(searchPrefix + " " + simplified);
                }
                if (StringUtils.hasText(cityName)) {
                    candidates.add(cityName + simplified);
                }
                candidates.add(simplified);
            }
        }

        return new ArrayList<>(candidates);
    }

    private String simplifyQuery(String value) {
        String simplified = normalizeText(value)
                .replace("（", "(")
                .replace("）", ")")
                .replaceAll("[()]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return simplified.equals(value) ? null : simplified;
    }

    private JsonNode selectBestCandidate(JsonNode candidates) {
        List<JsonNode> suzhouMatches = new ArrayList<>();
        for (JsonNode candidate : candidates) {
            if (isSuzhouCandidate(candidate)) {
                suzhouMatches.add(candidate);
            }
        }
        return suzhouMatches.isEmpty() ? candidates.get(0) : suzhouMatches.get(0);
    }

    private boolean isSuzhouCandidate(JsonNode candidate) {
        String merged = (candidate.path("formatted_address").asText("")
                + " " + candidate.path("province").asText("")
                + " " + candidate.path("city").asText("")
                + " " + candidate.path("district").asText(""))
                .toLowerCase(Locale.ROOT);
        return merged.contains("苏州") || merged.contains("suzhou");
    }

    private String resolveTargetAddress(String orgName, String inputAddress, String manualAddress) {
        if (StringUtils.hasText(manualAddress)) {
            return manualAddress.trim();
        }
        if (StringUtils.hasText(inputAddress)) {
            return inputAddress.trim();
        }
        return StringUtils.hasText(orgName) ? orgName.trim() : null;
    }

    private boolean isConfiguredKey(String key) {
        return StringUtils.hasText(key)
                && !key.contains("replace-with-your")
                && !key.contains("请替换");
    }

    private boolean isQpsLimit(String info, String infoCode) {
        String merged = (info + " " + infoCode).toUpperCase(Locale.ROOT);
        return merged.contains("CUQPS_HAS_EXCEEDED_THE_LIMIT")
                || merged.contains("QPS")
                || merged.contains("TOO_FREQUENT");
    }

    private FailureType mapFailureType(String info, String infoCode) {
        String merged = (info + " " + infoCode).toUpperCase(Locale.ROOT);
        if (merged.contains("INVALID_USER_KEY") || merged.contains("SERVICE_NOT_AVAILABLE")) {
            return FailureType.CONFIG;
        }
        if (merged.contains("DAILY_QUERY_OVER_LIMIT") || merged.contains("USER_DAILY_QUERY_OVER_LIMIT")) {
            return FailureType.QUOTA_LIMIT;
        }
        if (merged.contains("ENGINE_RESPONSE_DATA_ERROR")) {
            return FailureType.NO_MATCH;
        }
        return FailureType.TEMPORARY;
    }

    private boolean isCacheableFailure(String info, String infoCode) {
        FailureType failureType = mapFailureType(info, infoCode);
        return failureType == FailureType.NO_MATCH;
    }

    private String mapAmapFailureMessage(String info, String infoCode) {
        String merged = (info + " " + infoCode).toUpperCase(Locale.ROOT);
        if (merged.contains("INVALID_USER_KEY")) {
            return "高德地理编码失败：Key 无效，请检查控制台配置。";
        }
        if (merged.contains("SERVICE_NOT_AVAILABLE")) {
            return "高德地理编码失败：当前 Key 未开通所需服务。";
        }
        if (merged.contains("DAILY_QUERY_OVER_LIMIT") || merged.contains("USER_DAILY_QUERY_OVER_LIMIT")) {
            return "高德地理编码失败：当日配额已用完，请明日重试或更换可用 Key。";
        }
        if (merged.contains("ENGINE_RESPONSE_DATA_ERROR")) {
            return "高德地理编码失败：该单位名称过于模糊，建议补充更精确的手工地址。";
        }
        return "高德地理编码失败：" + info;
    }

    private List<String> deduplicateMessages(List<String> messages) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String message : messages) {
            if (StringUtils.hasText(message)) {
                ordered.add(message.trim());
            }
        }
        return new ArrayList<>(ordered);
    }

    private String normalizeText(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.replaceAll("\\s+", " ").trim();
    }

    private String joinMessages(String first, String second) {
        List<String> parts = new ArrayList<>();
        if (StringUtils.hasText(first)) {
            parts.add(first.trim());
        }
        if (StringUtils.hasText(second)) {
            parts.add(second.trim());
        }
        return String.join(" | ", parts);
    }

    private void sleepQuietly(long waitMs) {
        if (waitMs <= 0) {
            return;
        }
        try {
            Thread.sleep(waitMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    public enum FailureType {
        NONE,
        NO_INPUT,
        CONFIG,
        QUOTA_LIMIT,
        NO_MATCH,
        INVALID_RESPONSE,
        TEMPORARY
    }

    public record GeocodeResult(
            GeocodeStatus status,
            String resolvedAddress,
            BigDecimal longitude,
            BigDecimal latitude,
            String message,
            FailureType failureType,
            boolean cacheable,
            String cacheKey,
            String queryUsed
    ) {
        public static GeocodeResult success(
                String resolvedAddress,
                BigDecimal longitude,
                BigDecimal latitude,
                String message,
                String cacheKey,
                String queryUsed
        ) {
            return new GeocodeResult(
                    GeocodeStatus.SUCCESS,
                    resolvedAddress,
                    longitude,
                    latitude,
                    message,
                    FailureType.NONE,
                    true,
                    cacheKey,
                    queryUsed
            );
        }

        public static GeocodeResult failed(
                String message,
                FailureType failureType,
                boolean cacheable,
                String cacheKey,
                String queryUsed
        ) {
            return new GeocodeResult(
                    GeocodeStatus.FAILED,
                    null,
                    null,
                    null,
                    message,
                    failureType,
                    cacheable,
                    cacheKey,
                    queryUsed
            );
        }

        public boolean isSuccess() {
            return status == GeocodeStatus.SUCCESS;
        }

        public boolean isQuotaLimited() {
            return failureType == FailureType.QUOTA_LIMIT;
        }

        public GeocodeResult withMessage(String newMessage) {
            return new GeocodeResult(
                    status,
                    resolvedAddress,
                    longitude,
                    latitude,
                    newMessage,
                    failureType,
                    cacheable,
                    cacheKey,
                    queryUsed
            );
        }
    }
}
