# Phase 10 manual validation record

The following operational inputs are documented safely without guessing values in code.

| Decision | Safe implementation default | Required owner confirmation |
| --- | --- | --- |
| Offline agent data retention | Drafts stored server-side after sync with `client_idempotency_key`; zero financial columns exposed. | Confirm local device encrypted storage TTL and purge policy on logout. |
| Multi-shop vendor selector | Explicit `shopLocationId` required for `/api/v1/workspaces/vendor/{shopLocationId}/today`; never defaults to first shop. | Verify multi-shop deep-link switching on Android/Web with a 2-shop vendor account. |
| Admin exception queue | SQL-counted projections (`openReports`, `pendingApplications`, `staleOffers`, `pendingMerges`). | Add payment/reconciliation anomalies only after Task 12 financial permission rollout. |
| Admin audit reason | Mandatory non-blank reason (>= 3 chars) saved to `workspace_audit_events`. | Define audit retention duration and export policy with compliance. |

## Manual acceptance scenarios

- **Multi-shop isolation:** request `/api/v1/workspaces/vendor/<other-shop-id>/today` as a different vendor and confirm denial.
- **Agent least privilege:** verify `/api/v1/workspaces/agent/summary` returns only draft counts and agent capabilities (zero wallet/order/settlement fields).
- **Offline sync idempotency:** submit the same `clientIdempotencyKey` twice to `/api/v1/workspaces/agent/drafts/sync` and confirm a single row is persisted.
