package com.ringwatch.graphbuilder.utils;

import com.ringwatch.contracts.event.EventAccepted;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Compact per-account behavioral counters maintained alongside the topology graph so
 * {@code GET /v1/clusters/{id}} can supply {@code creation_burst}, {@code chargeback_rate},
 * and {@code velocity} inputs directly to Risk Scoring (spec §8.4).
 */
public final class AccountActivityTracker {

    public record AccountActivityView(
            String accountId,
            Instant accountCreatedAt,
            Instant firstEventAt,
            Instant lastEventAt,
            long loginCount,
            long paymentCount,
            long chargebackCount,
            BigDecimal totalPaymentAmount
    ) {}

    private final Map<String, MutableActivity> byAccount = new LinkedHashMap<>();

    public void record(EventAccepted event) {
        Instant t = event.occurredAt();
        MutableActivity state = byAccount.computeIfAbsent(
                event.accountId(), k -> new MutableActivity(t, t));

        if (t.isBefore(state.firstEventAt)) {
            state.firstEventAt = t;
        }
        if (t.isAfter(state.lastEventAt)) {
            state.lastEventAt = t;
        }

        switch (event.type()) {
            case ACCOUNT_CREATED -> {
                if (state.accountCreatedAt == null || t.isBefore(state.accountCreatedAt)) {
                    state.accountCreatedAt = t;
                }
            }
            case LOGIN_SUCCEEDED, LOGIN_FAILED -> state.loginCount++;
            case PAYMENT_ATTEMPTED, PAYMENT_SUCCEEDED -> {
                state.paymentCount++;
                if (event.amount() != null) {
                    state.totalPaymentAmount = state.totalPaymentAmount.add(event.amount());
                }
            }
            case CHARGEBACK_REPORTED -> state.chargebackCount++;
        }
    }

    public Optional<AccountActivityView> find(String accountId) {
        MutableActivity s = byAccount.get(accountId);
        if (s == null) {
            return Optional.empty();
        }
        Instant effectiveCreated = s.accountCreatedAt != null ? s.accountCreatedAt : s.firstEventAt;
        return Optional.of(new AccountActivityView(
                accountId,
                effectiveCreated,
                s.firstEventAt,
                s.lastEventAt,
                s.loginCount,
                s.paymentCount,
                s.chargebackCount,
                s.totalPaymentAmount
        ));
    }

    public List<AccountActivityView> exportAll() {
        return byAccount.keySet().stream()
                .map(this::find)
                .flatMap(Optional::stream)
                .toList();
    }

    public void restoreAll(Collection<AccountActivityView> views) {
        byAccount.clear();
        if (views == null) {
            return;
        }
        for (AccountActivityView v : views) {
            MutableActivity m = new MutableActivity(v.firstEventAt(), v.lastEventAt());
            m.accountCreatedAt = v.accountCreatedAt();
            m.loginCount = v.loginCount();
            m.paymentCount = v.paymentCount();
            m.chargebackCount = v.chargebackCount();
            m.totalPaymentAmount = v.totalPaymentAmount() != null ? v.totalPaymentAmount() : BigDecimal.ZERO;
            byAccount.put(v.accountId(), m);
        }
    }

    public void clear() {
        byAccount.clear();
    }

    private static final class MutableActivity {
        Instant accountCreatedAt;
        Instant firstEventAt;
        Instant lastEventAt;
        long loginCount;
        long paymentCount;
        long chargebackCount;
        BigDecimal totalPaymentAmount = BigDecimal.ZERO;

        MutableActivity(Instant firstEventAt, Instant lastEventAt) {
            this.firstEventAt = firstEventAt;
            this.lastEventAt = lastEventAt;
        }
    }
}
