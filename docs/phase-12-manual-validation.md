# Phase 12 manual validation and PSP/legal gate

`app.commerce.live-payments-enabled` defaults to **`false`** until every prerequisite below is signed off.

| Gate | Implemented safe default | Required owner sign-off |
| --- | --- | --- |
| Live PSP/payment partner | `live-payments-enabled=false`; checkout fails closed when disabled. | Signed PSP contract, sandbox E2E, timeout/retry SLA and production credentials. |
| Legal/settlement role | Single-shop pickup-first only; no multi-shop cart, no internal escrow/BNPL. | Legal sign-off on marketplace/intermediary role, refund/return policy and tax/invoice owner. |
| Money invariant | Exact integer `IRR` (`Long minorUnits`) in DB CHECK constraints, pricing, and append-only ledger. | Daily reconciliation owner and escalation path for `MISMATCH_DETECTED`. |
| Callback verification | `confirmVerifiedPayment` checks exact amount, idempotency key, and state machine before appending ledger row. | Verify real PSP server-to-server verification call and replay behavior in staging sandbox. |
