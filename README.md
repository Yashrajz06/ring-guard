# RingWatch — Real-Time Fraud Ring Detection Platform

> Fraud rarely looks suspicious one transaction at a time. It looks suspicious when you see the connections.

RingWatch ingests account, login, payment, and chargeback events, maintains a live entity graph
(accounts, devices, cards, IPs, phones, emails, addresses), clusters connected entities incrementally
using union-find with IDF-style edge weighting and supernode degree caps, scores clusters transparently
across 8 behavioral and topology features, raises explainable alerts to analysts, and closes the
feedback loop with depth-bounded risk propagation.

> [!IMPORTANT]
> **Synthetic Data Disclosure:** All quantitative results in this project (`100.0%` precision,
> `100.0%` recall, `0.00%` Wi-Fi hard-negative false-positive rate, `94.5 ms` average / `118 ms` p95
> event-to-alert latency) are measured on **synthetic data** produced by the project's own seeded
> simulator ([`docs/evaluation-report.md`](./docs/evaluation-report.md)). No real customer data is used.

Full specification: [`RingWatch — Real-Time Fraud Graph Platform.md`](./RingWatch%20—%20Real-Time%20Fraud%20Graph%20Platform.md)  
Evaluation & Ablation Report: [`docs/evaluation-report.md`](./docs/evaluation-report.md)

---

## Repository Layout

```text
libs/
  event-contracts/      shared, versioned event schemas + HMAC hashing + JWT      [done]
  graph-core/           union-find, IDF weighting, expiry rebuild, propagation    [done]
services/
  simulator/            seeded traffic, hard negatives, fraud rings (port 8085)   [done]
  ingestion-service/    idempotent event API + transactional outbox (port 8081)   [done]
  graph-builder/        Kafka consumer + live entity/cluster graph  (port 8082)   [done]
  risk-scoring-service/ explainable cluster scoring + propagation   (port 8083)   [done]
  case-service/         alerts, cases, analyst auth, RBAC & audit   (port 8084)   [done]
  gateway/              routing, JWT RBAC validation, rate limiting (port 8080)   [done]
frontend/analyst-console/  Next.js analyst console (port 3000)                    [done]
load-tests/k6/          k6 ingestion & subgraph query benchmark                   [done]
infra/                  docker-compose, Kafka topics, Postgres init, Terraform    [done]
docs/                   ADRs (0001–0008), evaluation report, operational runbooks [done]
```

---

## Quick Start (Local Development)

Prerequisites: **Java 21**, **Maven 3.8+**, **Docker**, **Node 20+**.

### 1. Start Infrastructure (Kafka KRaft, PostgreSQL 16, Redis 7, Kafka UI)

```bash
cp infra/.env.example infra/.env
docker compose -f infra/docker-compose.yml up -d
```

| Component | Host Address | Notes |
| --- | --- | --- |
| **Kafka (KRaft)** | `localhost:19092` | Topics auto-created by `rw-kafka-init` |
| **PostgreSQL 16** | `localhost:5438` | Isolated DBs: `rw_ingestion`, `rw_graph`, `rw_scoring`, `rw_cases`, `rw_sim` |
| **Redis 7** | `localhost:16379` | Edge rate-limiting & caching |
| **Kafka UI** | `http://localhost:18090` | Inspect `rw.events.accepted`, `rw.clusters.changed`, `rw.alerts.raised`, `rw.cases.decisions`, `rw.dlq.*` |

### 2. Build & Run All Backend Tests (IntelliJ or CLI)

```bash
mvn test
```

In **IntelliJ IDEA**: *File → Open →* select root [`pom.xml`](./pom.xml) → *Open as Project*, then run:
- `GatewayApplication` (`:8080`)
- `IngestionServiceApplication` (`:8081`)
- `GraphBuilderApplication` (`:8082`)
- `RiskScoringApplication` (`:8083`)
- `CaseServiceApplication` (`:8084`)
- `SimulatorApplication` (`:8085`)

### 3. Start the Next.js Analyst Console (`:3000`)

```bash
cd frontend/analyst-console
npm install
npm run dev
```

Open `http://localhost:3000`. Seeded demo credentials (password `RingWatch#2026`):
- `analyst@ringwatch.io` (`ANALYST`)
- `lead@ringwatch.io` (`LEAD`)
- `admin@ringwatch.io` (`ADMIN`)

---

## Package Structure Convention

Every Spring Boot microservice under `com.ringwatch.<module>` strictly follows this 10-package layout:

```text
config/       Spring @Configuration, properties, Kafka/security filters
controller/   REST controllers (/v1/*)
domain/       enums (statuses, priorities, types)
exception/    custom exceptions + @RestControllerAdvice GlobalExceptionHandler
model/        JPA entities & domain records
repository/   Spring Data JPA repositories
request/      inbound request DTOs (snake_case)
response/     outbound response DTOs (snake_case)
service/      business logic interfaces + service/impl/ implementations
utils/        stateless helpers (hashing, correlation IDs, extractors)
```
