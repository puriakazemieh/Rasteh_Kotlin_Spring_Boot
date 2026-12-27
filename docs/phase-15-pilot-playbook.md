# Phase 15 — Micro-Cluster Pilot Playbook (Tehran / Lalehzar Electrical)

**Status:** Instrumentation & WVLO backend ready (`V40`); live field execution NOT yet started.

## 1. North Star Metric (`WVLO`)
`Weekly Verified Local Outcomes (WVLO)` = unique `(consumerHash, shopLocationId)` pairs per ISO week with at least one verified outcome (`PURCHASE_COMPLETED`, `PICKUP_CONFIRMED`, `RESERVATION_FULFILLED`, `VERIFIED_VISIT`, or `ACCEPTED_QUOTE`).  
Enforced by `UNIQUE (week_key, consumer_hash, shop_location_id)` in `verified_local_outcomes` and `WvloCalculator`.

## 2. Privacy & Consent Rules
- All analytics events via `POST /api/v1/pilot/events` require `consentGranted=true`, `schemaVersion >= 1`, `idempotencyKey`, and a pseudonymous `actorHash` (rejects emails & Iranian mobile numbers).
- Admin reports (`GET /api/v1/admin/pilot/wvlo`, `GET /api/v1/admin/pilot/experiments`) require `ADMIN`/`SUPERADMIN`.

## 3. Field Rollout Checklist (Must Be Executed with Real Users)
- [ ] Score & lock initial micro-cluster (default: Tehran / Lalehzar — electrical goods).
- [ ] Conduct ≥15 merchant interviews, ≥15 consumer interviews, and ≥3 stakeholder interviews.
- [ ] Run concierge onboarding + QR/OTP claims (reward agents on activation + 30-day retention, never raw signups).
- [ ] Evaluate at least 2 weekly cohorts against initial hypotheses:
  - ≥60% verified-active eligible shops
  - ≥85% fresh `BUYABLE` offers
  - <15% no-result rate
  - <3% out-of-stock cancellation rate
  - <1% serious complaint rate
- [ ] Run controlled monetization experiment (Pro / transparent labeled local deal) with exposure cap & zero guardrail breach.
- [ ] Record signed `Scale / Iterate / Stop` decision log.
