CREATE TABLE IF NOT EXISTS kb_agent_feedback (
    id BIGINT NOT NULL PRIMARY KEY COMMENT '主键',
    message_id BIGINT NOT NULL COMMENT '助手消息 ID',
    session_id BIGINT NOT NULL COMMENT '会话 ID',
    user_id BIGINT NOT NULL COMMENT '提交用户 ID',
    rating VARCHAR(32) NOT NULL COMMENT '评价 good/bad',
    comment VARCHAR(1000) NULL COMMENT '反馈评论',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_agent_feedback_message_user (message_id, user_id),
    KEY idx_agent_feedback_session_user (session_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Agent 回答反馈';
