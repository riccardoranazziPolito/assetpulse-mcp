package com.assetpulse.asset.exception;

public class UnknownAssetSymbolException extends RuntimeException {

    private final String symbol;

    public UnknownAssetSymbolException(String symbol) {
        super("Unknown or unsupported asset symbol: " + symbol);
        this.symbol = symbol;
    }

    public String getSymbol() {
        return symbol;
    }
}
