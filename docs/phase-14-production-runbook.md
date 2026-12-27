# Phase 14 — Production Runbook & Release-Candidate Evidence

**Date:** 2026-12-27  
**Release Verdict:** **NO-GO for public launch / live money** (external staging, signing, legal/PSP, DNS/TLS, and production Web bundle gates remain open).  
**Local Server RC Artifact:**
- File: `Rasteh-0.0.1-SNAPSHOT.jar`
- Size: `85,554,609` bytes
- SHA-256: `6E88458898F034CE1BD743C4A553BBA669F4D35D2F5679FCB91159140D8332BD`
- Server test suite: **143 / 143 passing** (`BUILD SUCCESSFUL`, including PostgreSQL Testcontainers Flyway `V0`–`V39` and `hibernate.ddl-auto=validate`).

## 1. Environment Matrix & Fail-Closed Defaults

| Flag | dev | staging | production (initial pilot) |
| --- | --- | --- | --- |
| `JPA_DDL_AUTO` | `validate` | `validate` | `validate` |
| `FLYWAY_BASELINE_ON_MIGRATE` | `false` | `false` | `false` |
| `APP_SEED_ENABLED` | `true` (manual only) | `false` | `false` |
| `PAYMENT_ENABLED` | `false` | sandbox only | `false` (until PSP sign-off) |
| `COMMERCE_LIVE_PAYMENTS_ENABLED` | `false` | `false` | `false` (until PSP sign-off) |
| `WALLET_ENABLED` | `false` | `false` | `false` |
| `ESCROW_PARTNER_ENABLED` | `false` | `false` | `false` (until licensed partner contract) |
| `LOGISTICS_PARTNER_COURIER_ENABLED` | `false` | `false` | `false` (until courier contract) |
| `LEGACY_LOCAL_UPLOAD_ENABLED` | `false` | `false` | `false` |
| `FEATURE_LIVE_ENABLED` | `false` | `false` | `false` |
| `WEB_SESSION_COOKIE_SECURE` | `false` | `true` | `true` |
| `OPENAPI_ENABLED` | `true` | `true` | `false` |

## 2. Container Runtime Hardening

Updated `Dockerfile`:
- Runs as dedicated non-root user `rasteh:rasteh`.
- Uses configurable `ARG BASE_IMAGE` for regional registry compatibility.
- Uses container-aware JVM memory sizing (`-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0`).
- Configures `HEALTHCHECK` against `/actuator/health/readiness`.

> Reminder: in CI before `docker build`, remove `build/libs/*-plain.jar` so `COPY build/libs/*.jar` copies only the executable `bootJar`.

## 3. Migration & Rollback Runbook (`V0`–`V39`)

1. Take a verified PostgreSQL snapshot / PITR restore point before any rollout.
2. Rehearse migrations on a sanitized staging clone (`FLYWAY_BASELINE_ON_MIGRATE=false`, `JPA_DDL_AUTO=validate`).
3. Verify `/actuator/health/readiness` returns `UP` and check `flyway_schema_history` shows version `39` with `success=true`.
4. **Rollback:** keep the prior image tag and JAR SHA-256 ready. Migrations are forward-only; roll back app code only when backward-compatible with the new schema, otherwise restore from the verified pre-deploy snapshot.

## 4. Incident Playbooks (Minimum)

- **Payment/PSP outage:** immediately set `PAYMENT_ENABLED=false` and `COMMERCE_LIVE_PAYMENTS_ENABLED=false`, restart pods, verify pending orders remain `PAYMENT_PENDING` for reconciliation (never auto-mark `PAID`).
- **Courier webhook anomaly / replay:** verify `LOGISTICS_WEBHOOK_SECRET` rotation and confirm duplicate `eventId` rows are idempotently ignored in `courier_webhook_events`.
- **Secret compromise:** rotate `JWT_SECRET_KEY`, DB password, SMS key, and webhook secrets in the secret manager; invalidate active refresh sessions and audit recent admin/partner logs (`partner_audit_logs`).
- **SMS/outbox outage:** monitor `notification_outbox` `FAILED`/`DEAD_LETTER` counts; app remains usable with in-app notifications.
- **Bad release:** redeploy prior signed image tag, confirm readiness probe, and run sample smoke checks.

## 5. External Gates Still Open (Must Be Closed Before GO)

- [ ] Real staging/prod PostgreSQL snapshot migration rehearsal & measured RPO/RTO restore drill.
- [ ] Real-domain DNS/TLS/HSTS, CORS allow-list, secure cookie domain, App Links & Universal Links.
- [ ] Production Web minified bundle (`:composeApp:jsBrowserProductionExecutableDistribution`) without OOM + CSP/SSR/Web Vitals.
- [ ] Signed Android release AAB (R8 + Play Data Safety + account deletion link).
- [ ] Signed iOS TestFlight archive on macOS (privacy manifest + App Store eligibility).
- [ ] ZarinPal sandbox callback/verify/replay E2E rehearsal + `PAYMENT_ENABLED=false` rollback evidence.
- [ ] Legal/Enamad/PSP/Terms/Privacy sign-off & live on-call alert delivery tests.
