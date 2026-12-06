package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.framework.starter.designpattern.staregy.AbstractStrategyChoose;
import com.zjl.knowledge.config.MilvusProperties;
import com.zjl.knowledge.config.RagRetrievalProperties;
import com.zjl.knowledge.embedding.EmbeddingService;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.mapper.KbKnowledgeBaseMapper;
import com.zjl.knowledge.entity.KbKnowledgeBase;
import com.zjl.knowledge.milvus.*;
import com.zjl.knowledge.service.KbMilvusRoutingService;
import com.zjl.knowledge.service.impl.DocumentVisibilityServiceImpl;
import com.zjl.knowledge.service.impl.VectorSyncServiceImpl;
import com.zjl.knowledge.service.rerank.RagRerankService;
import com.zjl.knowledge.service.rerank.RerankRequest;
import com.zjl.knowledge.service.retrieval.ParentContextExpansionService;
import com.zjl.knowledge.service.retrieval.RagRetrievalServiceImpl;
import com.zjl.knowledge.web.UserContext;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.collection.request.DropCollectionReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class ShadowComparisonMilvusIntegrationTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void comparesRealCollectionsUsingAuthoritativeMysqlRows(boolean hybrid) throws Exception {
        String url = System.getenv("KNOWLEDGE_TEST_JDBC_URL");
        String uri = System.getenv("KNOWLEDGE_TEST_MILVUS_URI");
        assumeTrue(uri != null && !uri.isBlank());
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:3306/ekw_codex_[a-z0-9]+(?:\\?.*)?"));
        assertEquals("http://127.0.0.1:19530", uri);
        var ds = new DriverManagerDataSource(url, System.getenv("KNOWLEDGE_TEST_JDBC_USER"), System.getenv("KNOWLEDGE_TEST_JDBC_PASSWORD"));
        var jdbc = new JdbcTemplate(ds);
        var cfg = new MybatisConfiguration(); cfg.setMapUnderscoreToCamelCase(true);
        cfg.addMapper(KbDocumentMapper.class); cfg.addMapper(KbDocumentChunkMapper.class);
        cfg.addMapper(KbDocumentPermissionMapper.class); cfg.addMapper(EvaluationMapper.class); cfg.addMapper(CandidateGenerationMapper.class);
        var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(cfg);
        var sql = new SqlSessionTemplate(factory.getObject());
        long docId = IdWorker.getId(), first = IdWorker.getId(), second = IdWorker.getId(), kbId = IdWorker.getId();
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String active = "ekw_test_active_" + suffix, candidate = "ekw_test_candidate_" + suffix;
        var client = new MilvusClientV2(ConnectConfig.builder().uri(uri).build());
        boolean activeOwned = false, candidateOwned = false, documentOwned = false;
        String builtCandidate = null;
        long builtGeneration = 0;
        try {
            assertFalse(client.hasCollection(HasCollectionReq.builder().collectionName(active).build()));
            assertFalse(client.hasCollection(HasCollectionReq.builder().collectionName(candidate).build()));
            var properties = new MilvusProperties(); properties.setCollection(active); properties.setVectorDimension(4); properties.setRpcDeadlineMs(60000);
            properties.setHybridCollection(active);
            var helper = new MilvusCollectionHelper(client, properties);
            activeOwned = true;
            if (hybrid) helper.ensureHybridCollectionLoaded(active); else helper.ensureCollectionLoaded(active);
            candidateOwned = true;
            if (hybrid) helper.ensureHybridCollectionLoaded(candidate); else helper.ensureCollectionLoaded(candidate);
            var writer = new MilvusVectorWriter(client, properties);
            if (hybrid) {
                writer.indexHybridChunks(active, String.valueOf(docId), List.of(vector(first, kbId, "production")));
                writer.indexHybridChunks(candidate, String.valueOf(docId), List.of(vector(second, kbId, "candidate")));
            } else {
                writer.indexDocumentChunks(active, String.valueOf(docId), List.of(vector(first, kbId, "production")));
                writer.indexDocumentChunks(candidate, String.valueOf(docId), List.of(vector(second, kbId, "candidate")));
            }
            jdbc.update("INSERT INTO kb_document(id,kb_id,title,owner_id,permission_type,status,enabled,deleted) VALUES (?,?,?,7,'PROJECT','SUCCESS',1,0)", docId, kbId, "test");
            documentOwned = true;
            jdbc.update("INSERT INTO kb_document_chunk(id,document_id,chunk_index,chunk_text,enabled) VALUES (?,?,0,'production',1),(?,?,1,'candidate',1)", first, docId, second, docId);
            var embedding = mock(EmbeddingService.class); when(embedding.embed("question")).thenReturn(List.of(1f, 0f, 0f, 0f));
            when(embedding.embedBatch(anyList())).thenAnswer(i -> i.<List<String>>getArgument(0).stream()
                    .map(ignored -> List.of(1f, 0f, 0f, 0f)).toList());
            var routing = mock(KbMilvusRoutingService.class);
            when(routing.embeddingModelOrDefault(any())).thenReturn("");
            when(routing.collectionForVectorWriteOrDefault(any())).thenReturn(active);
            when(routing.shouldEmbed(any())).thenReturn(true);
            var props = new RagRetrievalProperties(); props.setMode(hybrid ? RagRetrievalProperties.RetrievalMode.HYBRID_MILVUS : RagRetrievalProperties.RetrievalMode.VECTOR_ONLY);
            var sparse = mock(SparseVectorGenerator.class); when(sparse.generateQuery("question")).thenReturn(Map.of(1L, 1f));
            when(sparse.generateDocument(anyString())).thenReturn(Map.of(1L, 1f));
            var vectors = new VectorSyncServiceImpl(embedding, new MilvusChunkVectorStore(writer), routing,
                    sparse, writer, props, properties);
            var rerank = mock(RagRerankService.class);
            when(rerank.rerank(any())).thenAnswer(i -> i.<RerankRequest>getArgument(0).candidates());
            var chooser = mock(AbstractStrategyChoose.class);
            when(chooser.chooseAndExecuteResp(anyString(), any())).thenReturn(false);
            var visibility = new DocumentVisibilityServiceImpl(chooser);
            var rag = new RagRetrievalServiceImpl(vectors, sql.getMapper(KbDocumentMapper.class), sql.getMapper(KbDocumentChunkMapper.class),
                    sql.getMapper(KbDocumentPermissionMapper.class), visibility, props, rerank, mock(ParentContextExpansionService.class));
            var service = new ShadowComparisonService(rag, sql.getMapper(EvaluationMapper.class), new ObjectMapper());
            var admin = UserContext.builder().userId(7L).admin(true).build();
            ShadowComparisonService.Comparison result = null;
            for (int i = 0; i < 20; i++) {
                result = service.compare(kbId, "question", 5, candidate, admin);
                if (result.productionCount() == 1 && result.candidateCount() == 1) break;
                Thread.sleep(250);
            }
            assertNotNull(result);
            var raw = hybrid ? writer.hybridSearch(active, new float[]{1, 0, 0, 0}, Map.of(1L, 1f), 5, null, 60, 1)
                    : writer.search(active, new float[]{1, 0, 0, 0}, 5, null);
            var filtered = hybrid ? writer.hybridSearch(active, new float[]{1, 0, 0, 0}, Map.of(1L, 1f), 5, "metadata[\"kb_id\"] == " + kbId, 60, 1)
                    : writer.search(active, new float[]{1, 0, 0, 0}, 5, "metadata[\"kb_id\"] == " + kbId);
            assertEquals(1, raw.size(), "active raw search should find inserted vector");
            assertEquals(1, filtered.size(), "active kb filter should find inserted vector");
            assertNotNull(filtered.get(0).metadata());
            assertEquals(String.valueOf(docId), filtered.get(0).docId(), "Milvus search must return document id");
            assertEquals(String.valueOf(first), filtered.get(0).chunkId(), "Milvus search must return chunk id");
            assertNotNull(sql.getMapper(KbDocumentMapper.class).selectById(docId));
            assertEquals(1, result.productionCount()); assertEquals(1, result.candidateCount()); assertEquals(1, result.overlapCount());
            assertEquals(result, service.get(Long.valueOf(result.id()), admin));
            assertTrue(rag.retrieveShadow("question", 5, UserContext.builder().userId(8L).projectId(999L).build(), kbId, candidate).documents().isEmpty());
            var bases = mock(KbKnowledgeBaseMapper.class); when(bases.selectById(kbId)).thenReturn(new KbKnowledgeBase());
            var registry = new CandidateGenerationRegistry(sql.getMapper(CandidateGenerationMapper.class), new ObjectMapper());
            var build = new CandidateIndexService(bases, sql.getMapper(KbDocumentMapper.class), sql.getMapper(KbDocumentChunkMapper.class),
                    helper, vectors, props, registry).build(kbId, admin);
            builtCandidate = build.collection();
            builtGeneration = Long.parseLong(build.generationId());
            assertTrue(build.complete()); assertEquals(1, build.indexed());
            assertEquals("SHADOW_READY", jdbc.queryForObject("SELECT status FROM kb_candidate_generation WHERE id=?", String.class, builtGeneration));
            var candidateShadow = new CandidateShadowService(registry, service, props);
            ShadowComparisonService.Comparison generatedComparison = null;
            for (int i = 0; i < 20; i++) {
                generatedComparison = candidateShadow.compare(builtGeneration, "question", 5, admin);
                if (generatedComparison.candidateCount() == 1) break;
                Thread.sleep(250);
            }
            assertNotNull(generatedComparison);
            assertEquals(1, generatedComparison.candidateCount());
        } finally {
            if (activeOwned && client.hasCollection(HasCollectionReq.builder().collectionName(active).build()))
                client.dropCollection(DropCollectionReq.builder().collectionName(active).build());
            if (candidateOwned && client.hasCollection(HasCollectionReq.builder().collectionName(candidate).build()))
                client.dropCollection(DropCollectionReq.builder().collectionName(candidate).build());
            if (builtCandidate != null && builtCandidate.matches("kb_candidate_[a-f0-9]{32}")
                    && client.hasCollection(HasCollectionReq.builder().collectionName(builtCandidate).build()))
                client.dropCollection(DropCollectionReq.builder().collectionName(builtCandidate).build());
            client.close();
            if (documentOwned) {
                jdbc.update("DELETE FROM kb_shadow_comparison WHERE kb_id=?", kbId);
                jdbc.update("DELETE FROM kb_document_chunk WHERE document_id=?", docId);
                jdbc.update("DELETE FROM kb_document WHERE id=?", docId);
            }
            if (builtGeneration != 0) jdbc.update("DELETE FROM kb_candidate_generation WHERE id=?", builtGeneration);
        }
    }

    private static VectorDocChunk vector(long id, long kbId, String text) {
        return VectorDocChunk.builder().chunkId(String.valueOf(id)).index(0).content(text)
                .metadata(Map.of("kb_id", kbId, "document_status", "SUCCESS", "document_enabled", true, "chunk_enabled", true))
                .embedding(new float[]{1, 0, 0, 0}).sparseVector(Map.of(1L, 1f)).build();
    }
}
