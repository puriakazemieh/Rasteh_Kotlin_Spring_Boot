-- Phase 08 follow-up: city/cluster columns for real DB-level filtering, normalization backfill, and optional pg_trgm index.
-- Expand-only and safe on PostgreSQL instances without pg_trgm extension privileges.

ALTER TABLE shop_locations_v1 ADD COLUMN IF NOT EXISTS city_id BIGINT REFERENCES cities(id);
ALTER TABLE shop_locations_v1 ADD COLUMN IF NOT EXISTS cluster_id UUID REFERENCES geo_clusters(id);
CREATE INDEX IF NOT EXISTS idx_shop_locations_v1_city_cluster ON shop_locations_v1(city_id, cluster_id);

-- Backfill normalized_title and normalized_name for existing canonical rows.
UPDATE canonical_products
SET normalized_title = lower(
    btrim(
        regexp_replace(
            translate(
                title,
                E'\u064A\u0649\u0643\u06AA\u0623\u0625\u0622\u0629\u06F0\u06F1\u06F2\u06F3\u06F4\u06F5\u06F6\u06F7\u06F8\u06F9\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669',
                E'\u06CC\u06CC\u06A9\u06A9\u0627\u0627\u0627\u064701234567890123456789'
            ),
            E'[\\s\u200C\u200D\u00A0]+',
            ' ',
            'g'
        )
    )
)
WHERE normalized_title IS NULL;

UPDATE shop_locations_v1
SET normalized_name = lower(
    btrim(
        regexp_replace(
            translate(
                name,
                E'\u064A\u0649\u0643\u06AA\u0623\u0625\u0622\u0629\u06F0\u06F1\u06F2\u06F3\u06F4\u06F5\u06F6\u06F7\u06F8\u06F9\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669',
                E'\u06CC\u06CC\u06A9\u06A9\u0627\u0627\u0627\u064701234567890123456789'
            ),
            E'[\\s\u200C\u200D\u00A0]+',
            ' ',
            'g'
        )
    )
)
WHERE normalized_name IS NULL;

-- Backfill city_id from legacy locations when linked.
UPDATE shop_locations_v1 sl
SET city_id = l.city_id
FROM locations l
WHERE sl.external_location_id = l.id
  AND sl.city_id IS NULL
  AND l.city_id IS NOT NULL;

-- Enable pg_trgm trigram GIN indexes when extension privileges allow.
DO $$
BEGIN
    CREATE EXTENSION IF NOT EXISTS pg_trgm;
    CREATE INDEX IF NOT EXISTS idx_canonical_products_title_trgm
        ON canonical_products USING gin (normalized_title gin_trgm_ops);
    CREATE INDEX IF NOT EXISTS idx_shop_locations_v1_name_trgm
        ON shop_locations_v1 USING gin (normalized_name gin_trgm_ops);
EXCEPTION
    WHEN insufficient_privilege OR undefined_file THEN
        RAISE NOTICE 'pg_trgm extension unavailable; falling back to btree normalized indexes';
END $$;
