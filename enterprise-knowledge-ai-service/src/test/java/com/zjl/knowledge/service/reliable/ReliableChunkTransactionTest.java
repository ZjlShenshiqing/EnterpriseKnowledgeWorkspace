package com.zjl.knowledge.service.reliable;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.ReliableTaskLease;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkLogMapper;
import com.zjl.knowledge.mapper.KbChunkStagingMapper;
import com.zjl.knowledge.service.DocumentChunkingService;
import com.zjl.knowledge.service.VectorSyncService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReliableChunkTransactionTest {
    @Test
    void vectorFailureRollsBackDocumentAndLeavesTaskForRetry() {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:chunk_rollback;DB_CLOSE_DELAY=-1");
        JdbcTemplate jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE document_state (id BIGINT PRIMARY KEY, status VARCHAR(20))");
        jdbc.execute("CREATE TABLE published_chunk (text VARCHAR(20))");
        jdbc.execute("CREATE TABLE staged_chunk (text VARCHAR(20))");
        jdbc.update("INSERT INTO document_state VALUES (1, 'RUNNING')");
        jdbc.update("INSERT INTO published_chunk VALUES ('old')");
        var transactions = new TransactionTemplate(new DataSourceTransactionManager(source));
        ReliableTaskService tasks = mock(ReliableTaskService.class);
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        DocumentChunkingService chunking = mock(DocumentChunkingService.class);
        VectorSyncService vectorSync = mock(VectorSyncService.class);
        KbChunkStagingMapper staging = mock(KbChunkStagingMapper.class);
        when(staging.expectedCount(10L, 1L)).thenReturn(0);
        when(tasks.claim(eq(10L), anyString())).thenReturn("lease");
        ReliableTaskLease lease = new ReliableTaskLease();
        lease.setTaskType("CHUNK_TASK");
        lease.setPayloadJson("{\"documentId\":1,\"operatorUserId\":2}");
        ReliableTaskLease prepared = new ReliableTaskLease();
        prepared.setTaskType("CHUNK_TASK");
        prepared.setPayloadJson(lease.getPayloadJson());
        prepared.setStage("VECTOR_SYNC");
        when(mapper.lockLease(10L, "lease")).thenReturn(lease, prepared);
        when(mapper.markChunkPrepared(10L, "lease", "VECTOR_SYNC")).thenReturn(1);
        KbDocument running = new KbDocument();
        running.setStatus("RUNNING");
        when(documents.selectForUpdate(1L)).thenReturn(running);
        List<String> externalEffects = new ArrayList<>();
        when(chunking.prepareChunk(1L, 2L, 10L)).thenAnswer(invocation -> {
            jdbc.update("INSERT INTO staged_chunk VALUES ('new')");
            return true;
        });
        doAnswer(invocation -> {
            externalEffects.add("vector write attempted");
            throw new IllegalStateException("vector write failed");
        }).when(vectorSync).syncChunks(any(), any());

        new ReliableChunkWorker(tasks, mapper, documents, chunking, transactions, new ObjectMapper(),
                mock(KbDocumentChunkMapper.class), mock(KbDocumentChunkLogMapper.class), vectorSync, staging).process(10L);

        assertEquals("RUNNING", jdbc.queryForObject("SELECT status FROM document_state WHERE id=1", String.class));
        assertEquals("old", jdbc.queryForObject("SELECT text FROM published_chunk", String.class));
        assertEquals("new", jdbc.queryForObject("SELECT text FROM staged_chunk", String.class));
        assertEquals(List.of("vector write attempted"), externalEffects);
        verify(tasks).fail(eq(10L), eq("lease"), eq("CHUNK_FAILED"), anyString(), eq(30));
        verify(tasks, never()).complete(anyLong(), anyString());
    }
}
