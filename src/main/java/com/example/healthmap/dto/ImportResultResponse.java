package com.example.healthmap.dto;

public record ImportResultResponse(
        String fileName,
        String sheetName,
        int totalRows,
        int successCount,
        int failedCount,
        long totalCheckupCount
) {
}
