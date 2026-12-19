# ADR-0007: Case Service authentication, refresh token rotation, RBAC, and append-only audit log

- **Status:** Accepted
- **Date:** 2026-11-16

## Context

Spec §6.4, §9, §10, and §12 require a Case Service (`rw_cases`, port `8084`) that manages analyst
accounts, issues short-lived access tokens and rotatable refresh tokens, enforces `ANALYST` /
`LEAD` / `ADMIN` role checks on every route, consumes `rw.alerts.raised`, manages case workflows,
publishes analyst decisions to `rw.cases.decisions`, and records an immutable audit trail.

## Decisions

1. **Salted PBKDF2-HMAC-SHA256 + RFC 7519 HS256 JWT (`PasswordHasher`, `JwtTokenUtils`).**
   Passwords are stored as salted `PBKDF2WithHmacSHA256` hashes (`65,536` iterations) and verified
   in constant time (`MessageDigest.isEqual`). `POST /v1/auth/refresh` immediately revokes the
   presented `refresh_tokens.token_id` and issues a new pair, preventing refresh-token replay.
2. **Route- and action-level RBAC (`RbacAuthFilter`, `CaseWorkflowServiceImpl`).**
   `ANALYST` can view alerts/cases and record case decisions (`CONFIRMED_FRAUD`, `DISMISSED`,
   `NEEDS_INFO`) or self-assign cases; `LEAD` and `ADMIN` can assign cases to any analyst and query
   team metrics (`/v1/ops/stats`) and `/v1/audit`.
3. **Append-only `audit_log` & transactional `decision_outbox`.** Every login, refresh, alert/case
   creation, assignment, and decision inserts an immutable `AuditLogEntity` (`updatable = false`)
   in the same PostgreSQL transaction as the state change and `decision_outbox` row.

