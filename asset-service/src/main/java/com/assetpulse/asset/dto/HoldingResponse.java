package com.assetpulse.asset.dto;

import java.math.BigDecimal;

public record HoldingResponse(
        Long id,
        String symbol,
        BigDecimal quantity,
        BigDecimal avgBuyPriceEur
) {
}
