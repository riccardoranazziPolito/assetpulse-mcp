package com.assetpulse.asset.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.assetpulse.asset.dto.AssetQuoteResponse;
import com.assetpulse.asset.dto.HoldingResponse;
import com.assetpulse.asset.dto.HoldingSummaryResponse;
import com.assetpulse.asset.dto.PortfolioSummaryResponse;
import com.assetpulse.asset.dto.UpsertHoldingRequest;
import com.assetpulse.asset.exception.UnknownAssetSymbolException;
import com.assetpulse.asset.service.AssetService;
import com.assetpulse.asset.service.PortfolioService;
import com.assetpulse.asset.service.PortfolioService.UpsertHoldingResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({AssetController.class, PortfolioController.class})
class ControllerMockMvcTest {

    private static final Instant UPDATED_AT = Instant.parse("2026-12-03T13:30:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AssetService assetService;

    @MockitoBean
    private PortfolioService portfolioService;

    @Test
    void rejectsNegativeHoldingInputWith400ValidationPayload() throws Exception {
        String invalidPayload = """
                {
                  "symbol": "BTC",
                  "quantity": -0.5,
                  "avgBuyPriceEur": -100.00
                }
                """;

        mockMvc.perform(post("/api/v1/portfolio/holdings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.path").value("/api/v1/portfolio/holdings"))
                .andExpect(jsonPath("$.fieldErrors.quantity").exists())
                .andExpect(jsonPath("$.fieldErrors.avgBuyPriceEur").exists());
    }

    @Test
    void returns404JsonWhenAssetSymbolIsUnknown() throws Exception {
        when(assetService.getAndPersistQuote("INVALID"))
                .thenThrow(new UnknownAssetSymbolException("INVALID"));

        mockMvc.perform(get("/api/v1/assets/INVALID"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Unknown or unsupported asset symbol: INVALID"))
                .andExpect(jsonPath("$.path").value("/api/v1/assets/INVALID"));
    }

    @Test
    void serializesAssetQuoteHoldingUpsertAndSummaryResponses() throws Exception {
        when(assetService.getAndPersistQuote("btc")).thenReturn(
                new AssetQuoteResponse("BTC", "Bitcoin", new BigDecimal("85000.00"), "coingecko", UPDATED_AT)
        );

        mockMvc.perform(get("/api/v1/assets/btc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("BTC"))
                .andExpect(jsonPath("$.name").value("Bitcoin"))
                .andExpect(jsonPath("$.priceEur").value(85000.00))
                .andExpect(jsonPath("$.source").value("coingecko"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-03T13:30:00Z"));

        when(portfolioService.upsertHolding(any(UpsertHoldingRequest.class))).thenReturn(
                new UpsertHoldingResult(
                        new HoldingResponse(1L, "BTC", new BigDecimal("0.50"), new BigDecimal("70000.00")),
                        true
                )
        );

        mockMvc.perform(post("/api/v1/portfolio/holdings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symbol": "BTC",
                                  "quantity": 0.50,
                                  "avgBuyPriceEur": 70000.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.symbol").value("BTC"))
                .andExpect(jsonPath("$.quantity").value(0.50))
                .andExpect(jsonPath("$.avgBuyPriceEur").value(70000.00));

        when(portfolioService.getPortfolioSummary()).thenReturn(
                new PortfolioSummaryResponse(
                        new BigDecimal("42500.00"),
                        new BigDecimal("35000.00"),
                        new BigDecimal("7500.00"),
                        new BigDecimal("21.43"),
                        List.of(new HoldingSummaryResponse(
                                "BTC",
                                "Bitcoin",
                                new BigDecimal("0.50"),
                                new BigDecimal("70000.00"),
                                new BigDecimal("85000.00"),
                                new BigDecimal("42500.00"),
                                new BigDecimal("7500.00"),
                                new BigDecimal("21.43"),
                                new BigDecimal("100.00")
                        ))
                )
        );

        mockMvc.perform(get("/api/v1/portfolio/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalValueEur").value(42500.00))
                .andExpect(jsonPath("$.unrealizedPnlEur").value(7500.00))
                .andExpect(jsonPath("$.unrealizedPnlPct").value(21.43))
                .andExpect(jsonPath("$.holdings[0].symbol").value("BTC"))
                .andExpect(jsonPath("$.holdings[0].allocationPct").value(100.00));
    }

    @Test
    void returns500StructuredFallbackOnUnexpectedRuntimeFailure() throws Exception {
        when(portfolioService.getPortfolioSummary()).thenThrow(new IllegalStateException("DB connection dropped"));

        mockMvc.perform(get("/api/v1/portfolio/summary"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("An unexpected internal error occurred"))
                .andExpect(jsonPath("$.path").value("/api/v1/portfolio/summary"));
    }
}
