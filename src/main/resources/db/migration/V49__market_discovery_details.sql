ALTER TABLE personal_ads ALTER COLUMN neighborhood TYPE varchar(120);
ALTER TABLE personal_ads ADD COLUMN neighborhood_id uuid REFERENCES neighborhoods(id);
ALTER TABLE personal_ads ADD COLUMN media_request_digest varchar(64);
CREATE TABLE personal_ad_photos (
    ad_id uuid NOT NULL REFERENCES personal_ads(id) ON DELETE CASCADE,
    ordinal integer NOT NULL CHECK (ordinal BETWEEN 2 AND 8),
    photo text NOT NULL,
    PRIMARY KEY (ad_id, ordinal)
);
CREATE INDEX personal_ads_neighborhood ON personal_ads (neighborhood_id) WHERE state = 'ACTIVE';

ALTER TABLE saved_searches
    ADD COLUMN min_price_minor_units bigint,
    ADD COLUMN category_id bigint REFERENCES rastehs(id) ON DELETE SET NULL,
    ADD COLUMN sort_key varchar(24),
    ADD COLUMN fresh_only boolean NOT NULL DEFAULT false,
    ADD COLUMN condition_key varchar(20),
    ADD COLUMN neighborhood_ids jsonb NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN filter_version integer NOT NULL DEFAULT 0;

CREATE TABLE market_route_steps (
    shop_id bigint NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
    ordinal integer NOT NULL CHECK (ordinal > 0),
    title varchar(120) NOT NULL,
    instruction varchar(420) NOT NULL,
    distance_meters integer CHECK (distance_meters >= 0),
    PRIMARY KEY (shop_id, ordinal)
);
