package com.assetpulse.asset.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record UpsertHoldingRequest(
        @NotBlank(message = "symbol must not be blank")
        String symbol,

        @NotNull(message = "quantity is required")
        @Positive(message = "quantity must be greater than zero")
        BigDecimal quantity,

        @NotNull(message = "avgBuyPriceEur is required")
        @Positive(message = "avgBuyPriceEur must be greater than zero")
        BigDecimal avgBuyPriceEur
) {
}
