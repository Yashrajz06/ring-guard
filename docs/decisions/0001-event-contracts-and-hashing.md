# ADR-0001: Event contracts, identifier hashing, and topic layout

- **Status:** Accepted
- **Date:** 2026-11-06

## Context

Services communicate only through Kafka and REST (spec §5–7). Identifiers (cards, phones, emails)
are sensitive and must be stored as salted hashes (spec §8.1, §12).

## Decisions

1. **Shared contracts library** (`libs/event-contracts`), no Spring dependency. Java records,
   versioned JSON, `snake_case` declared per record with `@JsonNaming` so any `ObjectMapper` works.
   Every Kafka payload implements `VersionedEvent` (`event_id`, `schema_version`).
2. **Hash at the edge.** The Ingestion Service hashes identifiers with **HMAC-SHA256** (secret key,
   ≥32 bytes) before persisting or publishing. Raw identifiers never reach Kafka or downstream DBs.
   HMAC is chosen over salted SHA-256 because phone/card spaces are small enough to brute-force
   without a secret. Entity type is part of the MAC input.
3. **Account IDs stay raw.** They are internal identifiers and are needed to evaluate detection
   against simulator ground truth.
4. **Topics:** `rw.events.accepted` has 1 partition (single-writer ordering for the Graph Builder MVP,
   30-day retention for replay-based recovery). Other topics have 3 partitions keyed by cluster ID.
   One `rw.dlq.<stream>` per consumed stream. Auto-creation is disabled.
5. **Thin `ClusterChanged`.** It carries IDs, counts, and a monotonic `graph_version`; Risk Scoring
   pulls cluster detail when scoring. Keeps messages small and avoids stale embedded state.

## Consequences

- Entity search must hash the lookup value with the same secret, which is why the hasher lives in
  the shared library.
- Rotating the hashing secret requires rebuilding the graph; documented as an operational limitation.

