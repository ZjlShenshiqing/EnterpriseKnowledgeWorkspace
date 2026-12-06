package com.zjl.knowledge.event;

/** 已持久化的分块任务通知。 */
public record ReliableChunkRequestedEvent(Long taskId) {}
