# ADR-0004: Transactional outbox, race-safe idempotency, and ordered Kafka relay

- **Status:** Accepted
- **Date:** 2026-11-06

## Context

Spec §5, §6.1, §7, and §10 require acknowledging `POST /v1/events` (`202 Accepted`) only after
durable persistence, returning the original acknowledgment on duplicate `event_id`s, never storing
raw PII, and publishing reliably to the single-partition `rw.events.accepted` ordering stream.

## Decisions

1. **Atomic `events` + `outbox` insert in `REQUIRES_NEW` (`TransactionalEventWriter`).** Writing
   both rows inside a dedicated `REQUIRES_NEW` transaction ensures either both commit or both roll
   back. If two concurrent threads race on the same new `event_id`, the loser's unique-constraint
   violation rolls back only the inner transaction so the outer service cleanly reads and returns
   the winner's acknowledgment (`duplicate = true`) without Hibernate session corruption.
2. **Hash before disk.** `EventIngestionServiceImpl` normalizes and HMAC-SHA256 hashes all
   identifiers before constructing `EventAccepted`, so neither `events.payload_json`,
   `outbox.payload_json`, nor Kafka ever sees raw cards, phones, emails, or IPs.
3. **Strict-order outbox relay (`OutboxRelayServiceImpl`).** Unpublished rows are polled in
   `id ASC` order and sent with `acks=all` + `enable.idempotence=true`. On transient broker errors,
   the batch stops at the failing row rather than skipping ahead, preserving ingestion ordering on
   `rw.events.accepted`.
4. **Edge guard filter (`PayloadGuardFilter`).** Enforces a per-caller CAS token-bucket rate limit
   (`429`) and wraps the servlet `InputStream` to enforce `max-payload-bytes` (`413`) even on
   chunked requests lacking a `Content-Length` header.

