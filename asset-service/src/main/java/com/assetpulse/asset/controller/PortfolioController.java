package com.assetpulse.asset.controller;

import com.assetpulse.asset.dto.HoldingResponse;
import com.assetpulse.asset.dto.PortfolioSummaryResponse;
import com.assetpulse.asset.dto.UpsertHoldingRequest;
import com.assetpulse.asset.service.PortfolioService;
import com.assetpulse.asset.service.PortfolioService.UpsertHoldingResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/portfolio")
@Tag(name = "Portfolio", description = "Manage portfolio holdings and compute P&L and allocation weights")
public class PortfolioController {

    private final PortfolioService portfolioService;

    public PortfolioController(PortfolioService portfolioService) {
        this.portfolioService = portfolioService;
    }

    @PostMapping("/holdings")
    @Operation(summary = "Create or update a portfolio holding")
    public ResponseEntity<HoldingResponse> upsertHolding(@Valid @RequestBody UpsertHoldingRequest request) {
        UpsertHoldingResult result = portfolioService.upsertHolding(request);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.holding());
    }

    @GetMapping("/summary")
    @Operation(summary = "Compute portfolio valuation, unrealized P&L, and allocation percentages")
    public PortfolioSummaryResponse getPortfolioSummary() {
        return portfolioService.getPortfolioSummary();
    }
}
