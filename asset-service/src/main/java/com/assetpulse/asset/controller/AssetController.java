package com.assetpulse.asset.controller;

import com.assetpulse.asset.dto.AssetQuoteResponse;
import com.assetpulse.asset.service.AssetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/assets")
@Tag(name = "Assets", description = "Fetch and persist normalized EUR asset prices")
public class AssetController {

    private final AssetService assetService;

    public AssetController(AssetService assetService) {
        this.assetService = assetService;
    }

    @GetMapping("/{symbol}")
    @Operation(summary = "Get normalized EUR quote for an asset symbol and persist it")
    public AssetQuoteResponse getAssetQuote(@PathVariable String symbol) {
        return assetService.getAndPersistQuote(symbol);
    }
}
