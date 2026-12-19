# ADR-0008: API Gateway routing, S3/local snapshot + offset replay recovery, and AWS Terraform design

- **Status:** Accepted
- **Date:** 2026-11-16

## Context

Spec §6, §8.8, §10, §12, and §18 require a unified API Gateway (`:8080`), deterministic crash
recovery from S3/local snapshots plus Kafka offset replay in `graph-builder`, and a cost-conscious
AWS deployment using Terraform and GitHub Actions CI/CD.

## Decisions

1. **Unified API Gateway (`services/gateway`, port `8080`).** Verifies JWTs and RBAC rules at the
   edge, applies per-caller CAS token-bucket rate limiting (`429`), sets CORS headers for the
   Next.js Analyst Console (`:3000`), propagates `X-Correlation-Id`, and forwards `/v1/**` requests
   to `ingestion` (`:8081`), `graph-builder` (`:8082`), `risk-scoring` (`:8083`), `case-service`
   (`:8084`), and `simulator` (`:8085`).
2. **Point-in-time Snapshot + Kafka Offset Replay (`SnapshotStorageServiceImpl`).** Exports
   `GraphSnapshot` (nodes, edges, union-find parent map, active clusters, and bounded
   `recentEventIds` dedupe set) alongside `AccountActivityView` counters and `lastKafkaOffset` to
   `s3://ringwatch-snapshots/snapshots/...` and records metadata in `rw_graph.snapshots`. On restore
   followed by Kafka offset replay, overlapping events are deduplicated by `recentEventIds` and
   idempotent `min`/`max` timestamp edge upserts.
3. **Cost-conscious AWS Terraform (`infra/terraform/`).** Provisions S3 buckets with lifecycle
   expiration rules (raw event archive → Glacier after 30 days, snapshot retention 14 days),
   RDS PostgreSQL `db.t4g.micro`, Secrets Manager for `RW_HASH_SECRET` and `RW_JWT_SECRET`, and
   ECS Fargate Spot task definitions behind an Application Load Balancer, with a one-command
   `terraform destroy` teardown workflow.

