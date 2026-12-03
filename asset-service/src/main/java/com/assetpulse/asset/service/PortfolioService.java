package com.assetpulse.asset.service;

import com.assetpulse.asset.dto.AssetQuoteResponse;
import com.assetpulse.asset.dto.HoldingResponse;
import com.assetpulse.asset.dto.HoldingSummaryResponse;
import com.assetpulse.asset.dto.PortfolioSummaryResponse;
import com.assetpulse.asset.dto.UpsertHoldingRequest;
import com.assetpulse.asset.entity.Holding;
import com.assetpulse.asset.repository.HoldingRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortfolioService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int DISPLAY_SCALE = 2;

    public record UpsertHoldingResult(HoldingResponse holding, boolean created) {
    }

    private record HoldingValuation(
            Holding holding,
            AssetQuoteResponse quote,
            BigDecimal rawCost,
            BigDecimal rawValue,
            BigDecimal rawPnl
    ) {
    }

    private final HoldingRepository holdingRepository;
    private final AssetService assetService;

    public PortfolioService(HoldingRepository holdingRepository, AssetService assetService) {
        this.holdingRepository = holdingRepository;
        this.assetService = assetService;
    }

    @Transactional
    public UpsertHoldingResult upsertHolding(UpsertHoldingRequest request) {
        String symbol = request.symbol().trim().toUpperCase(Locale.ROOT);
        assetService.getAndPersistQuote(symbol);

        Optional<Holding> existingOpt = holdingRepository.findBySymbol(symbol);
        if (existingOpt.isPresent()) {
            Holding existing = existingOpt.get();
            existing.setQuantity(request.quantity());
            existing.setAvgBuyPriceEur(request.avgBuyPriceEur());
            Holding saved = holdingRepository.save(existing);
            return new UpsertHoldingResult(toHoldingResponse(saved), false);
        }

        Holding created = holdingRepository.save(new Holding(symbol, request.quantity(), request.avgBuyPriceEur()));
        return new UpsertHoldingResult(toHoldingResponse(created), true);
    }

    @Transactional
    public PortfolioSummaryResponse getPortfolioSummary() {
        List<Holding> holdings = holdingRepository.findAllByOrderBySymbolAsc();
        if (holdings.isEmpty()) {
            BigDecimal zero = scaleMoney(BigDecimal.ZERO);
            return new PortfolioSummaryResponse(zero, zero, zero, zero, List.of());
        }

        List<HoldingValuation> valuations = new ArrayList<>(holdings.size());
        BigDecimal rawTotalCost = BigDecimal.ZERO;
        BigDecimal rawTotalValue = BigDecimal.ZERO;

        for (Holding holding : holdings) {
            AssetQuoteResponse quote = assetService.getAndPersistQuote(holding.getSymbol());
            BigDecimal rawCost = holding.getQuantity().multiply(holding.getAvgBuyPriceEur());
            BigDecimal rawValue = holding.getQuantity().multiply(quote.priceEur());
            BigDecimal rawPnl = rawValue.subtract(rawCost);

            rawTotalCost = rawTotalCost.add(rawCost);
            rawTotalValue = rawTotalValue.add(rawValue);
            valuations.add(new HoldingValuation(holding, quote, rawCost, rawValue, rawPnl));
        }

        BigDecimal rawTotalPnl = rawTotalValue.subtract(rawTotalCost);

        List<HoldingSummaryResponse> holdingSummaries = new ArrayList<>(valuations.size());
        for (HoldingValuation v : valuations) {
            holdingSummaries.add(new HoldingSummaryResponse(
                    v.holding().getSymbol(),
                    v.quote().name(),
                    v.holding().getQuantity(),
                    v.holding().getAvgBuyPriceEur(),
                    v.quote().priceEur(),
                    scaleMoney(v.rawValue()),
                    scaleMoney(v.rawPnl()),
                    percentage(v.rawPnl(), v.rawCost()),
                    percentage(v.rawValue(), rawTotalValue)
            ));
        }

        return new PortfolioSummaryResponse(
                scaleMoney(rawTotalValue),
                scaleMoney(rawTotalCost),
                scaleMoney(rawTotalPnl),
                percentage(rawTotalPnl, rawTotalCost),
                holdingSummaries
        );
    }

    private static HoldingResponse toHoldingResponse(Holding holding) {
        return new HoldingResponse(
                holding.getId(),
                holding.getSymbol(),
                holding.getQuantity(),
                holding.getAvgBuyPriceEur()
        );
    }

    private static BigDecimal scaleMoney(BigDecimal value) {
        return value.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal percentage(BigDecimal numerator, BigDecimal denominator) {
        if (denominator.compareTo(BigDecimal.ZERO) <= 0) {
            return scaleMoney(BigDecimal.ZERO);
        }
        return numerator.multiply(HUNDRED).divide(denominator, DISPLAY_SCALE, RoundingMode.HALF_UP);
    }
}
