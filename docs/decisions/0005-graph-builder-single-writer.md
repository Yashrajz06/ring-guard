# ADR-0005: Single-writer Graph Builder, durable PostgreSQL sync, cold-start hydration, and cluster outbox relay

- **Status:** Accepted
- **Date:** 2026-11-06

## Context

Spec §6.2, §7, §8, §9, §10, and §22 require a Graph Builder service that consumes
`rw.events.accepted` from a single-partition ordering stream, maintains live entity nodes,
IDF-weighted edges, supernode flags, and union-find clusters in memory while persisting durable
state in PostgreSQL (`rw_graph`), periodically rebuilds connected components to expire 30-day edges,
publishes `ClusterChanged` events to `rw.clusters.changed`, and serves capped evidence subgraphs.

## Decisions

1. **Single-writer consumer with `ReentrantReadWriteLock` (`GraphCoordinatorServiceImpl`).**
   `ConcurrentKafkaListenerContainerFactory` runs with `concurrency = 1` and manual `RECORD`
   acknowledgment. Mutations (`processAcceptedEvent`, `triggerRebuild`, `hydrateFromDatabase`)
   acquire the write lock; concurrent REST queries acquire the read lock. Micrometer gauges read
   lock-free `AtomicInteger` mirrors updated under the write lock.
2. **Bounded retry + DLQ for poison messages (`KafkaConsumerConfig`).** Deserialization or
   validation failures retry at most twice (`FixedBackOff(500L, 2L)`) before routing to
   `rw.dlq.events.accepted`, satisfying Spec §7 (*"Poison messages, never retried in a tight loop"*).
3. **Incremental delta persistence + transactional `cluster_outbox` (`GraphPersistenceServiceImpl`).**
   On each accepted event, only `touchedNodes`, `updatedEdges`, the event's `account_activities` row,
   and affected `clusters`/`cluster_members` are upserted inside a single database transaction
   alongside `cluster_outbox` rows for `rw.clusters.changed`. Absorbed clusters on a `MERGED` transition
   are marked `status = MERGED` and their `cluster_members` rows are cleaned up.
4. **Immediate + scheduled outbox relay (`ClusterOutboxRelayServiceImpl`).** Immediately after a
   cluster change commits (and on a 200 ms `@Scheduled` poll), unpublished `cluster_outbox` rows are
   sent in `id ASC` (`graph_version`) order to `rw.clusters.changed` keyed by `clusterId`, stopping
   at the first transient broker error so downstream Risk Scoring never observes reordered versions
   for a cluster.
5. **Cold-start hydration (`loadHydrationState`) & scheduled 30-day expiry rebuild (`ScheduledGraphMaintenanceService`).**
   On startup (or `POST /v1/graph/hydrate`), the service reconstructs nodes, edges, union-find
   parents, active clusters, and per-account behavioral counters from `rw_graph` tables. A scheduled
   rebuild (`rebuild-interval-ms`) prunes expired edges, reconciles SQL tables, and emits `SPLIT`,
   `UPDATED`, or `DISSOLVED` changes.
6. **Priority-ordered subgraph truncation (`GET /v1/clusters/{id}/graph?maxNodes=`).** When a
   cluster's neighborhood exceeds `maxNodes` (default `120`, hard cap `500`), vertex selection
   prioritizes shared `STRONG` identifier hubs first, then cluster `ACCOUNT` nodes, then single-use
   `STRONG` identifiers, and finally shared `SUPPORTING` context nodes (including supernodes marked
   `in_core_cluster = false`).
