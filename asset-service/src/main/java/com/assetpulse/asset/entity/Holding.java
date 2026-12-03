package com.assetpulse.asset.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "holdings")
public class Holding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "symbol", nullable = false, unique = true, length = 20)
    private String symbol;

    @Column(name = "quantity", nullable = false, precision = 20, scale = 8)
    private BigDecimal quantity;

    @Column(name = "avg_buy_price_eur", nullable = false, precision = 20, scale = 8)
    private BigDecimal avgBuyPriceEur;

    protected Holding() {
    }

    public Holding(String symbol, BigDecimal quantity, BigDecimal avgBuyPriceEur) {
        this.symbol = symbol;
        this.quantity = quantity;
        this.avgBuyPriceEur = avgBuyPriceEur;
    }

    public Holding(Long id, String symbol, BigDecimal quantity, BigDecimal avgBuyPriceEur) {
        this.id = id;
        this.symbol = symbol;
        this.quantity = quantity;
        this.avgBuyPriceEur = avgBuyPriceEur;
    }

    public Long getId() {
        return id;
    }

    public String getSymbol() {
        return symbol;
    }

    public void setSymbol(String symbol) {
        this.symbol = symbol;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getAvgBuyPriceEur() {
        return avgBuyPriceEur;
    }

    public void setAvgBuyPriceEur(BigDecimal avgBuyPriceEur) {
        this.avgBuyPriceEur = avgBuyPriceEur;
    }
}
