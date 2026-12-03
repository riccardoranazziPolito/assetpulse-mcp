package com.assetpulse.asset.dto;

import java.math.BigDecimal;
import java.util.List;

public record PortfolioSummaryResponse(
        BigDecimal totalValueEur,
        BigDecimal totalCostBasisEur,
        BigDecimal unrealizedPnlEur,
        BigDecimal unrealizedPnlPct,
        List<HoldingSummaryResponse> holdings
) {
}
