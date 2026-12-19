# RingWatch — Real-Time Fraud Graph Platform

**Project Specification v1.0**

> **Tagline:** Fraud rarely looks suspicious one transaction at a time. It looks suspicious when you see the connections.

|  |  |
| --- | --- |
| **Product type** | Streaming fraud-ring detection platform with an analyst console |
| **Architecture** | Event-driven Java microservices |
| **Backend** | Java 21, Spring Boot 3 |
| **Frontend** | Next.js, TypeScript |
| **Messaging** | Apache Kafka |
| **Storage** | PostgreSQL, Redis, S3 |
| **Deployment** | AWS (ECS Fargate or EC2 + Docker Compose), Terraform, GitHub Actions |

---

## 1. Executive Summary

RingWatch ingests account, login, and payment events and maintains a **live graph of entities**: accounts, devices, cards, IP addresses, phone numbers, and emails. Every event adds or refreshes nodes and edges. The system continuously groups connected entities into **clusters**, scores each cluster for fraud-ring behavior, and raises explainable alerts to human analysts within seconds.

Most portfolio fraud projects are per-transaction rule engines. RingWatch targets the harder and more realistic problem: **organized fraud**, where each account looks normal but the shared infrastructure behind them does not.

### Core value proposition

1. Detect fraud rings that per-transaction scoring misses.
2. Keep false positives low by weighting evidence (a rare shared device is strong; a shared university IP is weak).
3. Explain every alert with an evidence subgraph and ranked reasons.
4. Learn from analyst decisions through a feedback loop.
5. Prove detection quality with measured precision, recall, and latency on labeled synthetic data.

### Honest framing

Real fraud data is not publicly available. All quantitative results in this project are measured on **synthetic data produced by the project's own simulator**, which includes deliberately hard negatives. The README must say so plainly.

---

## 2. Problem Statement

A fraud ring might create 40 accounts that share 6 devices, 3 phone numbers, and a pool of stolen cards. Evaluated individually, each account has a clean history and normal-looking purchases. Evaluated as a connected group, the ring is obvious.

Building this detection is hard because:

- The graph changes with every event and must be updated incrementally.
- Merging clusters is cheap, but **splitting** them (when evidence ages out) is not.
- A single shared public IP or corporate NAT can connect thousands of innocent users into one giant false cluster (the **supernode problem**).
- Events arrive late and out of order.
- Analysts will not act on an opaque score; they need evidence.
- State held in memory must survive crashes without double-counting.

### Goals

- Event-to-alert latency in seconds, not minutes.
- Incremental graph and cluster maintenance.
- Supernode-aware evidence weighting.
- Explainable alerts and an analyst workflow.
- Crash recovery with deterministic state rebuild.
- Measured, reproducible evaluation.

### Non-goals (explicitly out of scope)

- Real payment processing or real customer data.
- Multi-tenant SaaS billing and organizations (a single tenant with analyst roles is sufficient; `tenant_id` columns may be reserved for later).
- Production-grade ML. An optional baseline model is a stretch goal only.
- Horizontal sharding of the graph across nodes (documented as future work).

---

## 3. Users and Use Cases

| User | Need |
| --- | --- |
| **Fraud analyst** | Review prioritized alerts, inspect the evidence graph, confirm or dismiss |
| **Fraud team lead** | See queue health, precision trends, and analyst throughput |
| **Platform engineer** | Operate the pipeline; monitor lag, latency, and recovery |
| **Demo/recruiter viewer** | Run a scenario and watch a ring get detected live |

### Example scenario: account farm

1. The simulator creates 30 accounts within 40 minutes.
2. They share 3 device fingerprints and 2 card hashes.
3. The Graph Builder links them into one cluster.
4. Risk Scoring computes a high score from shared-device ratio, creation burst, and card reuse.
5. An alert appears in the analyst console with the evidence subgraph.
6. The analyst confirms fraud; risk propagates to neighboring entities and future accounts touching those devices are scored higher immediately.

---

## 4. Scope

### MVP

- Event ingestion API with idempotency
- Labeled traffic and fraud-ring simulator
- Entity extraction and incremental graph updates
- Cluster maintenance with edge expiry and periodic rebuild
- Supernode-aware edge weighting
- Cluster risk scoring with explanations
- Alert queue, case workflow, and analyst decisions
- Feedback-driven risk propagation
- Analyst console with interactive graph view
- Snapshot and replay recovery
- Metrics, benchmarks, and an evaluation report
- AWS deployment with CI/CD

### Stretch goals

- Gradient-boosted model on cluster features compared against the rule baseline
- Entity search and "investigate this device" workflow
- Case export as PDF to S3
- Email or Slack alerting
- Graph sharding design document and prototype

---

## 5. Technology Stack

| Layer | Technology | Purpose |
| --- | --- | --- |
| Frontend | Next.js, TypeScript | Analyst console |
| UI | shadcn/ui, TanStack Query | Components and server state |
| Graph view | Cytoscape.js or react-force-graph | Interactive cluster visualization |
| Backend | Java 21, Spring Boot 3 | Services |
| Gateway | Spring Cloud Gateway | Routing, JWT validation, rate limits |
| Security | Spring Security | Authentication, role-based access |
| Streaming | Apache Kafka | Event backbone |
| Database | PostgreSQL | Durable entities, edges, clusters, cases |
| Cache | Redis | Hot entity lookups, dedupe windows |
| Object storage | Amazon S3 | Event archive, graph snapshots, reports |
| Observability | Micrometer, Prometheus, Grafana, OpenTelemetry | Metrics and traces |
| IaC and CI/CD | Terraform, GitHub Actions | Provisioning and delivery |
| Testing | JUnit 5, Testcontainers, k6 | Unit, integration, load |

### Architecture principles

- Start with the services listed below; split further only when justified.
- Each service owns its schema; no cross-service table access.
- Persist before acknowledging ingestion.
- All consumers are idempotent.
- Events are immutable and versioned.
- Prefer explainable logic over opaque scoring.
- Measure before claiming.

---

## 6. Microservice Architecture

| Service | Responsibility | Database |
| --- | --- | --- |
| **Gateway** | Routing, JWT validation, rate limiting | none |
| **Ingestion Service** | Validate events, enforce idempotency, persist, publish | `rw_ingestion` |
| **Graph Builder** | Extract entities, update graph, maintain clusters, snapshot and recover | `rw_graph` |
| **Risk Scoring Service** | Score clusters and entities, propagate risk, build evidence | `rw_scoring` |
| **Case Service** | Alerts, cases, analyst decisions, audit trail, auth and roles | `rw_cases` |
| **Simulator** | Generate normal traffic and labeled fraud rings | `rw_sim` (ground truth) |

Authentication and analyst accounts live inside the Case Service for the MVP. Extract an Identity service only if a boundary becomes justified.

### 6.1 Ingestion Service

- Authenticates the caller and validates the event schema.
- Enforces payload size limits and rate limits.
- Enforces idempotency using the client-supplied `event_id` (unique constraint).
- Writes the event and an **outbox record** in one transaction.
- An outbox publisher relays rows to Kafka, then marks them published. Duplicate publication is possible, so consumers must be idempotent.
- Archives raw events to S3 in batches.

### 6.2 Graph Builder

The most important service.

- Consumes `rw.events.accepted`.
- Extracts entities and creates or refreshes edges.
- Maintains the in-memory graph and union-find clusters.
- Applies edge weighting and supernode controls.
- Emits `rw.clusters.changed` whenever a cluster is created, grows, or merges.
- Persists entities, edges, and cluster membership to PostgreSQL.
- Writes periodic snapshots to S3 and recovers from snapshot plus Kafka replay.

**Single-writer design decision.** The MVP runs one active Graph Builder reading a single-partition ordering stream. This trades horizontal scalability for simple, provably correct state. Throughput limits are measured and documented; sharding by cluster is future work.

### 6.3 Risk Scoring Service

- Consumes `rw.clusters.changed` and `rw.cases.decisions`.
- Computes cluster scores and entity risk.
- Generates the evidence subgraph and ranked reasons.
- Emits `rw.alerts.raised` when a score crosses the configured threshold.
- Applies risk propagation after analyst confirmations.

### 6.4 Case Service

- Stores alerts, cases, and decisions (`CONFIRMED_FRAUD`, `DISMISSED`, `NEEDS_INFO`).
- Provides the analyst queue with priority ordering.
- Records an immutable audit trail of every action.
- Publishes decisions to `rw.cases.decisions`.
- Handles login, JWT issuance, and roles (`ANALYST`, `LEAD`, `ADMIN`).

### 6.5 Simulator

- Generates realistic background traffic, including hard negatives.
- Injects fraud patterns with **ground-truth labels** stored separately.
- Exposes a scenario API: start, stop, speed, pattern mix, seed.
- Deterministic given a seed so evaluations are reproducible.

---

## 7. Event Flow

```text
Simulator / Client
      |  POST /v1/events
      v
   Gateway --> Ingestion Service
                  |  validate, dedupe
                  v
        PostgreSQL transaction
         - insert event
         - insert outbox row
                  |
                  v
          Outbox publisher
                  |
                  v
        Kafka: rw.events.accepted
                  |
                  v
             Graph Builder
         - extract entities
         - upsert edges
         - update clusters
                  |
                  v
        Kafka: rw.clusters.changed
                  |
                  v
        Risk Scoring Service
         - score, explain
                  |
          score >= threshold
                  v
        Kafka: rw.alerts.raised
                  |
                  v
             Case Service --> Analyst Console
                  |
                  v
        Kafka: rw.cases.decisions --> Risk Scoring (propagation)
```

### Kafka topics

| Topic | Producer | Consumer | Notes |
| --- | --- | --- | --- |
| `rw.events.accepted` | Ingestion | Graph Builder | Single partition for ordering in MVP |
| `rw.clusters.changed` | Graph Builder | Risk Scoring | Keyed by cluster ID |
| `rw.alerts.raised` | Risk Scoring | Case Service | Keyed by cluster ID |
| `rw.cases.decisions` | Case Service | Risk Scoring | Feedback loop |
| `rw.dlq.*` | Any consumer | Operator | Poison messages, never retried in a tight loop |

All payloads are versioned JSON (or Avro if a schema registry is added). Consumers deduplicate by event ID and never assume global ordering beyond what the partitioning guarantees.

---

## 8. Graph Model and Algorithms

### 8.1 Entities and edges

**Entity types:** `ACCOUNT`, `DEVICE`, `CARD`, `IP`, `PHONE`, `EMAIL`, `ADDRESS`.

Identifiers are stored as salted hashes (never raw card numbers or emails).

**Edges** connect an `ACCOUNT` to an identifier it used: `ACCOUNT-DEVICE`, `ACCOUNT-CARD`, `ACCOUNT-IP`, and so on. Each edge stores `first_seen`, `last_seen`, `count`, and a computed `weight`.

Two accounts are related when they share an identifier node.

### 8.2 Edge weighting and supernode control

Not all shared identifiers are equal. Weight each identifier by how rare it is, in the spirit of inverse document frequency:

```text
weight(edge) = base(type) * log( N_accounts / (1 + degree(identifier)) )
```

- `base(type)` encodes prior strength: `CARD` and `DEVICE` high, `IP` low, `EMAIL domain` very low.
- High-degree identifiers receive low weight automatically.
- **Degree cap:** if an identifier's degree exceeds a configured cap (for example 50), it is marked a **supernode** and stops contributing merge edges. It remains visible as context but cannot join clusters.
- **Strong-edge rule:** only edges with `weight >= merge_threshold` and non-supernode identifiers merge clusters. Weaker edges add to the score as supporting evidence only.

The cap and thresholds are configuration, tuned against the simulator's hard negatives, and the tuning results go in the evaluation report.

### 8.3 Incremental clustering with expiry

Clusters are connected components over strong edges.

- **Merges** are handled incrementally with union-find (near-constant time).
- **Edge expiry:** edges older than the configured window (default 30 days of event time) stop counting.
- Union-find cannot split components, so the Graph Builder performs a **periodic rebuild**: it recomputes components from the active edge set in PostgreSQL, diffs against current clusters, and emits `cluster.split` and `cluster.updated` events.
- Between rebuilds the graph can only merge, never split. This staleness bound is documented and measured.

### 8.4 Cluster features and scoring

Features computed per cluster:

| Feature | Intuition |
| --- | --- |
| `account_count` | Larger clusters are riskier, with diminishing returns |
| `accounts_per_device` | Many accounts on few devices is a classic farm signal |
| `creation_burst` | Fraction of accounts created within a short window |
| `shared_card_ratio` | Cards used by multiple accounts |
| `chargeback_rate` | Known bad outcomes inside the cluster |
| `velocity` | Transactions per account per hour |
| `confirmed_fraud_neighbors` | Analyst-confirmed fraud entities in or adjacent to the cluster |
| `avg_edge_weight` | Overall evidence strength |

MVP scoring is a **transparent weighted sum** passed through a squashing function to produce a 0 to 1 score. Starting weights are configuration values, not magic numbers, and they are tuned and reported. Every contribution is recorded so the explanation is exact.

### 8.5 Risk propagation

When an analyst confirms fraud, seed risk on the confirmed entities and spread it to neighbors with decay:

```text
risk(neighbor) = max(risk(neighbor), decay * edge_weight_norm * risk(source))
depth <= 3, decay = 0.5 (configurable)
```

Propagation is bounded by depth and never crosses supernodes. Dismissals reduce the weight of the evidence pattern that triggered the alert, within configured limits.

### 8.6 Explainability

Every alert includes:

- The **evidence subgraph**: the cluster, its strongest edges, and the key shared identifiers.
- A **ranked reason list**, for example: "12 accounts share 2 devices (strongest, +0.31)"; "9 of 12 accounts created within 1 hour (+0.22)"; "3 cards used by more than 4 accounts (+0.15)".
- The score history for the cluster over time.

### 8.7 Late and out-of-order events

- Edge upserts are idempotent and use event time for `first_seen` and `last_seen` with min and max semantics, so arrival order does not change the final state.
- Events later than the allowed lateness window go to a late-event path: they still update the graph but are flagged in metrics.
- Cluster state converges to the same result regardless of ordering within the window. This is a tested invariant.

### 8.8 State recovery

1. The Graph Builder writes a snapshot (entities, edges, union-find parent array, Kafka offset) to S3 on an interval.
2. On restart it loads the latest snapshot, then replays Kafka from the stored offset.
3. Replay is idempotent because edge upserts and a bounded recent-event-ID set prevent double-counting.
4. Recovery time is measured and reported.

---

## 9. Database Design

Each service owns its schema. Key tables (abbreviated):

### Ingestion (`rw_ingestion`)

| Table | Key columns |
| --- | --- |
| `events` | `event_id` (unique), `type`, `payload` (jsonb), `occurred_at`, `received_at` |
| `outbox` | `id`, `event_id`, `topic`, `payload`, `published_at` |

### Graph (`rw_graph`)

| Table | Key columns |
| --- | --- |
| `entities` | `id`, `type`, `value_hash`, `first_seen`, `last_seen`, `degree`, `is_supernode` |
| `edges` | `account_id`, `identifier_id`, `type`, `first_seen`, `last_seen`, `count`, `weight` |
| `clusters` | `cluster_id`, `created_at`, `updated_at`, `size`, `status` |
| `cluster_members` | `cluster_id`, `entity_id`, `joined_at` |
| `snapshots` | `id`, `s3_key`, `kafka_offset`, `created_at` |

### Scoring (`rw_scoring`)

| Table | Key columns |
| --- | --- |
| `cluster_scores` | `cluster_id`, `score`, `features` (jsonb), `explanation` (jsonb), `computed_at` |
| `entity_risk` | `entity_id`, `risk`, `source`, `updated_at` |

### Cases (`rw_cases`)

| Table | Key columns |
| --- | --- |
| `analysts` | `id`, `email`, `password_hash`, `role` |
| `alerts` | `id`, `cluster_id`, `score`, `priority`, `status`, `created_at` |
| `cases` | `id`, `alert_id`, `assignee`, `status`, `opened_at`, `closed_at` |
| `decisions` | `id`, `case_id`, `analyst_id`, `decision`, `note`, `decided_at` |
| `audit_log` | `id`, `actor`, `action`, `target`, `details`, `at` (append-only) |

### Simulator (`rw_sim`)

| Table | Key columns |
| --- | --- |
| `scenarios` | `id`, `seed`, `config`, `started_at` |
| `ground_truth_rings` | `scenario_id`, `ring_id`, `pattern`, `account_ids`, `injected_at` |

### Retention and privacy

- Store only hashed identifiers in the graph.
- Archive raw events to S3 with lifecycle rules.
- Redact sensitive fields from logs.
- The audit log is append-only.

---

## 10. REST API

All endpoints are versioned under `/v1` and return structured errors with correlation IDs.

### Auth

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/auth/login` | Issue access and refresh tokens |
| POST | `/v1/auth/refresh` | Rotate refresh token |

### Ingestion

```http
POST /v1/events
Idempotency-Key: evt_10001
Authorization: Bearer <token>
```

```json
{
  "event_id": "evt_10001",
  "type": "payment.attempted",
  "occurred_at": "2026-11-05T18:30:00Z",
  "account_id": "acc_8841",
  "identifiers": {
    "device": "dev_a91f",
    "card": "card_77c2",
    "ip": "203.0.113.9",
    "email": "user@example.com",
    "phone": "+910000000000"
  },
  "amount": 2500,
  "currency": "INR"
}
```

Response `202 Accepted` with the stored event ID. Duplicate `event_id` returns the original acknowledgment, not an error.

### Alerts and cases

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/alerts?status=&minScore=` | Prioritized alert queue |
| GET | `/v1/clusters/{id}` | Cluster detail with members and features |
| GET | `/v1/clusters/{id}/graph?maxNodes=` | Evidence subgraph (capped) |
| GET | `/v1/clusters/{id}/explanation` | Ranked reasons and score history |
| POST | `/v1/cases/{id}/decision` | Confirm, dismiss, or request info |
| GET | `/v1/entities/{type}/{hash}` | Entity lookup with neighbors |

### Simulator and ops

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/sim/scenarios` | Start a scenario with seed and pattern mix |
| POST | `/v1/sim/scenarios/{id}/stop` | Stop a scenario |
| GET | `/v1/sim/scenarios/{id}/evaluation` | Precision, recall, and latency against ground truth |
| GET | `/v1/ops/stats` | Pipeline lag, throughput, queue depth |

### API rules

- Paginate every list endpoint.
- Role checks on every route (`ANALYST` can decide; `LEAD` sees team metrics; `ADMIN` manages config).
- Graph responses are capped by node count to keep the UI responsive.

---

## 11. Simulator and Ground Truth

The simulator is built **first** because everything else depends on realistic, labeled data.

### Background behavior

- Normal users with one or two devices and a stable card.
- **Hard negatives:** families sharing one device and card; office and university Wi-Fi with hundreds of users on one IP; shared household phone numbers; users who legitimately replace devices.
- Realistic time-of-day activity and event spacing.

### Injected fraud patterns

| Pattern | Description |
| --- | --- |
| **Account farm** | Many accounts created in a burst, few devices |
| **Card testing** | Many small payments across a pool of stolen cards |
| **Mule network** | Funds funneled through chains of linked accounts |
| **Slow-burn ring** | Same structure spread over days to evade burst features |

### Rules

- Every injected ring is recorded in `ground_truth_rings` with its members.
- Runs are seeded and fully reproducible.
- Difficulty knobs: ring size, noise level, identifier sharing rate, camouflage with legitimate-looking activity.
- Optional realism boost: use public datasets such as PaySim for transaction amounts and timing, while graph structure comes from the simulator.

---

## 12. Security

- JWT access tokens with refresh rotation and revocation; passwords hashed with a modern algorithm.
- Role-based access on every endpoint.
- Identifiers stored as salted hashes; secrets in AWS Secrets Manager; encryption at rest on RDS and S3.
- Input validation, payload size limits, and rate limiting at the gateway and ingestion.
- Structured logs with PII redaction.
- Append-only audit log of analyst actions.
- Dependency and container image scanning in CI.
- No public database access; private subnets for services and RDS.

---

## 13. Frontend (Analyst Console)

### Pages

| Page | Contents |
| --- | --- |
| **Login** | Analyst authentication |
| **Alert queue** | Prioritized list with score, size, age, status filters |
| **Cluster detail** | Members, features, score history, ranked reasons |
| **Graph explorer** | Interactive subgraph with node types color-coded and edge weight shown as thickness |
| **Case view** | Decision form, notes, audit trail |
| **Entity search** | Look up a device, card, or IP and see its neighbors |
| **Ops dashboard** | Throughput, event-to-alert latency, consumer lag |
| **Simulator control** | Start scenarios, watch detection live, view evaluation results |

### Notes

- Use TanStack Query for server state and SSE or short polling for live alert updates.
- Cap graph rendering at a configurable node count and provide expand-on-click for neighbors.
- Highlight the strongest evidence edges so the "why" is visible at a glance.

---

## 14. AWS Architecture

| AWS service | Usage |
| --- | --- |
| **S3** | Raw event archive, graph snapshots, exported case reports, static frontend |
| **CloudFront** | Frontend delivery |
| **MSK** (or Kinesis) | Event streaming (see cost note) |
| **RDS PostgreSQL** | One instance, separate databases and credentials per service |
| **ElastiCache Redis** | Hot lookups and dedupe (or a container in the demo environment) |
| **ECS Fargate** | Spring Boot services |
| **ECR** | Container images |
| **ALB** | Routing to services |
| **Secrets Manager, KMS** | Credentials and encryption keys |
| **CloudWatch** | Logs and alarms |
| **IAM** | Least-privilege task roles |

### Cost control (important)

MSK, NAT gateways, RDS, and always-on Fargate tasks are the main costs.

- Develop and benchmark locally with Docker Compose.
- For a cheaper deployment, run the services and Kafka via Docker Compose on a single EC2 instance, while still using S3, RDS or a containerized Postgres, CloudFront, and Secrets Manager.
- Provision the full ECS and MSK environment with Terraform only for demos and screenshots, then destroy it.
- Review current AWS pricing before provisioning.

---

## 15. Repository Structure

```text
ringwatch/
  services/
    gateway/
    ingestion-service/
    graph-builder/
    risk-scoring-service/
    case-service/
    simulator/
  libs/
    event-contracts/        # shared versioned event schemas
    graph-core/             # union-find, weighting, propagation (pure, heavily unit-tested)
  frontend/
    analyst-console/
  infra/
    terraform/
    docker-compose.yml
  load-tests/
    k6/
  docs/
    architecture.md
    evaluation-report.md
    decisions/              # ADRs
    runbooks/
  .github/workflows/
```

Keeping the graph algorithms in a pure `graph-core` library makes them easy to unit test and benchmark independently of Kafka and Spring.

---

## 16. CI/CD (GitHub Actions)

**On every pull request:** build, unit tests, Testcontainers integration tests, static analysis, dependency scan, frontend lint and tests.

**On merge to main:** build images, scan them, push to ECR, deploy to staging, run smoke tests.

**Manual promotion** to the demo environment, with rollback by redeploying the previous image tag.

---

## 17. Observability

### Metrics

- Ingestion rate and error rate
- Kafka consumer lag per consumer group
- Graph size: nodes, edges, clusters, supernode count
- Union-find merge rate and rebuild duration
- Event-to-alert latency histogram
- Alert volume and analyst decision mix
- Snapshot duration and recovery time

### Tracing and logging

- OpenTelemetry traces propagated across HTTP and Kafka using a correlation ID.
- Structured JSON logs with PII redaction.

### Alerts

Consumer lag above threshold, event-to-alert p95 breach, rebuild failures, snapshot failures, DLQ growth.

---

## 18. Testing and Evaluation

### Test layers

- **Unit:** union-find, edge weighting, scoring contributions, risk propagation, expiry logic.
- **Property-based:** cluster state converges identically under shuffled event order within the lateness window; replaying the same events twice yields the same graph.
- **Integration (Testcontainers):** Kafka, PostgreSQL, and Redis backed flows, including duplicate message handling and outbox publication.
- **Failure tests:** kill the Graph Builder mid-stream and verify snapshot-plus-replay recovery produces an identical graph; kill Risk Scoring and verify no alert is lost.
- **Security:** role enforcement on every route, input validation, rate limiting.

### Evaluation methodology

Run seeded simulator scenarios and compare detected clusters against `ground_truth_rings`.

| Metric | Definition |
| --- | --- |
| **Ring recall** | Share of injected rings detected (cluster overlap above a stated threshold) |
| **Ring precision** | Share of alerts that correspond to injected rings |
| **False-positive rate on hard negatives** | Alerts raised on families, offices, and campuses |
| **Detection latency** | p50 and p95 from the event completing the ring pattern to alert raised |
| **Throughput** | Sustained events per second at stated hardware |
| **Recovery time** | Crash to caught-up |
| **Memory per million entities** | Measured in the Graph Builder |

### Required ablation experiments

These make the evaluation credible:

1. Naive clustering with no weighting versus weighted edges with supernode caps. Show the false-positive difference.
2. Per-transaction scoring baseline versus graph-based detection on the same data.
3. Effect of the feedback loop on repeat-ring detection.

Publish results with seeds, configuration, and hardware in `docs/evaluation-report.md`. Do not claim numbers that were not measured.

---

## 19. Ten-Week Roadmap

| Week | Focus | Deliverable |
| --- | --- | --- |
| 1 | Repo, Docker Compose, event contracts, Ingestion Service with outbox | Events accepted and published to Kafka |
| 2 | Simulator: normal traffic, hard negatives, seeded determinism | Reproducible labeled datasets |
| 3 | Graph core library: entities, edges, union-find, weighting, unit and property tests | Tested `graph-core` |
| 4 | Graph Builder service, persistence, cluster events, edge expiry and rebuild | Live clusters from streaming events |
| 5 | Risk Scoring: features, scoring, evidence generation, supernode tuning | Explainable alerts |
| 6 | Case Service, auth and roles, decisions, risk propagation feedback | Closed feedback loop |
| 7 | Analyst console: queue, cluster detail, graph explorer, ops page | Usable console |
| 8 | Snapshot and recovery, failure tests, load tests, evaluation and ablations | Evaluation report with real numbers |
| 9 | Terraform, AWS deployment, observability dashboards | Cloud deployment |
| 10 | CI/CD, hardening, documentation, recorded demo | Demonstrable, documented product |

If time runs short, protect weeks 3 to 8. They contain the engineering that matters. Defer polish and cloud extras first.

---

## 20. Risks and Mitigations

| Risk | Mitigation |
| --- | --- |
| Scope creep | Hold to the MVP list; ML is stretch only |
| "Synthetic data proves nothing" | Include hard negatives, publish the simulator design, state limitations openly |
| Giant false clusters | Supernode caps, IDF-style weighting, ablation showing the effect |
| Single-writer throughput ceiling | Measure and document it; describe the sharding design as future work |
| Graph visualization time sink | Cap nodes per view and expand on demand |
| AWS cost overrun | Local-first development, short-lived demo deployments, teardown scripts |
| Stale clusters between rebuilds | Document and measure staleness; tune rebuild interval |

---

## 21. Definition of Done

- [ ] Events are durably persisted before acknowledgment, with idempotency enforced.
- [ ] Outbox publication is reliable and consumers tolerate duplicates.
- [ ] Graph updates are incremental and idempotent.
- [ ] Edge expiry and periodic rebuild work and are tested.
- [ ] Supernode handling is implemented and shown to reduce false positives.
- [ ] Cluster scores are transparent and every alert is explainable.
- [ ] Analysts can confirm or dismiss alerts, and feedback changes later scoring.
- [ ] Out-of-order and replay invariants are verified by property tests.
- [ ] Crash recovery from S3 snapshot plus replay is demonstrated and timed.
- [ ] Role-based access is enforced and tested.
- [ ] The console shows real data from the real APIs.
- [ ] Metrics, logs, and traces are available.
- [ ] Services are deployed on AWS with Terraform and automated CI/CD.
- [ ] The evaluation report documents precision, recall, latency, and ablations with seeds and hardware.
- [ ] The README states clearly that results are on synthetic data.

---

## 22. First Milestone

Do not build all services at once. Start with this vertical slice:

1. Define the event schema and Docker Compose for Kafka, PostgreSQL, and Redis.
2. Build the simulator with one normal-traffic generator and one injected account-farm ring.
3. Build `graph-core` (union-find plus weighting) with unit tests.
4. Build Ingestion and a minimal Graph Builder.
5. Print a log line when the injected ring forms a cluster.

When the injected ring is detected end to end, expand around that slice.

---

## 23. Resume Positioning

**Suggested title:** RingWatch: Real-Time Fraud Ring Detection Platform

**Technology line:** `Java 21 · Spring Boot · Kafka · PostgreSQL · Redis · AWS (S3, ECS, RDS, MSK) · Terraform · GitHub Actions · Next.js`

**Draft bullets (update only after implementation and measurement):**

- Built an event-driven fraud detection platform that maintains a live entity graph and detects fraud rings through incremental union-find clustering with IDF-style, supernode-aware edge weighting.
- Designed idempotent, replayable stream processing with transactional outbox publication and snapshot-plus-replay crash recovery.
- Implemented explainable cluster scoring, evidence subgraphs, and an analyst feedback loop with bounded risk propagation.
- Built a seeded, labeled traffic simulator with hard negatives; measured X% precision, Y% recall, and Z ms p95 event-to-alert latency on synthetic data.
- Deployed on AWS using S3, ECS, RDS, and Terraform with GitHub Actions CI/CD and Prometheus and Grafana observability.

**Rule:** replace X, Y, and Z only with numbers from your own evaluation report. State that data is synthetic.

---

## 24. Final Decisions

| Decision | Choice |
| --- | --- |
| Product | Real-time fraud ring detection |
| Graph storage | In-memory union-find in Graph Builder, PostgreSQL for durability |
| Concurrency model | Single writer for correctness in MVP; sharding is future work |
| Clustering | Union-find merges plus periodic rebuild for expiry |
| Evidence handling | IDF-style weights, degree caps, strong-edge merge rule |
| Detection | Transparent weighted scoring; ML optional |
| Messaging | Kafka with outbox and idempotent consumers |
| Frontend | Next.js analyst console with capped graph views |
| Cloud | AWS with S3, ECS Fargate, RDS, MSK for demos |
| Evaluation | Seeded synthetic scenarios with ablations |

## Closing Recommendation

The impressive part of this project is not the number of services. It is being able to show a fraud ring forming in a live graph, explain exactly why it was flagged, kill the Graph Builder mid-stream, watch it recover to an identical state, and back every claim with measured results. Build the simulator and graph core first, measure honestly, and the rest follows.
