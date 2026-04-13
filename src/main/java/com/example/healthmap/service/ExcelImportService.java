package com.example.healthmap.service;

import com.example.healthmap.dto.ImportResultResponse;
import com.example.healthmap.entity.GeocodeStatus;
import com.example.healthmap.entity.HealthOrgRecord;
import com.example.healthmap.repository.HealthOrgRecordRepository;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

@Service
public class ExcelImportService {

    private final HealthOrgRecordRepository repository;
    private final AmapGeocodingService geocodingService;

    public ExcelImportService(HealthOrgRecordRepository repository, AmapGeocodingService geocodingService) {
        this.repository = repository;
        this.geocodingService = geocodingService;
    }

    public ImportResultResponse importExcel(MultipartFile file) {
        validateFile(file);

        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = findFirstValidSheet(workbook);
            if (sheet == null) {
                throw new IllegalArgumentException("Excel 中未找到包含有效数据的工作表。");
            }

            DataFormatter formatter = new DataFormatter();
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            int totalRows = 0;
            int successCount = 0;
            int failedCount = 0;
            long totalCheckupCount = 0L;

            Map<String, AmapGeocodingService.GeocodeResult> importCache = new HashMap<>();
            boolean quotaLimited = false;

            for (Row row : sheet) {
                if (isRowBlank(row, formatter, evaluator) || isHeaderRow(row, formatter, evaluator)) {
                    continue;
                }

                totalRows++;
                ParsedRow parsedRow = parseRow(row, formatter, evaluator);

                HealthOrgRecord record = new HealthOrgRecord();
                record.setOrgCode(parsedRow.orgCode());
                record.setOrgName(parsedRow.orgName());
                record.setCheckupCount(parsedRow.checkupCount());
                record.setInputAddress(parsedRow.inputAddress());
                record.setSourceFileName(file.getOriginalFilename());

                AmapGeocodingService.GeocodeResult result;
                String extraMessage = parsedRow.warningMessage();

                if (!StringUtils.hasText(parsedRow.orgName())) {
                    result = AmapGeocodingService.GeocodeResult.failed(
                            "单位名称为空，已跳过地理编码。",
                            AmapGeocodingService.FailureType.NO_INPUT,
                            true,
                            null,
                            null
                    );
                } else if (quotaLimited) {
                    result = AmapGeocodingService.GeocodeResult.failed(
                            "本次导入过程中已触发高德限流，后续记录未继续请求接口。请稍后批量重新编码，或补充手工地址后再试。",
                            AmapGeocodingService.FailureType.QUOTA_LIMIT,
                            false,
                            geocodingService.buildCacheKey(parsedRow.orgName(), parsedRow.inputAddress(), null),
                            null
                    );
                } else {
                    ResolveOutcome outcome = resolveGeocodeResult(parsedRow, importCache);
                    result = outcome.result();
                    extraMessage = joinMessages(extraMessage, outcome.extraMessage());
                    if (result.isQuotaLimited()) {
                        quotaLimited = true;
                    }
                }

                geocodingService.applyGeocodeResult(record, result, extraMessage);
                repository.save(record);
                totalCheckupCount += parsedRow.checkupCount();

                if (record.getGeocodeStatus() == GeocodeStatus.SUCCESS) {
                    successCount++;
                } else if (record.getGeocodeStatus() == GeocodeStatus.FAILED) {
                    failedCount++;
                }
            }

            return new ImportResultResponse(
                    file.getOriginalFilename(),
                    sheet.getSheetName(),
                    totalRows,
                    successCount,
                    failedCount,
                    totalCheckupCount
            );
        } catch (IOException ex) {
            throw new IllegalArgumentException("读取上传的 Excel 文件失败：" + ex.getMessage(), ex);
        }
    }

    private ResolveOutcome resolveGeocodeResult(
            ParsedRow parsedRow,
            Map<String, AmapGeocodingService.GeocodeResult> importCache
    ) {
        String cacheKey = geocodingService.buildCacheKey(parsedRow.orgName(), parsedRow.inputAddress(), null);
        if (StringUtils.hasText(cacheKey)) {
            AmapGeocodingService.GeocodeResult cached = importCache.get(cacheKey);
            if (cached != null) {
                return new ResolveOutcome(cached.withMessage("命中本次导入缓存，无需重复调用高德接口。"), "已复用本次导入中的相同查询结果。");
            }
        }

        Optional<HealthOrgRecord> reusableRecord = findReusableSuccessfulRecord(parsedRow.orgName(), parsedRow.inputAddress(), null);
        if (reusableRecord.isPresent()) {
            HealthOrgRecord source = reusableRecord.get();
            AmapGeocodingService.GeocodeResult reusedResult = AmapGeocodingService.GeocodeResult.success(
                    source.getResolvedAddress(),
                    source.getLongitude(),
                    source.getLatitude(),
                    "复用数据库中已有的成功坐标，无需再次请求高德接口。",
                    cacheKey,
                    source.getResolvedAddress()
            );
            importCache.put(cacheKey, reusedResult);
            return new ResolveOutcome(reusedResult, "已复用历史成功记录。");
        }

        AmapGeocodingService.GeocodeResult geocodeResult = geocodingService.geocode(
                parsedRow.orgName(),
                parsedRow.inputAddress(),
                null
        );
        if (StringUtils.hasText(cacheKey) && geocodeResult.cacheable()) {
            importCache.put(cacheKey, geocodeResult);
        }
        return new ResolveOutcome(geocodeResult, null);
    }

    private Optional<HealthOrgRecord> findReusableSuccessfulRecord(String orgName, String inputAddress, String manualAddress) {
        if (StringUtils.hasText(manualAddress)) {
            Optional<HealthOrgRecord> manualAddressMatch = repository
                    .findTopByGeocodeStatusAndManualAddressAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
                            GeocodeStatus.SUCCESS,
                            manualAddress.trim()
                    );
            if (manualAddressMatch.isPresent()) {
                return manualAddressMatch;
            }
        }

        if (StringUtils.hasText(inputAddress)) {
            Optional<HealthOrgRecord> inputAddressMatch = repository
                    .findTopByGeocodeStatusAndInputAddressAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
                            GeocodeStatus.SUCCESS,
                            inputAddress.trim()
                    );
            if (inputAddressMatch.isPresent()) {
                return inputAddressMatch;
            }
        }

        if (StringUtils.hasText(orgName)) {
            return repository.findTopByGeocodeStatusAndOrgNameAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
                    GeocodeStatus.SUCCESS,
                    orgName.trim()
            );
        }

        return Optional.empty();
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请上传一个非空的 .xlsx 文件。");
        }

        String fileName = file.getOriginalFilename();
        if (!StringUtils.hasText(fileName) || !fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new IllegalArgumentException("仅支持上传 .xlsx 格式的 Excel 文件。");
        }
    }

    private Sheet findFirstValidSheet(Workbook workbook) {
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            for (Row row : sheet) {
                if (row != null && row.getPhysicalNumberOfCells() > 0) {
                    return sheet;
                }
            }
        }
        return null;
    }

    private ParsedRow parseRow(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        String orgCode = readCellAsString(row.getCell(0), formatter, evaluator);
        String orgName = readCellAsString(row.getCell(1), formatter, evaluator);
        String countText = readCellAsString(row.getCell(2), formatter, evaluator);

        long count = 0L;
        List<String> warnings = new ArrayList<>();
        OptionalLong parsedCount = parseCount(countText);
        if (parsedCount.isPresent()) {
            count = parsedCount.getAsLong();
        } else if (StringUtils.hasText(countText)) {
            warnings.add("体检人数不是有效数字，已按 0 处理。");
        }

        if (!StringUtils.hasText(orgCode)) {
            warnings.add("单位编码为空。");
        }
        if (!StringUtils.hasText(orgName)) {
            warnings.add("单位名称为空。");
        }

        return new ParsedRow(
                StringUtils.hasText(orgCode) ? orgCode.trim() : "",
                StringUtils.hasText(orgName) ? orgName.trim() : "",
                count,
                null,
                String.join(" ", warnings)
        );
    }

    private OptionalLong parseCount(String countText) {
        if (!StringUtils.hasText(countText)) {
            return OptionalLong.of(0L);
        }
        try {
            String normalized = countText.replace(",", "").trim();
            if (normalized.contains(".")) {
                return OptionalLong.of(Math.round(Double.parseDouble(normalized)));
            }
            return OptionalLong.of(Long.parseLong(normalized));
        } catch (NumberFormatException ex) {
            return OptionalLong.empty();
        }
    }

    private boolean isHeaderRow(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        String c1 = readCellAsString(row.getCell(0), formatter, evaluator).toLowerCase(Locale.ROOT);
        String c2 = readCellAsString(row.getCell(1), formatter, evaluator).toLowerCase(Locale.ROOT);
        String c3 = readCellAsString(row.getCell(2), formatter, evaluator).toLowerCase(Locale.ROOT);
        String merged = String.join(" ", c1, c2, c3);
        boolean looksLikeHeader = merged.contains("org")
                || merged.contains("code")
                || merged.contains("name")
                || merged.contains("count")
                || merged.contains("编号")
                || merged.contains("名称")
                || merged.contains("机构")
                || merged.contains("单位")
                || merged.contains("人数")
                || merged.contains("体检");
        return looksLikeHeader && parseCount(c3).isEmpty();
    }

    private boolean isRowBlank(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (int i = 0; i < 3; i++) {
            String value = readCellAsString(row.getCell(i), formatter, evaluator);
            if (StringUtils.hasText(value)) {
                return false;
            }
        }
        return true;
    }

    private String readCellAsString(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        String value = formatter.formatCellValue(cell, evaluator);
        return value == null ? "" : value.trim();
    }

    private String joinMessages(String first, String second) {
        List<String> messages = new ArrayList<>();
        if (StringUtils.hasText(first)) {
            messages.add(first.trim());
        }
        if (StringUtils.hasText(second)) {
            messages.add(second.trim());
        }
        return String.join(" | ", messages);
    }

    private record ParsedRow(
            String orgCode,
            String orgName,
            long checkupCount,
            String inputAddress,
            String warningMessage
    ) {
    }

    private record ResolveOutcome(AmapGeocodingService.GeocodeResult result, String extraMessage) {
    }
}
