package com.assetpulse.asset.provider;

public interface AssetPriceProvider {

    ProviderQuote fetchQuote(String symbol);
}
