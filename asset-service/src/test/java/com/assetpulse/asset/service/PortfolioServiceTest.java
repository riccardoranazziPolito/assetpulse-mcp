package com.assetpulse.asset.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.assetpulse.asset.dto.AssetQuoteResponse;
import com.assetpulse.asset.dto.HoldingSummaryResponse;
import com.assetpulse.asset.dto.PortfolioSummaryResponse;
import com.assetpulse.asset.dto.UpsertHoldingRequest;
import com.assetpulse.asset.entity.Holding;
import com.assetpulse.asset.repository.HoldingRepository;
import com.assetpulse.asset.service.PortfolioService.UpsertHoldingResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PortfolioServiceTest {

    private static final Instant FIXED_TIME = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private HoldingRepository holdingRepository;

    @Mock
    private AssetService assetService;

    private PortfolioService portfolioService;

    @BeforeEach
    void setUp() {
        portfolioService = new PortfolioService(holdingRepository, assetService);
    }

    @Test
    void calculatesUnrealizedPnlEurAndPercentageAccurately() {
        Holding btc = new Holding(1L, "BTC", new BigDecimal("0.75"), new BigDecimal("60000.00"));
        Holding eth = new Holding(2L, "ETH", new BigDecimal("4.50"), new BigDecimal("3200.00"));

        when(holdingRepository.findAllByOrderBySymbolAsc()).thenReturn(List.of(btc, eth));
        when(assetService.getAndPersistQuote("BTC")).thenReturn(
                new AssetQuoteResponse("BTC", "Bitcoin", new BigDecimal("84000.00"), "coingecko", FIXED_TIME)
        );
        when(assetService.getAndPersistQuote("ETH")).thenReturn(
                new AssetQuoteResponse("ETH", "Ethereum", new BigDecimal("2800.00"), "coingecko", FIXED_TIME)
        );

        PortfolioSummaryResponse summary = portfolioService.getPortfolioSummary();

        // BTC: cost 45,000.00, value 63,000.00, P&L +18,000.00 (+40.00%)
        // ETH: cost 14,400.00, value 12,600.00, P&L -1,800.00 (-12.50%)
        // Total: cost 59,400.00, value 75,600.00, P&L +16,200.00 (+27.27%)
        assertThat(summary.totalCostBasisEur()).isEqualByComparingTo("59400.00");
        assertThat(summary.totalValueEur()).isEqualByComparingTo("75600.00");
        assertThat(summary.unrealizedPnlEur()).isEqualByComparingTo("16200.00");
        assertThat(summary.unrealizedPnlPct()).isEqualByComparingTo("27.27");

        HoldingSummaryResponse btcSummary = summary.holdings().get(0);
        assertThat(btcSummary.marketValueEur()).isEqualByComparingTo("63000.00");
        assertThat(btcSummary.unrealizedPnlEur()).isEqualByComparingTo("18000.00");
        assertThat(btcSummary.unrealizedPnlPct()).isEqualByComparingTo("40.00");

        HoldingSummaryResponse ethSummary = summary.holdings().get(1);
        assertThat(ethSummary.marketValueEur()).isEqualByComparingTo("12600.00");
        assertThat(ethSummary.unrealizedPnlEur()).isEqualByComparingTo("-1800.00");
        assertThat(ethSummary.unrealizedPnlPct()).isEqualByComparingTo("-12.50");
    }

    @Test
    void calculatesAllocationWeightsWithHalfUpRoundingAndHandlesEmptyPortfolio() {
        Holding btc = new Holding(1L, "BTC", new BigDecimal("1"), new BigDecimal("90.00"));
        Holding eth = new Holding(2L, "ETH", new BigDecimal("2"), new BigDecimal("95.00"));

        when(holdingRepository.findAllByOrderBySymbolAsc()).thenReturn(List.of(btc, eth));
        when(assetService.getAndPersistQuote("BTC")).thenReturn(
                new AssetQuoteResponse("BTC", "Bitcoin", new BigDecimal("100.00"), "mock-fallback", FIXED_TIME)
        );
        when(assetService.getAndPersistQuote("ETH")).thenReturn(
                new AssetQuoteResponse("ETH", "Ethereum", new BigDecimal("100.00"), "mock-fallback", FIXED_TIME)
        );

        PortfolioSummaryResponse summary = portfolioService.getPortfolioSummary();
        assertThat(summary.holdings().get(0).allocationPct()).isEqualByComparingTo("33.33");
        assertThat(summary.holdings().get(1).allocationPct()).isEqualByComparingTo("66.67");

        when(holdingRepository.findAllByOrderBySymbolAsc()).thenReturn(List.of());
        PortfolioSummaryResponse emptySummary = portfolioService.getPortfolioSummary();
        assertThat(emptySummary.totalValueEur()).isEqualByComparingTo("0.00");
        assertThat(emptySummary.unrealizedPnlPct()).isEqualByComparingTo("0.00");
        assertThat(emptySummary.holdings()).isEmpty();
    }

    @Test
    void upsertsNewAndExistingHoldingsNormalizedToUppercase() {
        when(assetService.getAndPersistQuote("SOL")).thenReturn(
                new AssetQuoteResponse("SOL", "Solana", new BigDecimal("195.00"), "coingecko", FIXED_TIME)
        );
        when(holdingRepository.findBySymbol("SOL")).thenReturn(Optional.empty());
        when(holdingRepository.save(any(Holding.class))).thenAnswer(inv -> {
            Holding h = inv.getArgument(0);
            return new Holding(10L, h.getSymbol(), h.getQuantity(), h.getAvgBuyPriceEur());
        });

        UpsertHoldingResult created = portfolioService.upsertHolding(
                new UpsertHoldingRequest(" sol ", new BigDecimal("12.5"), new BigDecimal("150.00"))
        );
        assertThat(created.created()).isTrue();
        assertThat(created.holding().symbol()).isEqualTo("SOL");
        assertThat(created.holding().quantity()).isEqualByComparingTo("12.5");

        Holding existing = new Holding(10L, "SOL", new BigDecimal("12.5"), new BigDecimal("150.00"));
        when(holdingRepository.findBySymbol("SOL")).thenReturn(Optional.of(existing));
        when(holdingRepository.save(existing)).thenReturn(existing);

        UpsertHoldingResult updated = portfolioService.upsertHolding(
                new UpsertHoldingRequest("sol", new BigDecimal("20.0"), new BigDecimal("165.00"))
        );
        assertThat(updated.created()).isFalse();
        assertThat(updated.holding().quantity()).isEqualByComparingTo("20.0");
        assertThat(updated.holding().avgBuyPriceEur()).isEqualByComparingTo("165.00");
    }
}
