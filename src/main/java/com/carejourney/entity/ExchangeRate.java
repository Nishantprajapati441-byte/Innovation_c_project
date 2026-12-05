package com.carejourney.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Cached currency exchange rate relative to 1 INR, refreshed every 24 hours.
 */
@Entity
@Table(name = "exchange_rate")
public class ExchangeRate {

    @Id
    @Column(length = 10)
    private String currency;

    @Column(name = "rate_per_inr", nullable = false, precision = 16, scale = 8)
    private BigDecimal ratePerInr;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "provider_available")
    private Boolean providerAvailable = Boolean.TRUE;

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getRatePerInr() {
        return ratePerInr;
    }

    public void setRatePerInr(BigDecimal ratePerInr) {
        this.ratePerInr = ratePerInr;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean isProviderAvailable() {
        return !Boolean.FALSE.equals(providerAvailable);
    }

    public void setProviderAvailable(boolean providerAvailable) {
        this.providerAvailable = providerAvailable;
    }
}
