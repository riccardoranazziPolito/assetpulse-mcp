package com.assetpulse.asset.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.assetpulse.asset.exception.UnknownAssetSymbolException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CoinGeckoPriceProviderTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-03T13:00:00Z");

    private MockRestServiceServer mockServer;
    private CoinGeckoPriceProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.coingecko.com/api/v3");
        mockServer = MockRestServiceServer.bindTo(builder).build();
        Clock fixedClock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        provider = new CoinGeckoPriceProvider(builder.build(), fixedClock);
    }

    @Test
    void fetchesLiveCoinGeckoPriceInEur() {
        mockServer.expect(requestTo("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=eur"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"bitcoin\":{\"eur\":91234.56}}", MediaType.APPLICATION_JSON));

        ProviderQuote quote = provider.fetchQuote("btc");

        mockServer.verify();
        assertThat(quote.symbol()).isEqualTo("BTC");
        assertThat(quote.name()).isEqualTo("Bitcoin");
        assertThat(quote.priceEur()).isEqualByComparingTo("91234.56");
        assertThat(quote.source()).isEqualTo("coingecko");
        assertThat(quote.fetchedAt()).isEqualTo(FIXED_INSTANT);
    }

    @Test
    void fallsBackDeterministicallyOnRateLimitOrServerFailure() {
        mockServer.expect(requestTo("https://api.coingecko.com/api/v3/simple/price?ids=ethereum&vs_currencies=eur"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        mockServer.expect(requestTo("https://api.coingecko.com/api/v3/simple/price?ids=solana&vs_currencies=eur"))
                .andRespond(withServerError());

        ProviderQuote ethQuote = provider.fetchQuote("ETH");
        ProviderQuote solQuote = provider.fetchQuote("SOL");

        mockServer.verify();
        assertThat(ethQuote.priceEur()).isEqualByComparingTo("3100.00");
        assertThat(ethQuote.source()).isEqualTo("mock-fallback");
        assertThat(solQuote.priceEur()).isEqualByComparingTo("195.00");
        assertThat(solQuote.source()).isEqualTo("mock-fallback");
    }

    @Test
    void supportsMockEquityAndRejectsUnknownSymbols() {
        ProviderQuote aaplQuote = provider.fetchQuote("AAPL-mock");
        assertThat(aaplQuote.symbol()).isEqualTo("AAPL-MOCK");
        assertThat(aaplQuote.priceEur()).isEqualByComparingTo("215.50");
        assertThat(aaplQuote.source()).isEqualTo("mock");

        assertThatThrownBy(() -> provider.fetchQuote("UNKNOWN999"))
                .isInstanceOf(UnknownAssetSymbolException.class)
                .hasMessageContaining("UNKNOWN999");
    }
}
