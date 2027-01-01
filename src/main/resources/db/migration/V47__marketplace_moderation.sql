ALTER TABLE shops
    ADD COLUMN rejection_reason text,
    ADD COLUMN reviewed_by_user_id bigint REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN reviewed_at timestamp with time zone,
    ADD COLUMN review_revision bigint NOT NULL DEFAULT 0;

ALTER TABLE reports ADD COLUMN decision_revision bigint NOT NULL DEFAULT 0;

CREATE TABLE marketplace_report_decisions (
    report_id bigint NOT NULL REFERENCES reports(id) ON DELETE CASCADE,
    revision bigint NOT NULL,
    previous_status varchar(20) NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('RESOLVED', 'DISMISSED')),
    actor_user_id bigint,
    reason text,
    decided_at timestamp with time zone NOT NULL DEFAULT current_timestamp,
    PRIMARY KEY (report_id, revision)
);

CREATE INDEX personal_ads_review_queue ON personal_ads (submitted_at, id)
    WHERE state IN ('PENDING', 'APPEALED', 'REPORTED');
CREATE INDEX personal_ads_duplicate_review ON personal_ads (city_id, category_id);
