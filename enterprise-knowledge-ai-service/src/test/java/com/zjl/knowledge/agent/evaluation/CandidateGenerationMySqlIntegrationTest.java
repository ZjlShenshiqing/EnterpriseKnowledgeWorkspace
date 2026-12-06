package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class CandidateGenerationMySqlIntegrationTest {
    @Test
    void registrationSurvivesCallerRollbackAndRemainsOwned() {
        assertTrue(System.getenv("KNOWLEDGE_TEST_JDBC_URL").matches("jdbc:mysql://127\\.0\\.0\\.1:3306/ekw_codex_[a-z0-9]+(?:\\?.*)?"));
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var registry = context.getBean(CandidateGenerationRegistry.class);
            var jdbc = context.getBean(JdbcTemplate.class);
            var tx = new TransactionTemplate(context.getBean(DataSourceTransactionManager.class));
            long[] id = new long[1];
            String collection = "kb_candidate_" + UUID.randomUUID().toString().replace("-", "");
            try {
                assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> {
                    id[0] = registry.start(77, collection, "VECTOR_ONLY", 7, 1);
                    throw new IllegalStateException("outer rollback");
                }));
                assertEquals("BUILDING", jdbc.queryForObject("SELECT status FROM kb_candidate_generation WHERE id=?", String.class, id[0]));
                assertThrows(com.zjl.common.exception.BizException.class, () -> registry.findShadowReady(id[0], 7));
                assertEquals(1, registry.list(7).stream().filter(row -> collection.equals(row.get("collection_name"))).count());
                assertTrue(registry.list(8).stream().noneMatch(row -> collection.equals(row.get("collection_name"))));
                registry.finish(id[0], 1, 0, List.of());
                assertEquals("SHADOW_READY", jdbc.queryForObject("SELECT status FROM kb_candidate_generation WHERE id=?", String.class, id[0]));
                assertEquals(collection, registry.findShadowReady(id[0], 7).collection());
                assertThrows(com.zjl.common.exception.BizException.class, () -> registry.findShadowReady(id[0], 8));
                assertThrows(IllegalStateException.class, () -> registry.finish(id[0], 1, 0, List.of()));
            } finally {
                if (id[0] != 0) jdbc.update("DELETE FROM kb_candidate_generation WHERE id=?", id[0]);
            }
        }
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource(System.getenv("KNOWLEDGE_TEST_JDBC_URL"),
                    System.getenv("KNOWLEDGE_TEST_JDBC_USER"), System.getenv("KNOWLEDGE_TEST_JDBC_PASSWORD"));
        }
        @Bean DataSourceTransactionManager transactionManager(DataSource ds) { return new DataSourceTransactionManager(ds); }
        @Bean JdbcTemplate jdbcTemplate(DataSource ds) { return new JdbcTemplate(ds); }
        @Bean CandidateGenerationMapper candidateMapper(DataSource ds) throws Exception {
            var config = new MybatisConfiguration(); config.addMapper(CandidateGenerationMapper.class);
            var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(config);
            return new SqlSessionTemplate(factory.getObject()).getMapper(CandidateGenerationMapper.class);
        }
        @Bean CandidateGenerationRegistry registry(CandidateGenerationMapper mapper) {
            return new CandidateGenerationRegistry(mapper, new ObjectMapper());
        }
    }
}
