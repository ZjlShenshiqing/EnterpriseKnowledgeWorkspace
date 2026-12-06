package com.zjl.knowledge.service;

import com.zjl.knowledge.web.UserContext;

/**
 * 文档分块服务
 */
public interface DocumentChunkingService {

    void startChunk(Long documentId, UserContext user);

    void executeChunk(Long documentId, Long operatorUserId);

    /** 在事务中准备分块并保持文档不可检索，返回是否需要向量同步。 */
    boolean prepareChunk(Long documentId, Long operatorUserId, Long taskId);

    void executeChunkAsUser(Long documentId, UserContext user);
}
