-- Technical validation only. These tables are not formal engineering/system models.
CREATE TABLE tech_validation_record (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workshop_id BIGINT NOT NULL CHECK (workshop_id > 0),
    title VARCHAR(120) NOT NULL CHECK (length(btrim(title)) > 0),
    description VARCHAR(1000) NOT NULL DEFAULT '',
    created_by BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE INDEX ix_tech_record_workshop_id ON tech_validation_record (workshop_id, id DESC);

CREATE TABLE tech_validation_audit (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workshop_id BIGINT NOT NULL,
    record_id BIGINT NOT NULL REFERENCES tech_validation_record(id),
    action VARCHAR(20) NOT NULL CHECK (action IN ('CREATE', 'UPDATE')),
    actor_id BIGINT NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
