# ADR-0002: Pure `graph-core` algorithms, order-independent weighting, and cluster lifecycle

- **Status:** Accepted
- **Date:** 2026-11-06

## Context

Spec §8 and §15 require keeping union-find clustering, IDF-style edge weighting, supernode controls,
expiry rebuilds, and risk propagation in a pure Java library (`libs/graph-core`) with zero Spring or
Kafka dependencies so invariants can be verified with fast unit and property-based tests.

## Decisions

1. **Bipartite entity model (`ACCOUNT <-> IDENTIFIER`).** Nodes use canonical `EntityId(type, value)`
   keys (`ACCOUNT:acc_1`, `DEVICE:<hmac>`). Edges always connect one `ACCOUNT` to one identifier.
2. **Cold-start population floor (`minAccountPopulation = 1_000`).** Raw IDF
   `base(type) * ln(N_accounts / (1 + degree))` turns negative when `N_accounts <= degree` during cold
   start. Using `max(N_accounts, minAccountPopulation)` keeps rare identifier weights positive from the
   very first event while converging to true `N_accounts` as the graph grows.
3. **On-read dynamic edge weight evaluation.** Edge records store `(firstSeen, lastSeen, count)` with
   `min`/`max` event-time semantics, while `weight` and `EdgeStrength` (`STRONG` vs `SUPPORTING`) are
   evaluated from current `(identifier.degree, accountCount)` in O(1). All edges therefore reflect up-to-date
   degrees and population counts without O(|E|) global scans on every event.
4. **Commutative union-find with O(1) member sets.** `DisjointSetUnionFind` merges smaller sets into larger
   sets and breaks size ties by `Comparable` natural order, giving O(1) `membersOf(node)` lookups without
   full-graph scans.
5. **Multi-account cluster threshold (`minAccountsForCluster = 2`).** Single accounts linked only to their
   own private identifiers remain union-find components without emitting `ClusterChanged` noise; a tracked
   cluster (`cl_000001`, …) is created as soon as ≥ 2 accounts connect via `STRONG` edges.
6. **Layered risk propagation.** `BoundedRiskPropagator` relaxes risk outward from `confirmedSeeds` in
   `1..maxDepth` waves and merges into `existingRisks` via `max`, preventing supernode traversal, enforcing
   the exact hop cap regardless of iteration order, and making duplicate decision replays idempotent.

