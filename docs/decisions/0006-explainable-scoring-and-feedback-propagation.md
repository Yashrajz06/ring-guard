# ADR-0006: Explainable cluster scoring, proportional reason breakdown, and analyst feedback propagation

- **Status:** Accepted
- **Date:** 2026-11-06

## Context

Spec §6.3, §8.4, §8.5, §8.6, §9, and §10 require a Risk Scoring Service (`rw_scoring`, port `8083`)
that consumes `rw.clusters.changed` and `rw.cases.decisions`, computes 8 transparent cluster
features, squashes their weighted sum into `[0, 1]`, records exact per-reason contributions and
score history, publishes `AlertRaised` events to `rw.alerts.raised`, and closes the analyst feedback
loop via depth-bounded risk propagation and bounded dismissal down-weighting.

## Decisions

1. **8 normalized features with scale-aware family-hard-negative protection (`FeatureExtractor`).**
   Each of the 8 features (`account_count`, `accounts_per_device`, `creation_burst`,
   `shared_card_ratio`, `chargeback_rate`, `velocity`, `confirmed_fraud_neighbors`,
   `avg_edge_weight`) is normalized into `[0, 1]`. `creation_burst` uses a sliding time window over
   `account_created_at` timestamps so accounts created days apart (such as a 3-person household
   sharing 1 device and 1 card) yield `creation_burst = 0.0` and score below `0.65`, while rings of
   `10–25` accounts score `>= 0.75`.
2. **Exact proportional contribution breakdown.** Given raw weighted sum
   $S_{\text{raw}} = \sum_i w_i^{\text{eff}} f_i$ and squashed score
   $S = 1 - \exp(-k \cdot S_{\text{raw}}) \in [0, 1]$, each feature's reported contribution is
   $c_i = S \cdot (w_i^{\text{eff}} f_i / S_{\text{raw}})$, so the ranked reason contributions sum to
   the exact cluster score $S$.
3. **Stale version dropping & transactional alert outbox (`RiskScoringServiceImpl`).**
   `ClusterChanged` events with `graphVersion < latestScoredVersion(clusterId)` are dropped. When a
   cluster crosses `alert-threshold` (default `0.65`) and satisfies `alert-cooldown-delta`,
   `ClusterScoreEntity` and `AlertOutboxEntity` are committed atomically and relayed to
   `rw.alerts.raised` keyed by `clusterId`, preserving `triggeringEventId` and
   `triggeringEventReceivedAt` for end-to-end latency measurement.
4. **Feedback propagation via `SubgraphViewAdapter` + `BoundedRiskPropagator`.** On
   `CONFIRMED_FRAUD`, the service adapts the cluster's subgraph into `FraudGraphEngine` and invokes
   `BoundedRiskPropagator` (`depth <= 3`, `decay = 0.50`, blocked at supernodes), persisting
   updated entity risks in `entity_risk` and immediately re-scoring the cluster. On `DISMISSED`,
   triggered pattern multipliers in `pattern_weights` decay by `dismissal-decay-factor` (`0.90`),
   clamped at `min-pattern-multiplier` (`0.50`).

