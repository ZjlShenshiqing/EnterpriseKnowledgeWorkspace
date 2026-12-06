CREATE TABLE IF NOT EXISTS kb_candidate_generation (
    id BIGINT NOT NULL PRIMARY KEY,
    kb_id BIGINT NOT NULL,
    collection_name VARCHAR(128) NOT NULL,
    retrieval_mode VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    document_count INT NOT NULL,
    indexed_count INT NOT NULL DEFAULT 0,
    skipped_count INT NOT NULL DEFAULT 0,
    failed_ids_json LONGTEXT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_candidate_generation_collection (collection_name),
    KEY idx_candidate_generation_user (created_by, created_at),
    KEY idx_candidate_generation_kb (kb_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
