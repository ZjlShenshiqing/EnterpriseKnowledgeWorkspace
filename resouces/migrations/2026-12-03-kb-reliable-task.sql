CREATE TABLE IF NOT EXISTS kb_reliable_task (
    id BIGINT NOT NULL PRIMARY KEY COMMENT '任务 ID',
    task_type VARCHAR(32) NOT NULL COMMENT '任务类型',
    biz_id BIGINT NULL COMMENT '业务 ID',
    idempotency_key VARCHAR(128) NOT NULL COMMENT '幂等键',
    status VARCHAR(20) NOT NULL COMMENT '任务状态',
    stage VARCHAR(64) NULL COMMENT '处理阶段',
    payload_json LONGTEXT NULL COMMENT '任务载荷',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '已重试次数',
    max_retry_count INT NOT NULL DEFAULT 3 COMMENT '最大重试次数',
    locked_at DATETIME NULL COMMENT '领取时间',
    locked_by VARCHAR(128) NULL COMMENT '执行节点',
    lock_token VARCHAR(64) NULL COMMENT '租约令牌',
    heartbeat_at DATETIME NULL COMMENT '心跳时间',
    next_retry_at DATETIME NULL COMMENT '下次执行时间',
    error_code VARCHAR(64) NULL COMMENT '错误码',
    error_message TEXT NULL COMMENT '错误信息',
    trace_id VARCHAR(64) NULL COMMENT '链路 ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_reliable_task_type_key (task_type, idempotency_key),
    KEY idx_reliable_task_due (task_type, status, next_retry_at),
    KEY idx_reliable_task_biz (biz_id),
    KEY idx_reliable_task_heartbeat (status, heartbeat_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='可靠任务表';

CREATE TABLE IF NOT EXISTS kb_chunk_staging (
    task_id BIGINT NOT NULL PRIMARY KEY COMMENT '分块任务 ID',
    document_id BIGINT NOT NULL COMMENT '文档 ID',
    content_text LONGTEXT NULL COMMENT '本次生成的完整正文',
    summary LONGTEXT NULL COMMENT '本次生成的摘要',
    chunk_count INT NOT NULL COMMENT '分块数量',
    KEY idx_chunk_staging_document (document_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='未发布分块文档';

CREATE TABLE IF NOT EXISTS kb_chunk_staging_item (
    task_id BIGINT NOT NULL COMMENT '分块任务 ID',
    id BIGINT NOT NULL COMMENT '分块 ID',
    document_id BIGINT NOT NULL COMMENT '文档 ID',
    chunk_index INT NOT NULL COMMENT '分块序号',
    chunk_text LONGTEXT NULL COMMENT '分块原文',
    content_hash VARCHAR(64) NULL COMMENT '正文哈希',
    char_count INT NULL COMMENT '字符数',
    token_count INT NULL COMMENT 'Token 数',
    vector_id VARCHAR(256) NULL COMMENT '向量 ID',
    enabled INT DEFAULT 1 COMMENT '是否启用',
    metadata_json LONGTEXT NULL COMMENT '元数据',
    created_by BIGINT NULL COMMENT '创建人',
    updated_by BIGINT NULL COMMENT '更新人',
    created_at TIMESTAMP NULL COMMENT '创建时间',
    updated_at TIMESTAMP NULL COMMENT '更新时间',
    PRIMARY KEY (task_id, id),
    UNIQUE KEY uk_chunk_staging_order (task_id, chunk_index),
    KEY idx_chunk_staging_item_document (document_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='未发布分块';
