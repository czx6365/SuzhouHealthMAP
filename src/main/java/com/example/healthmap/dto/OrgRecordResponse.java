package com.example.healthmap.dto;

import com.example.healthmap.entity.GeocodeStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrgRecordResponse(
        Long id,
        String orgCode,
        String orgName,
        Long checkupCount,
        String inputAddress,
        String manualAddress,
        String resolvedAddress,
        BigDecimal longitude,
        BigDecimal latitude,
        GeocodeStatus geocodeStatus,
        String geocodeMessage,
        String sourceFileName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
