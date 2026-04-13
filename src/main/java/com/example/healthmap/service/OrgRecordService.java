package com.example.healthmap.service;

import com.example.healthmap.config.AmapProperties;
import com.example.healthmap.dto.BatchReGeocodeResponse;
import com.example.healthmap.dto.MapPointResponse;
import com.example.healthmap.dto.OrgRecordResponse;
import com.example.healthmap.entity.GeocodeStatus;
import com.example.healthmap.entity.HealthOrgRecord;
import com.example.healthmap.exception.ResourceNotFoundException;
import com.example.healthmap.repository.HealthOrgRecordRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;

@Service
public class OrgRecordService {

    private static final int MAX_BATCH_RETRY_LIMIT = 200;

    private final HealthOrgRecordRepository repository;
    private final AmapGeocodingService geocodingService;
    private final AmapProperties amapProperties;

    public OrgRecordService(
            HealthOrgRecordRepository repository,
            AmapGeocodingService geocodingService,
            AmapProperties amapProperties
    ) {
        this.repository = repository;
        this.geocodingService = geocodingService;
        this.amapProperties = amapProperties;
    }

    public List<OrgRecordResponse> getAllRecords() {
        return repository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::toOrgRecordResponse)
                .toList();
    }

    public OrgRecordResponse getRecord(Long id) {
        return toOrgRecordResponse(getRecordEntity(id));
    }

    public List<MapPointResponse> getMapData(Long minCount, Long maxCount) {
        if (minCount != null && minCount < 0) {
            throw new IllegalArgumentException("最小人数不能小于 0。");
        }
        if (maxCount != null && maxCount < 0) {
            throw new IllegalArgumentException("最大人数不能小于 0。");
        }
        if (minCount != null && maxCount != null && minCount > maxCount) {
            throw new IllegalArgumentException("最小人数不能大于最大人数。");
        }

        return repository.findMapRecords(GeocodeStatus.SUCCESS, minCount, maxCount)
                .stream()
                .map(this::toMapPointResponse)
                .toList();
    }

    public List<OrgRecordResponse> getFailedRecords() {
        return repository.findByGeocodeStatusOrderByCreatedAtDesc(GeocodeStatus.FAILED)
                .stream()
                .map(this::toOrgRecordResponse)
                .toList();
    }

    public OrgRecordResponse reGeocode(Long id) {
        HealthOrgRecord record = getRecordEntity(id);
        reGeocodeRecord(record, "已手动触发重新编码。");
        return toOrgRecordResponse(record);
    }

    public BatchReGeocodeResponse batchReGeocodeFailed(Integer limit) {
        int effectiveLimit = normalizeBatchLimit(limit);
        List<HealthOrgRecord> failedRecords = repository.findByGeocodeStatusOrderByCreatedAtDesc(
                GeocodeStatus.FAILED,
                PageRequest.of(0, effectiveLimit)
        );

        int attemptedCount = 0;
        int successCount = 0;
        int failedCount = 0;
        boolean stoppedByQuota = false;
        String finalMessage = "批量重新编码完成。";

        for (HealthOrgRecord record : failedRecords) {
            attemptedCount++;
            AmapGeocodingService.GeocodeResult result = reGeocodeRecord(record, "已执行批量重新编码。");
            if (result.isSuccess()) {
                successCount++;
            } else {
                failedCount++;
            }

            if (result.isQuotaLimited()) {
                stoppedByQuota = true;
                finalMessage = "批量重新编码提前停止：高德接口触发限流，请稍后再试。";
                break;
            }
        }

        int skippedCount = Math.max(0, failedRecords.size() - attemptedCount);
        return new BatchReGeocodeResponse(
                effectiveLimit,
                attemptedCount,
                successCount,
                failedCount,
                skippedCount,
                stoppedByQuota,
                finalMessage
        );
    }

    public OrgRecordResponse updateManualAddress(Long id, String manualAddress) {
        HealthOrgRecord record = getRecordEntity(id);
        record.setManualAddress(normalizeManualAddress(manualAddress));
        record.setGeocodeMessage("手工地址已保存，请重新编码以刷新坐标。");
        repository.save(record);
        return toOrgRecordResponse(record);
    }

    public OrgRecordResponse updateManualAddressAndReGeocode(Long id, String manualAddress) {
        HealthOrgRecord record = getRecordEntity(id);
        record.setManualAddress(normalizeManualAddress(manualAddress));
        reGeocodeRecord(record, "手工地址已保存，并已重新编码。");
        return toOrgRecordResponse(record);
    }

    public long deleteAll() {
        long count = repository.count();
        repository.deleteAllInBatch();
        return count;
    }

    private AmapGeocodingService.GeocodeResult reGeocodeRecord(HealthOrgRecord record, String extraMessage) {
        AmapGeocodingService.GeocodeResult result = findReusableSuccessfulRecord(record)
                .map(source -> AmapGeocodingService.GeocodeResult.success(
                        source.getResolvedAddress(),
                        source.getLongitude(),
                        source.getLatitude(),
                        "复用数据库中已有的成功坐标，无需再次请求高德接口。",
                        geocodingService.buildCacheKey(record.getOrgName(), record.getInputAddress(), record.getManualAddress()),
                        source.getResolvedAddress()
                ))
                .orElseGet(() -> geocodingService.geocode(
                        record.getOrgName(),
                        record.getInputAddress(),
                        record.getManualAddress()
                ));

        geocodingService.applyGeocodeResult(record, result, extraMessage);
        repository.save(record);
        return result;
    }

    private Optional<HealthOrgRecord> findReusableSuccessfulRecord(HealthOrgRecord record) {
        if (StringUtils.hasText(record.getManualAddress())) {
            Optional<HealthOrgRecord> manualMatch = repository
                    .findTopByGeocodeStatusAndManualAddressAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
                            GeocodeStatus.SUCCESS,
                            record.getManualAddress().trim()
                    );
            if (manualMatch.isPresent() && !manualMatch.get().getId().equals(record.getId())) {
                return manualMatch;
            }
        }

        if (StringUtils.hasText(record.getInputAddress())) {
            Optional<HealthOrgRecord> inputMatch = repository
                    .findTopByGeocodeStatusAndInputAddressAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
                            GeocodeStatus.SUCCESS,
                            record.getInputAddress().trim()
                    );
            if (inputMatch.isPresent() && !inputMatch.get().getId().equals(record.getId())) {
                return inputMatch;
            }
        }

        if (StringUtils.hasText(record.getOrgName())) {
            Optional<HealthOrgRecord> nameMatch = repository
                    .findTopByGeocodeStatusAndOrgNameAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
                            GeocodeStatus.SUCCESS,
                            record.getOrgName().trim()
                    );
            if (nameMatch.isPresent() && !nameMatch.get().getId().equals(record.getId())) {
                return nameMatch;
            }
        }

        return Optional.empty();
    }

    private int normalizeBatchLimit(Integer limit) {
        int defaultLimit = Math.max(1, amapProperties.getBatchRetryDefaultLimit());
        int effectiveLimit = limit == null ? defaultLimit : limit;
        if (effectiveLimit < 1) {
            throw new IllegalArgumentException("批量重新编码条数必须大于 0。");
        }
        return Math.min(effectiveLimit, MAX_BATCH_RETRY_LIMIT);
    }

    private HealthOrgRecord getRecordEntity(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("未找到 ID 为 " + id + " 的记录。"));
    }

    private String normalizeManualAddress(String manualAddress) {
        if (!StringUtils.hasText(manualAddress)) {
            return null;
        }
        return manualAddress.trim();
    }

    private OrgRecordResponse toOrgRecordResponse(HealthOrgRecord record) {
        return new OrgRecordResponse(
                record.getId(),
                record.getOrgCode(),
                record.getOrgName(),
                record.getCheckupCount(),
                record.getInputAddress(),
                record.getManualAddress(),
                record.getResolvedAddress(),
                record.getLongitude(),
                record.getLatitude(),
                record.getGeocodeStatus(),
                record.getGeocodeMessage(),
                record.getSourceFileName(),
                record.getCreatedAt(),
                record.getUpdatedAt()
        );
    }

    private MapPointResponse toMapPointResponse(HealthOrgRecord record) {
        return new MapPointResponse(
                record.getId(),
                record.getOrgCode(),
                record.getOrgName(),
                record.getCheckupCount(),
                record.getResolvedAddress(),
                record.getLongitude(),
                record.getLatitude()
        );
    }
}
