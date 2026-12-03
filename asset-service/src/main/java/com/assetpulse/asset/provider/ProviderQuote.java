package com.assetpulse.asset.provider;

import java.math.BigDecimal;
import java.time.Instant;

public record ProviderQuote(
        String symbol,
        String name,
        BigDecimal priceEur,
        String source,
        Instant fetchedAt
) {
}
