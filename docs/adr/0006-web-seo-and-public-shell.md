# ADR 0006: Web SEO and Public Catalog Shell

- **Status:** Accepted
- **Date:** 2026-12-27
- **Context:** The Compose Multiplatform Web app (`composeApp/src/webMain/resources/index.html`) renders into a Canvas/JS shell with no semantic HTML, headings, canonical links, or structured data when JavaScript is not executed. Marking Phase 08 SEO complete using only meta tags in the SPA shell is explicitly rejected.

## Decision

Expose lightweight, cacheable, server-rendered HTML pages directly from the Spring Boot backend under `/p/**`, plus `/robots.txt` and `/sitemap.xml`:

- `/p/products/{id}` — RTL Persian semantic HTML with `<title>`, `<meta name="description">`, `<link rel="canonical">`, `<h1>`, honest availability/freshness state, and `Product` + `Offer` + `BreadcrumbList` JSON-LD.
- `/p/shops/{id}` — RTL Persian semantic HTML with `LocalBusiness` + `BreadcrumbList` JSON-LD and honest empty/availability state.
- `/robots.txt` — allows `/p/`, disallows `/admin`, `/account`, `/cart`, `/checkout`, `/api/admin`.
- `/sitemap.xml` — generated from active canonical products and shop locations (capped for safety).

All interpolated values are HTML-escaped and JSON-LD strings are escaped against script-tag breakout.

## Consequences

- Crawlers and link-preview bots receive complete indexable HTML without executing JavaScript.
- Private/account/admin routes remain non-indexable (`noindex`/disallowed).
- Compose Web remains the interactive app shell; no duplicate frontend framework is introduced for MVP.

## Alternatives Considered

- **Meta tags only in `index.html`**: rejected (fails without-JS indexability).
- **Separate Next.js/SSR app**: deferred until public organic traffic justifies maintaining a second frontend stack.

## Revisit Trigger

Revisit when the pilot moves beyond the initial cluster or requires dynamic faceted landing pages with high-traffic edge caching.
