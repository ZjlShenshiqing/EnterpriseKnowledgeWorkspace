package com.zjl.knowledge.service.reliable;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.config.MilvusProperties;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.embedding.EmbeddingService;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.mapper.*;
import com.zjl.knowledge.milvus.*;
import com.zjl.knowledge.service.DocumentChunkingService;
import com.zjl.knowledge.service.KbMilvusRoutingService;
import com.zjl.knowledge.service.impl.VectorSyncServiceImpl;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.ConsistencyLevel;
import io.milvus.v2.service.collection.request.DropCollectionReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.vector.request.QueryReq;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class ReliableChunkMilvusIntegrationTest {
    @Test
    void retriesCommittedStagingAfterMilvusWriteAndMysqlRollback() throws Exception {
        String uri = System.getenv("KNOWLEDGE_TEST_MILVUS_URI");
        assumeTrue(uri != null && !uri.isBlank());
        assertTrue(System.getenv("KNOWLEDGE_TEST_JDBC_URL").matches(
                "jdbc:mysql://127\\.0\\.0\\.1:3306/ekw_codex_[a-z0-9]+(?:\\?.*)?"),
                "仅允许连接本地隔离测试库");
        assertEquals("http://127.0.0.1:19530", uri, "仅允许连接本地 Milvus");
        DriverManagerDataSource ds = new DriverManagerDataSource(System.getenv("KNOWLEDGE_TEST_JDBC_URL"),
                System.getenv("KNOWLEDGE_TEST_JDBC_USER"), System.getenv("KNOWLEDGE_TEST_JDBC_PASSWORD"));
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        MybatisConfiguration config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(ReliableTaskMapper.class);
        config.addMapper(KbChunkStagingMapper.class);
        config.addMapper(KbDocumentMapper.class);
        config.addMapper(KbDocumentChunkMapper.class);
        config.addMapper(KbDocumentChunkLogMapper.class);
        MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(config);
        SqlSessionTemplate session = new SqlSessionTemplate(factory.getObject());
        ReliableTaskMapper tasks = session.getMapper(ReliableTaskMapper.class);
        KbChunkStagingMapper actualStaging = session.getMapper(KbChunkStagingMapper.class);
        KbChunkStagingMapper staging = mock(KbChunkStagingMapper.class, withSettings().defaultAnswer(
                org.mockito.AdditionalAnswers.delegatesTo(actualStaging)));
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        String collection = "ekw_test_" + UUID.randomUUID().toString().replace("-", "");
        MilvusClientV2 milvus = new MilvusClientV2(ConnectConfig.builder().uri(uri).build());
        boolean owned = false;
        try {
            assertFalse(milvus.hasCollection(HasCollectionReq.builder().collectionName(collection).build()));
            owned = true;
            MilvusProperties properties = new MilvusProperties();
            properties.setCollection(collection);
            properties.setVectorDimension(4);
            properties.setRpcDeadlineMs(60000);
            new MilvusCollectionHelper(milvus, properties).ensureCollectionLoaded(collection);
            MilvusVectorWriter writer = new MilvusVectorWriter(milvus, properties);
            writer.indexDocumentChunks(collection, "1003", List.of(VectorDocChunk.builder().chunkId("2020")
                    .index(0).content("old").embedding(new float[]{1, 0, 0, 0}).build()));
            EmbeddingService embedding = mock(EmbeddingService.class);
            when(embedding.embedBatch(anyList())).thenReturn(List.of(List.of(1f, 0f, 0f, 0f)));
            KbMilvusRoutingService routing = mock(KbMilvusRoutingService.class);
            when(routing.embeddingModelOrDefault(any())).thenReturn("");
            when(routing.collectionForVectorWrite(any())).thenReturn(collection);
            when(routing.collectionForVectorWriteOrDefault(any())).thenReturn(collection);
            RagRetrievalProperties rag = new RagRetrievalProperties();
            rag.setMode(RagRetrievalProperties.RetrievalMode.VECTOR_ONLY);
            var vectors = new VectorSyncServiceImpl(embedding, new MilvusChunkVectorStore(writer), routing,
                    mock(SparseVectorGenerator.class), writer, rag, properties);
            jdbc.update("INSERT INTO kb_document(id,title,owner_id,permission_type,status,deleted) VALUES (1003,'milvus',7,'ALL','RUNNING',0)");
            jdbc.update("INSERT INTO kb_document_chunk(id,document_id,chunk_index,chunk_text) VALUES (2020,1003,0,'old')");
            tasks.enqueue(3003L, "CHUNK_TASK", 1003L, "integration-1003",
                    "{\"documentId\":1003,\"operatorUserId\":7}", 3);
            DocumentChunkingService chunking = mock(DocumentChunkingService.class);
            when(chunking.prepareChunk(1003L, 7L, 3003L)).thenAnswer(invocation -> {
                KbDocumentChunk row = new KbDocumentChunk();
                row.setId(2021L);
                row.setDocumentId(1003L);
                row.setChunkIndex(0);
                row.setChunkText("new");
                row.setEnabled(1);
                row.setCreatedAt(LocalDateTime.now());
                row.setUpdatedAt(LocalDateTime.now());
                actualStaging.insertHeader(3003L, 1003L, "new", "summary", 1);
                actualStaging.insertItem(3003L, row);
                return true;
            });
            when(staging.publishDocument(3003L, 1003L)).thenReturn(0)
                    .thenAnswer(invocation -> actualStaging.publishDocument(3003L, 1003L));
            var worker = new ReliableChunkWorker(new ReliableTaskService(tasks), tasks,
                    session.getMapper(KbDocumentMapper.class), chunking, tx, new ObjectMapper(),
                    session.getMapper(KbDocumentChunkMapper.class), session.getMapper(KbDocumentChunkLogMapper.class),
                    vectors, staging);
            worker.process(3003L);
            assertEquals("RUNNING", jdbc.queryForObject("SELECT status FROM kb_document WHERE id=1003", String.class));
            assertEquals(List.of("old"), jdbc.queryForList("SELECT chunk_text FROM kb_document_chunk WHERE document_id=1003", String.class));
            assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM kb_reliable_task WHERE id=3003", String.class));
            jdbc.update("UPDATE kb_reliable_task SET next_retry_at=NULL WHERE id=3003");
            worker.process(3003L);
            assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM kb_document WHERE id=1003", String.class));
            assertEquals(List.of("new"), jdbc.queryForList("SELECT chunk_text FROM kb_document_chunk WHERE document_id=1003", String.class));
            var result = milvus.query(QueryReq.builder().collectionName(collection).filter("id in [\"2020\",\"2021\"]")
                    .outputFields(List.of("id")).consistencyLevel(ConsistencyLevel.STRONG).build());
            assertEquals(1, result.getQueryResults().size());
            assertEquals("2021", result.getQueryResults().get(0).getEntity().get("id"));
            verify(chunking, times(1)).prepareChunk(1003L, 7L, 3003L);
        } finally {
            if (owned && milvus.hasCollection(HasCollectionReq.builder().collectionName(collection).build())) {
                milvus.dropCollection(DropCollectionReq.builder().collectionName(collection).build());
            }
            milvus.close();
        }
    }
}
