package com.example.healthmap.dto;

import java.math.BigDecimal;

public record MapPointResponse(
        Long id,
        String orgCode,
        String orgName,
        Long checkupCount,
        String resolvedAddress,
        BigDecimal longitude,
        BigDecimal latitude
) {
}
