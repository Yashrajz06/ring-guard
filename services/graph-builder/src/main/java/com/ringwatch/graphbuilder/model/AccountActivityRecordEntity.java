package com.ringwatch.graphbuilder.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "account_activities")
public class AccountActivityRecordEntity {

    @Id
    @Column(name = "account_id", length = 160, nullable = false)
    private String accountId;

    @Column(name = "account_created_at", nullable = false)
    private Instant accountCreatedAt;

    @Column(name = "first_event_at", nullable = false)
    private Instant firstEventAt;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;

    @Column(name = "login_count", nullable = false)
    private long loginCount;

    @Column(name = "payment_count", nullable = false)
    private long paymentCount;

    @Column(name = "chargeback_count", nullable = false)
    private long chargebackCount;

    @Column(name = "total_payment_amount", precision = 19, scale = 4, nullable = false)
    private BigDecimal totalPaymentAmount;

    protected AccountActivityRecordEntity() {
    }

    public AccountActivityRecordEntity(
            String accountId,
            Instant accountCreatedAt,
            Instant firstEventAt,
            Instant lastEventAt,
            long loginCount,
            long paymentCount,
            long chargebackCount,
            BigDecimal totalPaymentAmount
    ) {
        this.accountId = accountId;
        this.accountCreatedAt = accountCreatedAt;
        this.firstEventAt = firstEventAt;
        this.lastEventAt = lastEventAt;
        this.loginCount = loginCount;
        this.paymentCount = paymentCount;
        this.chargebackCount = chargebackCount;
        this.totalPaymentAmount = totalPaymentAmount;
    }

    public String getAccountId() {
        return accountId;
    }

    public Instant getAccountCreatedAt() {
        return accountCreatedAt;
    }

    public void setAccountCreatedAt(Instant accountCreatedAt) {
        this.accountCreatedAt = accountCreatedAt;
    }

    public Instant getFirstEventAt() {
        return firstEventAt;
    }

    public void setFirstEventAt(Instant firstEventAt) {
        this.firstEventAt = firstEventAt;
    }

    public Instant getLastEventAt() {
        return lastEventAt;
    }

    public void setLastEventAt(Instant lastEventAt) {
        this.lastEventAt = lastEventAt;
    }

    public long getLoginCount() {
        return loginCount;
    }

    public void setLoginCount(long loginCount) {
        this.loginCount = loginCount;
    }

    public long getPaymentCount() {
        return paymentCount;
    }

    public void setPaymentCount(long paymentCount) {
        this.paymentCount = paymentCount;
    }

    public long getChargebackCount() {
        return chargebackCount;
    }

    public void setChargebackCount(long chargebackCount) {
        this.chargebackCount = chargebackCount;
    }

    public BigDecimal getTotalPaymentAmount() {
        return totalPaymentAmount;
    }

    public void setTotalPaymentAmount(BigDecimal totalPaymentAmount) {
        this.totalPaymentAmount = totalPaymentAmount;
    }
}

