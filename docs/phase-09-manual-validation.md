# Phase 09 manual validation record

The following policy decisions are intentionally left unguessed in code and deferred to operational/product confirmation.

| Decision | Safe implementation default | Required owner confirmation |
| --- | --- | --- |
| Reservation financial deposit | Disabled — strictly non-financial quote/reservation lifecycle. | Defer any deposit/hold to Task 12 with licensed PSP decision. |
| Review ranking score | Typed badges only (`VERIFIED_PURCHASE`, `VERIFIED_RESERVATION_OR_VISIT`, `GENERAL`); no single blended score published. | Approve review weighting/ranking formula before publishing a composite score. |
| Visit verification privacy | One-time 6-digit SHA-256 hashed code with single-use replay guard; no precise GPS required. | Confirm SMS/QR delivery channel and support recovery flow in staging. |
| Reservation expiry SLA | Default 24h TTL (`1..72` hours clamped); scheduler/job triggers `expireOverdueReservations`. | Confirm per-category merchant response SLA and auto-reminder timing. |
| Moderation escalation | `moderation_reports` requires `auditNote` and records `reviewedByUserId`. | Define SLA and appeal reviewer rotation for live pilot. |

## Manual acceptance scenarios

- **Idempotency:** submit the same `idempotencyKey` twice to `POST /api/v1/trust/reservations` and verify the second call returns the existing reservation without creating a duplicate or issuing a new visit code.
- **Visit-code replay:** verify a confirmed reservation code once (`VISITED`, emits `trust_events` with `wvlo = TRUE`), then replay it and verify rejection.
- **WVLO integrity:** verify `CALL_TAPPED` and `DIRECTION_TAPPED` record `wvlo = FALSE`, and spoofing `VISIT_VERIFIED` on `/events/intent` is rejected.
