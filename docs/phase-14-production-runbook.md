# Phase 14 — Production Runbook & Release-Candidate Evidence

**Date:** 2026-12-28  
**Release Verdict:** **NO-GO for public launch / live money** (external staging/prod DNS/TLS, signing, legal/PSP, live on-call alerts, and pilot cohorts remain open).  
**Local Server RC Artifact:**
- File: `Rasteh-0.0.1-SNAPSHOT.jar`
- Size: `85,615,431` bytes
- SHA-256: `767A1FC8E429A2C22EC054A106B3BB9990028FC1743C17F1F69830A44E6CD032`
- Server test suite: **160 / 160 passing** across **78** suites (`BUILD SUCCESSFUL`, including PostgreSQL Testcontainers Flyway `V0`–`V40` and `hibernate.ddl-auto=validate`).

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

## 3. Verified Local Docker PostgreSQL Drill (`V0`–`V40`, 2026-12-28)

Executed against a clean disposable `postgres:16-alpine` container (`Docker Desktop 29.2.1`, `JPA_DDL_AUTO=validate`, `FLYWAY_BASELINE_ON_MIGRATE=false`, `APP_SEED_ENABLED=false`, `PAYMENT_ENABLED=false`, `COMMERCE_LIVE_PAYMENTS_ENABLED=false`):
- **Production P0 bug found & fixed:** when `MAIL_HOST` is blank, Spring Boot's `MailHealthIndicator` marked `/actuator/health` as `503 DOWN`. Fixed by `management.health.mail.enabled=${MAIL_HEALTH_ENABLED:false}` in `application.properties`.
- **Docker packaging hardened:** added `.dockerignore` excluding `*-plain.jar` and parameterized `ARG JAR_FILE=build/libs/Rasteh-0.0.1-SNAPSHOT.jar` in `Dockerfile`.
- **Server boot time:** `16,404 ms`
- **`/actuator/health`:** `200 {"groups":["liveness","readiness"],"status":"UP"}`
- **`/actuator/health/readiness`:** `200 {"status":"UP"}`
- **Flyway source DB:** `41` migrations (`V0`–`V40`), all `success=true`, `175` public tables
- **`pg_dump -Fc` backup:** `350 ms`, `443,070` bytes, `SHA-256=b890b2747325a153464cef6d8b34d45a0f7386a9d6692c4935c0a64fbb400a29`
- **`pg_restore` into fresh empty DB (`RTO`):** `5,444 ms` (`5.44 s`)
- **Parity:** `DST_FLYWAY=41|0|40|t`, `DST_TABLES=175`, `PARITY_TABLES_MATCH=True`, `FLYWAY_CHECKSUM_PARITY=True`

## 4. Migration & Rollback Runbook (`V0`–`V40`)

1. Take a verified PostgreSQL snapshot / PITR restore point before any rollout.
2. Rehearse migrations on a sanitized staging clone (`FLYWAY_BASELINE_ON_MIGRATE=false`, `JPA_DDL_AUTO=validate`).
3. Verify `/actuator/health/readiness` returns `UP` and check `flyway_schema_history` shows version `40` with `success=true`.
4. **Rollback:** keep the prior image tag and JAR SHA-256 ready. Migrations are forward-only; roll back app code only when backward-compatible with the new schema, otherwise restore from the verified pre-deploy snapshot.

## 5. Incident Playbooks (Minimum)

- **Payment/PSP outage:** immediately set `PAYMENT_ENABLED=false` and `COMMERCE_LIVE_PAYMENTS_ENABLED=false`, restart pods, verify pending orders remain `PAYMENT_PENDING` for reconciliation (never auto-mark `PAID`).
- **Courier webhook anomaly / replay:** verify `LOGISTICS_WEBHOOK_SECRET` rotation and confirm duplicate `eventId` rows are idempotently ignored in `courier_webhook_events`.
- **Secret compromise:** rotate `JWT_SECRET_KEY`, DB password, SMS key, and webhook secrets in the secret manager; invalidate active refresh sessions and audit recent admin/partner logs (`partner_audit_logs`).
- **SMS/outbox outage:** monitor `notification_outbox` `FAILED`/`DEAD_LETTER` counts; app remains usable with in-app notifications.
- **Bad release:** redeploy prior signed image tag, confirm readiness probe, and run sample smoke checks.

## 6. Measured Web Bundle Sizes (`composeApp/build/dist/js/productionExecutable`)

| File | Raw | Gzip (Optimal) | SHA-256 (prefix) | Finding |
| --- | ---: | ---: | --- | --- |
| `composeApp.js.map` | `13,388,886` B | `3,552,413` B | `29447AFF6493` | Removed in future prod builds (`productionOptimize.js`: `devtool = false`) |
| `composeApp.js` | `9,420,141` B | `2,340,935` B | `1E639D9145F9` | 24.9% gzip ratio |
| `skiko.wasm` | `8,641,646` B | `3,283,123` B | `58CAA327BBAC` | 38.0% gzip ratio |
| `e9b28911e687b1ee6b42.wasm` | `8,641,646` B | `3,283,123` B | `58CAA327BBAC` | **Byte-for-byte duplicate** of `skiko.wasm`; exclude from CDN deploy |
| `skiko.mjs` | `632,832` B | `70,088` B | `4A561651D82D` | 11.1% gzip ratio |
| `typeface_fa.ttf` | `60,264` B | `33,710` B | `BDC2BF4A3BE2` | 55.9% gzip ratio |

## 7. External Gates Still Open (Must Be Closed Before GO)

- [x] Local Docker PostgreSQL `V0`–`V40` migration + `pg_dump`/`pg_restore` drill (`RTO=5.44s`, 175/175 tables, checksum parity verified).
- [ ] Full container image build/push in CI with fast registry egress (local pull of `docker.iranserver.com/eclipse-temurin:17-jre-alpine` ran at ~35 KB/s and was stopped).
- [ ] Real staging/prod PostgreSQL managed PITR snapshot restore drill.
- [ ] Real-domain DNS/TLS/HSTS, CORS allow-list, secure cookie domain, App Links & Universal Links.
- [ ] CDN deployment excluding duplicate `.wasm` and `.js.map` + CSP/SSR/Web Vitals check.
- [ ] Signed Android release AAB (R8 + Play Data Safety + account deletion link).
- [ ] Signed iOS TestFlight archive on macOS (privacy manifest + App Store eligibility).
- [ ] ZarinPal legal/finance/refund sign-off + live sandbox callback/verify/replay E2E rehearsal (`live-payments-enabled=false`).
- [ ] Live on-call alert delivery tests (PagerDuty/SMS/email) + Phase 11 device TalkBack/VoiceOver UX sessions + Phase 15 field interviews & 2 live Lalehzar cohorts.
