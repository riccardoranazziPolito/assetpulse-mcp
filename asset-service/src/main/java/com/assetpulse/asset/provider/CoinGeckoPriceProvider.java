package com.assetpulse.asset.provider;

import com.assetpulse.asset.exception.UnknownAssetSymbolException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class CoinGeckoPriceProvider implements AssetPriceProvider {

    private static final Logger log = LoggerFactory.getLogger(CoinGeckoPriceProvider.class);

    private static final ParameterizedTypeReference<Map<String, Map<String, BigDecimal>>> PRICE_RESPONSE_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private record AssetMetadata(String name, String coinGeckoId, BigDecimal fallbackPriceEur) {
    }

    private static final Map<String, AssetMetadata> SUPPORTED_ASSETS = Map.ofEntries(
            Map.entry("BTC", new AssetMetadata("Bitcoin", "bitcoin", new BigDecimal("85000.00"))),
            Map.entry("ETH", new AssetMetadata("Ethereum", "ethereum", new BigDecimal("3100.00"))),
            Map.entry("SOL", new AssetMetadata("Solana", "solana", new BigDecimal("195.00"))),
            Map.entry("ADA", new AssetMetadata("Cardano", "cardano", new BigDecimal("0.85"))),
            Map.entry("DOT", new AssetMetadata("Polkadot", "polkadot", new BigDecimal("7.20"))),
            Map.entry("XRP", new AssetMetadata("XRP", "ripple", new BigDecimal("2.10"))),
            Map.entry("AAPL", new AssetMetadata("Apple Inc. (Mock)", null, new BigDecimal("215.50"))),
            Map.entry("AAPL-MOCK", new AssetMetadata("Apple Inc. (Mock)", null, new BigDecimal("215.50"))),
            Map.entry("MSFT", new AssetMetadata("Microsoft Corp. (Mock)", null, new BigDecimal("395.00"))),
            Map.entry("NVDA", new AssetMetadata("NVIDIA Corp. (Mock)", null, new BigDecimal("128.00")))
    );

    private final RestClient restClient;
    private final Clock clock;

    public CoinGeckoPriceProvider(RestClient coinGeckoRestClient, Clock clock) {
        this.restClient = coinGeckoRestClient;
        this.clock = clock;
    }

    @Override
    public ProviderQuote fetchQuote(String rawSymbol) {
        if (rawSymbol == null || rawSymbol.isBlank()) {
            throw new UnknownAssetSymbolException("");
        }

        String symbol = rawSymbol.trim().toUpperCase(Locale.ROOT);
        AssetMetadata meta = SUPPORTED_ASSETS.get(symbol);
        if (meta == null) {
            throw new UnknownAssetSymbolException(symbol);
        }

        Instant now = Instant.now(clock);
        if (meta.coinGeckoId() == null) {
            return new ProviderQuote(symbol, meta.name(), meta.fallbackPriceEur(), "mock", now);
        }

        try {
            Map<String, Map<String, BigDecimal>> response = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/simple/price")
                            .queryParam("ids", meta.coinGeckoId())
                            .queryParam("vs_currencies", "eur")
                            .build())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(PRICE_RESPONSE_TYPE);

            BigDecimal livePriceEur = extractEurPrice(response, meta.coinGeckoId());
            if (livePriceEur != null && livePriceEur.compareTo(BigDecimal.ZERO) > 0) {
                return new ProviderQuote(symbol, meta.name(), livePriceEur, "coingecko", now);
            }
            log.warn("CoinGecko returned missing or non-positive EUR price for {}; using deterministic fallback", symbol);
        } catch (RuntimeException ex) {
            log.warn("CoinGecko API call failed for {} ({}); using deterministic fallback", symbol, ex.getMessage());
        }

        return new ProviderQuote(symbol, meta.name(), meta.fallbackPriceEur(), "mock-fallback", now);
    }

    private static BigDecimal extractEurPrice(Map<String, Map<String, BigDecimal>> response, String coinGeckoId) {
        if (response == null) {
            return null;
        }
        Map<String, BigDecimal> currencyPrices = response.get(coinGeckoId);
        return currencyPrices != null ? currencyPrices.get("eur") : null;
    }
}
