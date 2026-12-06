CREATE TABLE IF NOT EXISTS kb_eval_candidate (
    id BIGINT NOT NULL PRIMARY KEY,
    sample_json LONGTEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    review_reason VARCHAR(1000) NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by BIGINT NULL,
    reviewed_at TIMESTAMP NULL,
    KEY idx_eval_candidate_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kb_eval_candidate_audit (
    id BIGINT NOT NULL PRIMARY KEY,
    candidate_id BIGINT NOT NULL,
    action VARCHAR(32) NOT NULL,
    reason VARCHAR(1000) NULL,
    operator_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_eval_candidate_audit (candidate_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
