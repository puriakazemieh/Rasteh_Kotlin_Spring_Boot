# Phase 13 manual validation record

| Decision | Safe implementation default | Required owner confirmation |
| --- | --- | --- |
| Object storage / CDN | Random `private/` or `public/` object keys, original filename stored only as sanitized metadata, magic-byte validation blocks SVG/HTML/JS and MIME spoofs. | Configure production S3-compatible bucket, data residency, IAM, signed-URL TTL, and AV scanner worker. |
| Notification providers | Transactional `notification_outbox` with `dedupe_key`, mandatory vs preference check, and 5-attempt dead-letter cutoff. | Connect SMS/push/email provider adapters and verify sandbox timeout/fallback. |
| Live/video parity | Unsupported live/video features remain gated off until multi-platform adapters exist. | Confirm target support matrix before enabling live shopping. |
| Moderation SLA | `CRITICAL=2h`, `HIGH=8h`, `MEDIUM=24h`, `LOW=72h` with required `audit_note`. | Assign on-call moderation team and escalation macros. |
