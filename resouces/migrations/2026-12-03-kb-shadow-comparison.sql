CREATE TABLE IF NOT EXISTS kb_shadow_comparison (
    id BIGINT NOT NULL PRIMARY KEY,
    kb_id BIGINT NOT NULL,
    candidate_collection VARCHAR(255) NOT NULL,
    query_hash VARCHAR(64) NOT NULL,
    result_json LONGTEXT NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_shadow_kb_time (kb_id, created_at),
    KEY idx_shadow_user_time (created_by, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
