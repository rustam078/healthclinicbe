package com.clinic.dto;

import java.math.BigDecimal;
import java.util.Map;

public record RevenueSummaryDto(
        BigDecimal totalCollected,
        long transactionCount,
        Map<String, BigDecimal> bySource,
        Map<String, BigDecimal> byMethod
) {
}
