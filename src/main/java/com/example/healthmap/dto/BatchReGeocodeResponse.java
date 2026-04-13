package com.example.healthmap.dto;

public record BatchReGeocodeResponse(
        int requestedLimit,
        int attemptedCount,
        int successCount,
        int failedCount,
        int skippedCount,
        boolean stoppedByQuotaLimit,
        String message
) {
}
