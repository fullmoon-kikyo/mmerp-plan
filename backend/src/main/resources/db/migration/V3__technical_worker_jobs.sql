CREATE TABLE tech_validation_job (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    request_key UUID NOT NULL UNIQUE,
    payload JSONB NOT NULL,
    result JSONB,
    state VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','RUNNING','SUCCEEDED','FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    max_attempts INTEGER NOT NULL DEFAULT 3 CHECK (max_attempts BETWEEN 1 AND 5),
    worker_id VARCHAR(80),
    lease_token UUID,
    lease_until TIMESTAMPTZ,
    heartbeat_at TIMESTAMPTZ,
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    error_code VARCHAR(40),
    CHECK (attempts <= max_attempts)
);
CREATE INDEX ix_tech_job_claim ON tech_validation_job (state, available_at, id);
