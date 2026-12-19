# ADR-0003: Seeded traffic simulator, hard negatives, and ground-truth evaluation

- **Status:** Accepted
- **Date:** 2026-11-06

## Context

Spec §11 and §18 require a seeded, reproducible synthetic data generator built before the ingestion
and scoring services so detection precision, recall, latency, and false-positive rates on benign
identifier-sharing groups can be measured honestly.

## Decisions

1. **Pure PRNG generator (`DeterministicTrafficGenerator`).** All random draws come from a single
   `java.util.Random(seed)` instance iterating deterministic collections, sorted by
   `(occurredAt, sequenceOrder)` before assigning monotonic `event_id`s. Given the same
   `(scenarioId, seed, config, baseEventTime)`, the generated event stream and ground truth are
   bit-for-bit identical.
2. **Five explicit hard-negative cohorts (`ground_truth_hard_negatives`).** Alongside normal single
   users, scenarios generate:
   - `FAMILY_SHARED` (households sharing 1 device + 1 card + home IP, spaced days apart)
   - `CAMPUS_WIFI` (65+ students on 1 NAT IP, exceeding the degree-50 supernode cap)
   - `OFFICE_WIFI` (~25 employees on 1 NAT IP, below the supernode cap to test IDF base weights)
   - `SHARED_HOUSEHOLD_PHONE` (roommates sharing phone + address)
   - `DEVICE_REPLACEMENT` (single account upgrading devices cleanly)
3. **Completion event tracking (`completion_event_id`, `pattern_completed_at`).** Each row in
   `ground_truth_rings` records the final event completing the ring pattern so p50/p95 detection
   latency can be measured accurately from ring completion to alert creation.
4. **Dual delivery modes (`HTTP` and `DRY_RUN`).** `HTTP` streams paced requests on a Java 21 virtual
   thread to `POST /v1/events` with cooperative cancellation (`POST /v1/sim/scenarios/{id}/stop`);
   `DRY_RUN` persists the scenario and ground truth immediately without network I/O.

