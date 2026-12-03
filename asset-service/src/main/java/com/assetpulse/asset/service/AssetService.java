package com.assetpulse.asset.service;

import com.assetpulse.asset.dto.AssetQuoteResponse;
import com.assetpulse.asset.entity.Asset;
import com.assetpulse.asset.provider.AssetPriceProvider;
import com.assetpulse.asset.provider.ProviderQuote;
import com.assetpulse.asset.repository.AssetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AssetService {

    private final AssetPriceProvider priceProvider;
    private final AssetRepository assetRepository;

    public AssetService(AssetPriceProvider priceProvider, AssetRepository assetRepository) {
        this.priceProvider = priceProvider;
        this.assetRepository = assetRepository;
    }

    @Transactional
    public AssetQuoteResponse getAndPersistQuote(String rawSymbol) {
        ProviderQuote quote = priceProvider.fetchQuote(rawSymbol);

        Asset asset = assetRepository.findById(quote.symbol())
                .map(existing -> {
                    existing.setName(quote.name());
                    existing.setPriceEur(quote.priceEur());
                    existing.setSource(quote.source());
                    existing.setUpdatedAt(quote.fetchedAt());
                    return existing;
                })
                .orElseGet(() -> new Asset(
                        quote.symbol(),
                        quote.name(),
                        quote.priceEur(),
                        quote.source(),
                        quote.fetchedAt()
                ));

        Asset saved = assetRepository.save(asset);
        return new AssetQuoteResponse(
                saved.getSymbol(),
                saved.getName(),
                saved.getPriceEur(),
                saved.getSource(),
                saved.getUpdatedAt()
        );
    }
}
