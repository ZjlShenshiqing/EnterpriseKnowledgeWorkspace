package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class EvaluationCandidateMySqlIntegrationTest {
    @Test
    void competingReviewsAndPublicationAreAtomic() throws Exception {
        String url = System.getenv("KNOWLEDGE_TEST_JDBC_URL");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:3306/ekw_codex_[a-z0-9]+(?:\\?.*)?"));
        var ds = new DriverManagerDataSource(url, System.getenv("KNOWLEDGE_TEST_JDBC_USER"), System.getenv("KNOWLEDGE_TEST_JDBC_PASSWORD"));
        var cfg = new MybatisConfiguration(); cfg.setMapUnderscoreToCamelCase(true); cfg.addMapper(EvaluationMapper.class);
        var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(cfg);
        var mapper = new SqlSessionTemplate(factory.getObject()).getMapper(EvaluationMapper.class);
        var json = new ObjectMapper();
        var datasets = new EvaluationService(mapper, mock(RetrievalEvaluation.class), json);
        var service = new EvaluationCandidateService(mapper, datasets, json);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var admin = UserContext.builder().userId(7L).admin(true).build();
        var sample = new RetrievalEvaluation.Sample("q", List.of(new RetrievalEvaluation.Anchor(3L, "x")));
        String id = tx.execute(s -> { try { return service.create(sample, admin); } catch (Exception e) { throw new RuntimeException(e); } });
        long candidate = Long.parseLong(id);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> tx.execute(s -> mapper.reviewCandidate(candidate, "APPROVED", "a", 7L)));
            var b = pool.submit(() -> tx.execute(s -> mapper.reviewCandidate(candidate, "APPROVED", "b", 8L)));
            assertEquals(1, a.get(10, TimeUnit.SECONDS) + b.get(10, TimeUnit.SECONDS));
        } finally { pool.shutdownNow(); }
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(s -> {
            try { service.publish("rollback-" + id, "test", List.of(candidate), admin); }
            catch (Exception e) { throw new RuntimeException(e); }
            throw new IllegalStateException("rollback");
        }));
        var jdbc = new JdbcTemplate(ds);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM kb_eval_dataset WHERE version=?", Integer.class, "rollback-" + id));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM kb_eval_candidate_audit WHERE candidate_id=? AND action='PUBLISH'", Integer.class, candidate));
        String dataset = tx.execute(s -> { try { return service.publish("ok-" + id, "test", List.of(candidate), admin); } catch (Exception e) { throw new RuntimeException(e); } });
        assertNotNull(mapper.findSamples(Long.parseLong(dataset)));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM kb_eval_candidate_audit WHERE candidate_id=? AND action='PUBLISH'", Integer.class, candidate));
    }
}
