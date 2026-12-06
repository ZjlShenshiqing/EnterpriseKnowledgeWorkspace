package com.zjl.knowledge.entity;

import lombok.Data;

/** 超时扫描得到的任务与租约快照。 */
@Data
public class ReliableTaskLease {
    /** 任务 ID。 */
    private Long id;
    /** 扫描时的租约令牌。 */
    private String lockToken;
    /** 任务类型。 */
    private String taskType;
    /** 已持久化的任务载荷。 */
    private String payloadJson;
    /** 业务文档 ID。 */
    private Long bizId;
    /** 已持久化的任务阶段。 */
    private String stage;
}
