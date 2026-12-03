package com.assetpulse.asset.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record AssetQuoteResponse(
        String symbol,
        String name,
        BigDecimal priceEur,
        String source,
        Instant updatedAt
) {
}
