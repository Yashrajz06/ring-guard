# Runbooks: Graph Crash Recovery, DLQ Handling & Expiry Rebuild

## 1. Graph Builder Crash Recovery from Snapshot + Kafka Offset Replay (Spec §8.8)

### Symptoms
- `graph-builder` (`:8082`) restarts or loses in-memory state (`ringwatch_graph_nodes` drops to `0`).

### Automated & Manual Recovery Procedure
1. **Automatic Startup Hydration:** When `ringwatch.graph.hydrate-on-startup=true` (default), `graph-builder` automatically reconstructs nodes, edges, union-find parent pointers, active clusters, and per-account behavioral counters from `rw_graph` on `ApplicationReadyEvent`.
2. **Point-in-Time Snapshot Restore (`S3 / Local`):**
   ```bash
   # List available snapshots with Kafka offsets and graph versions
   curl -s http://localhost:8082/v1/graph/snapshots | jq .

   # Restore latest snapshot into memory and reset consumer offset watermark
   curl -s -X POST http://localhost:8082/v1/graph/snapshots/restore | jq .
   ```
3. **Why Replay is Safe:** `GraphSnapshot` restores the bounded `recentEventIds` deduplication window (`100,000` event IDs) and edge upserts use `min(first_seen)` / `max(last_seen)` semantics, so replaying events from the snapshot's `kafka_offset` never double-counts edges or payment totals.

---

## 2. Poison Message & Dead-Letter Queue (`rw.dlq.*`) Triage (Spec §7)

### Symptoms
- Messages appear on `rw.dlq.events.accepted`, `rw.dlq.clusters.changed`, `rw.dlq.alerts.raised`, or `rw.dlq.cases.decisions`.

### Procedure
1. Inspect the DLQ payload and exception headers in Kafka UI (`http://localhost:8090` → Topics → `rw.dlq.*`).
2. Each consumer retries transient errors at most twice (`FixedBackOff(500ms, 2)`) before routing malformed JSON or schema violations to the DLQ so poison messages never block the single-partition ordering stream.
3. After fixing the producer or schema issue, replay corrected payloads via `POST /v1/events` (carrying the original `Idempotency-Key`).

---

## 3. Edge-Expiry Connected-Components Rebuild (Spec §8.3)

### Symptoms
- Clusters contain edges older than `ringwatch.graph.edge-expiry-days` (`30` days) between scheduled 5-minute rebuild intervals.

### Procedure
```bash
# Trigger an immediate rebuild at current UTC time (or a specific reference_time)
curl -s -X POST http://localhost:8082/v1/graph/rebuild \
  -H "Content-Type: application/json" \
  -d '{}' | jq .
```
This prunes expired edges/nodes in memory and PostgreSQL `rw_graph`, reconciles split/dissolved clusters, and emits `SPLIT`, `UPDATED`, or `DISSOLVED` events to `rw.clusters.changed`.

