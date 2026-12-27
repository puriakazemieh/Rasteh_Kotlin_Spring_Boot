# Phase 08 manual validation record

The following operational/product inputs are documented safely without guessing values in code.

| Decision | Safe implementation default | Required owner confirmation |
| --- | --- | --- |
| Geospatial engine | Indexed Haversine (`lat`, `lng` partial index on `shop_locations_v1`). | Enable PostGIS extension on managed DB and run `EXPLAIN ANALYZE` at 10x pilot dataset. |
| Public canonical base URL | `app.seo.base-url` property (defaults to `https://rasteh.ir`). | Confirm final production domain and CDN cache TTL for `/p/**` and `/sitemap.xml`. |
| Search relevance corpus | Deterministic token + exact + freshness + verified + nearby scorer with `rankingReasons[]`. | Publish a 50-query Persian golden corpus from pilot logs and track zero-result rate. |
| Sponsored placement cap | Separated at top, capped at `20%` of page size (`MAX_SPONSORED_SHARE = 0.2`), explicitly labeled `SPONSORED`. | Confirm commercial sponsorship rules and ad disclosure wording with legal/product. |
| Brand/typo alias table | `search_brand_aliases` table with `active` flag and audit note. | Seed initial electrical/Lalehzar brand aliases after pilot onboarding. |

## Manual acceptance scenarios

- **No-JS crawl check:** `curl -s https://<host>/p/products/<id>` must return `200`, Persian `<title>`, `<link rel="canonical">`, `<h1>`, and valid `application/ld+json`.
- **Robots/Sitemap:** `GET /robots.txt` must disallow `/admin`, `/account`, `/cart`, `/checkout` and link to `/sitemap.xml`.
- **Zero-result analytics:** Search a non-existent Persian term and verify a row is written in `search_events` with `zero_result = TRUE`.
