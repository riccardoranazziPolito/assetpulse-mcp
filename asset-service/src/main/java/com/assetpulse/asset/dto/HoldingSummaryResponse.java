package com.assetpulse.asset.dto;

import java.math.BigDecimal;

public record HoldingSummaryResponse(
        String symbol,
        String name,
        BigDecimal quantity,
        BigDecimal avgBuyPriceEur,
        BigDecimal currentPriceEur,
        BigDecimal marketValueEur,
        BigDecimal unrealizedPnlEur,
        BigDecimal unrealizedPnlPct,
        BigDecimal allocationPct
) {
}
