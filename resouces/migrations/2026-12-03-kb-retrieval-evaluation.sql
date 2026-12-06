CREATE TABLE IF NOT EXISTS kb_eval_dataset (
    id BIGINT NOT NULL PRIMARY KEY,
    version VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    samples_json LONGTEXT NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_eval_dataset_version (version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS kb_eval_run (
    id BIGINT NOT NULL PRIMARY KEY,
    dataset_id BIGINT NOT NULL,
    kb_id BIGINT NOT NULL,
    top_k INT NOT NULL,
    metrics_json LONGTEXT NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_eval_run_dataset (dataset_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
