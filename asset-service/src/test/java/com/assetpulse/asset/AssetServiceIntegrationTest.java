package com.assetpulse.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.assetpulse.asset.dto.PortfolioSummaryResponse;
import com.assetpulse.asset.dto.UpsertHoldingRequest;
import com.assetpulse.asset.provider.AssetPriceProvider;
import com.assetpulse.asset.provider.ProviderQuote;
import com.assetpulse.asset.repository.AssetRepository;
import com.assetpulse.asset.repository.HoldingRepository;
import com.assetpulse.asset.service.PortfolioService;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
class AssetServiceIntegrationTest {

    private static final Instant TIMESTAMP = Instant.parse("2026-12-03T14:00:00Z");

    @Autowired
    private PortfolioService portfolioService;

    @Autowired
    private AssetRepository assetRepository;

    @Autowired
    private HoldingRepository holdingRepository;

    @MockitoBean
    private AssetPriceProvider priceProvider;

    @BeforeEach
    void cleanDatabase() {
        holdingRepository.deleteAll();
        assetRepository.deleteAll();
    }

    @Test
    void persistsAssetsAndComputesEndToEndPortfolioSummaryAgainstH2() {
        when(priceProvider.fetchQuote("BTC")).thenReturn(
                new ProviderQuote("BTC", "Bitcoin", new BigDecimal("80000.00"), "coingecko", TIMESTAMP)
        );
        when(priceProvider.fetchQuote("AAPL-MOCK")).thenReturn(
                new ProviderQuote("AAPL-MOCK", "Apple Inc. (Mock)", new BigDecimal("200.00"), "mock", TIMESTAMP)
        );

        portfolioService.upsertHolding(
                new UpsertHoldingRequest("btc", new BigDecimal("0.25"), new BigDecimal("64000.00"))
        );
        portfolioService.upsertHolding(
                new UpsertHoldingRequest("aapl-mock", new BigDecimal("25"), new BigDecimal("180.00"))
        );

        assertThat(assetRepository.findAll()).hasSize(2);
        assertThat(holdingRepository.findAll()).hasSize(2);

        PortfolioSummaryResponse summary = portfolioService.getPortfolioSummary();

        // BTC: 0.25 * 80,000 = 20,000.00 (80.00% allocation), cost = 16,000.00
        // AAPL-MOCK: 25 * 200 = 5,000.00 (20.00% allocation), cost = 4,500.00
        // Total value = 25,000.00, cost = 20,500.00, P&L = +4,500.00 (+21.95%)
        assertThat(summary.totalValueEur()).isEqualByComparingTo("25000.00");
        assertThat(summary.totalCostBasisEur()).isEqualByComparingTo("20500.00");
        assertThat(summary.unrealizedPnlEur()).isEqualByComparingTo("4500.00");
        assertThat(summary.unrealizedPnlPct()).isEqualByComparingTo("21.95");
        assertThat(summary.holdings()).hasSize(2);
    }
}
