package com.zjl.knowledge.service.reliable;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.mapper.KbChunkStagingMapper;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentChunkLogMapper;
import com.zjl.knowledge.service.DocumentChunkingService;
import com.zjl.knowledge.service.VectorSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class ReliableTaskMySqlIntegrationTest {
    @Test
    void migrationSqlSupportsCompetingClaimsAndAtomicStagedPublication() throws Exception {
        assertTrue(System.getenv("KNOWLEDGE_TEST_JDBC_URL").matches(
                "jdbc:mysql://127\\.0\\.0\\.1:3306/ekw_codex_[a-z0-9]+(?:\\?.*)?"),
                "仅允许连接本地隔离测试库");
        DriverManagerDataSource ds = new DriverManagerDataSource(System.getenv("KNOWLEDGE_TEST_JDBC_URL"),
                System.getenv("KNOWLEDGE_TEST_JDBC_USER"), System.getenv("KNOWLEDGE_TEST_JDBC_PASSWORD"));
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(ReliableTaskMapper.class);
        configuration.addMapper(KbChunkStagingMapper.class);
        configuration.addMapper(KbDocumentMapper.class);
        configuration.addMapper(KbDocumentChunkMapper.class);
        configuration.addMapper(KbDocumentChunkLogMapper.class);
        MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(configuration);
        SqlSessionTemplate session = new SqlSessionTemplate(factory.getObject());
        ReliableTaskMapper tasks = session.getMapper(ReliableTaskMapper.class);
        KbChunkStagingMapper staging = session.getMapper(KbChunkStagingMapper.class);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        jdbc.update("INSERT INTO kb_document(id,title,owner_id,permission_type,status,deleted) "
                + "VALUES (1001,'test',7,'ALL','RUNNING',0)");
        jdbc.update("INSERT INTO kb_document_chunk(id,document_id,chunk_index,chunk_text) VALUES (2001,1001,0,'old')");
        assertEquals(1, tasks.enqueue(3001L, "CHUNK_TASK", 1001L, "integration-1001", "{}", 3));

        var pool = Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> tasks.claim(3001L, "one", "token-one"));
            var two = pool.submit(() -> tasks.claim(3001L, "two", "token-two"));
            assertEquals(1, one.get(10, TimeUnit.SECONDS) + two.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
        String token = jdbc.queryForObject("SELECT lock_token FROM kb_reliable_task WHERE id=3001", String.class);
        assertEquals(0, tasks.complete(3001L, "wrong-token"));
        assertEquals(1, tasks.markChunkPrepared(3001L, token, "VECTOR_SYNC"));

        KbDocumentChunk chunk = new KbDocumentChunk();
        chunk.setId(2002L);
        chunk.setDocumentId(1001L);
        chunk.setChunkIndex(0);
        chunk.setChunkText("new");
        chunk.setEnabled(1);
        chunk.setCreatedAt(LocalDateTime.now());
        chunk.setUpdatedAt(LocalDateTime.now());
        assertEquals(1, staging.insertHeader(3001L, 1001L, "new body", "new summary", 1));
        assertEquals(1, staging.insertItem(3001L, chunk));
        assertEquals(1, staging.expectedCount(3001L, 1001L));
        assertEquals("new", staging.selectItems(3001L, 1001L).get(0).getChunkText());

        assertThrows(IllegalStateException.class, () -> tx.execute(status -> {
            jdbc.update("DELETE FROM kb_document_chunk WHERE document_id=1001");
            assertEquals(1, staging.publishItems(3001L, 1001L));
            assertEquals(1, staging.publishDocument(3001L, 1001L));
            throw new IllegalStateException("simulate failure before commit");
        }));
        assertEquals(List.of("old"), jdbc.queryForList("SELECT chunk_text FROM kb_document_chunk WHERE document_id=1001", String.class));
        assertEquals("RUNNING", jdbc.queryForObject("SELECT status FROM kb_document WHERE id=1001", String.class));

        tx.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM kb_document_chunk WHERE document_id=1001");
            assertEquals(1, staging.publishItems(3001L, 1001L));
            assertEquals(1, staging.publishDocument(3001L, 1001L));
            assertEquals(1, tasks.complete(3001L, token));
            staging.deleteItems(3001L);
            staging.deleteHeader(3001L);
        });
        assertEquals(List.of("new"), jdbc.queryForList("SELECT chunk_text FROM kb_document_chunk WHERE document_id=1001", String.class));
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM kb_document WHERE id=1001", String.class));
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM kb_reliable_task WHERE id=3001", String.class));

        jdbc.update("INSERT INTO kb_document(id,title,owner_id,permission_type,status,deleted) "
                + "VALUES (1002,'retry test',7,'ALL','RUNNING',0)");
        jdbc.update("INSERT INTO kb_document_chunk(id,document_id,chunk_index,chunk_text) VALUES (2010,1002,0,'original')");
        tasks.enqueue(3002L, "CHUNK_TASK", 1002L, "integration-1002",
                "{\"documentId\":1002,\"operatorUserId\":7}", 3);
        DocumentChunkingService chunking = mock(DocumentChunkingService.class);
        VectorSyncService vectors = mock(VectorSyncService.class);
        when(chunking.prepareChunk(1002L, 7L, 3002L)).thenAnswer(invocation -> {
            KbDocumentChunk item = new KbDocumentChunk();
            item.setId(2011L);
            item.setDocumentId(1002L);
            item.setChunkIndex(0);
            item.setChunkText("replacement");
            item.setEnabled(1);
            item.setCreatedAt(LocalDateTime.now());
            item.setUpdatedAt(LocalDateTime.now());
            staging.insertHeader(3002L, 1002L, "replacement", "summary", 1);
            staging.insertItem(3002L, item);
            return true;
        });
        doThrow(new IllegalStateException("vector unavailable")).doNothing().when(vectors).syncChunks(any(), any());
        var worker = new ReliableChunkWorker(new ReliableTaskService(tasks), tasks,
                session.getMapper(KbDocumentMapper.class), chunking, tx, new ObjectMapper(),
                session.getMapper(KbDocumentChunkMapper.class), session.getMapper(KbDocumentChunkLogMapper.class),
                vectors, staging);
        worker.process(3002L);
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM kb_reliable_task WHERE id=3002", String.class));
        assertEquals("VECTOR_SYNC", jdbc.queryForObject("SELECT stage FROM kb_reliable_task WHERE id=3002", String.class));
        assertEquals("RUNNING", jdbc.queryForObject("SELECT status FROM kb_document WHERE id=1002", String.class));
        assertEquals(List.of("original"), jdbc.queryForList("SELECT chunk_text FROM kb_document_chunk WHERE document_id=1002", String.class));
        jdbc.update("UPDATE kb_reliable_task SET next_retry_at=NULL WHERE id=3002");
        worker.process(3002L);
        verify(chunking, times(1)).prepareChunk(1002L, 7L, 3002L);
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM kb_reliable_task WHERE id=3002", String.class));
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM kb_document WHERE id=1002", String.class));
        assertEquals(List.of("replacement"), jdbc.queryForList("SELECT chunk_text FROM kb_document_chunk WHERE document_id=1002", String.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM kb_chunk_staging WHERE task_id=3002", Integer.class));

        jdbc.update("INSERT INTO kb_document(id,title,owner_id,permission_type,status,deleted) "
                + "VALUES (1004,'lock test',7,'ALL','SUCCESS',0)");
        var lockPool = Executors.newFixedThreadPool(2);
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            var starter = lockPool.submit(() -> tx.execute(status -> {
                jdbc.update("UPDATE kb_document SET status='RUNNING' WHERE id=1004");
                acquired.countDown();
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("lock timeout");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                return null;
            }));
            assertTrue(acquired.await(10, TimeUnit.SECONDS));
            var editor = lockPool.submit(() -> tx.execute(status ->
                    session.getMapper(KbDocumentMapper.class).selectForUpdate(1004L).getStatus()));
            assertThrows(TimeoutException.class, () -> editor.get(200, TimeUnit.MILLISECONDS));
            release.countDown();
            starter.get(10, TimeUnit.SECONDS);
            assertEquals("RUNNING", editor.get(10, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            lockPool.shutdownNow();
        }

        jdbc.update("INSERT INTO kb_document(id,title,owner_id,permission_type,status,deleted) "
                + "VALUES (1005,'config changed',7,'ALL','FAILED',0)");
        tasks.enqueue(3010L, "CHUNK_TASK", 1005L, "integration-old", "{}", 3);
        tasks.enqueue(3011L, "CHUNK_TASK", 1005L, "integration-new", "{}", 3);
        jdbc.update("UPDATE kb_reliable_task SET status='FAILED', stage='VECTOR_SYNC', error_code='CHUNK_FAILED', "
                + "updated_at=TIMESTAMPADD(HOUR,-2,NOW()), created_at=TIMESTAMPADD(HOUR,-3,NOW()) WHERE id=3010");
        jdbc.update("UPDATE kb_reliable_task SET status='FAILED', stage='VECTOR_SYNC', error_code='CHUNK_FAILED', "
                + "updated_at=TIMESTAMPADD(HOUR,-2,NOW()), created_at=TIMESTAMPADD(HOUR,-2,NOW()) WHERE id=3011");
        var recovery = new ReliableChunkRecoveryService(tasks, session.getMapper(KbDocumentMapper.class));
        assertEquals(Integer.valueOf(1), tx.execute(status -> recovery.retryFailedChunks()));
        assertEquals("FAILED", jdbc.queryForObject("SELECT status FROM kb_reliable_task WHERE id=3010", String.class));
        assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM kb_reliable_task WHERE id=3011", String.class));
        assertNull(jdbc.queryForObject("SELECT stage FROM kb_reliable_task WHERE id=3011", String.class));
        assertEquals("RUNNING", jdbc.queryForObject("SELECT status FROM kb_document WHERE id=1005", String.class));
    }
}
