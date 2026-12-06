package com.zjl.collaboration.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.zjl.collaboration.mapper.MeetingNotificationMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class MeetingNotificationMySqlIntegrationTest {
    @Test
    void notificationsAreTransactionalAndIsolatedByUser() throws Exception {
        String url = System.getenv("KNOWLEDGE_TEST_JDBC_URL");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:3306/ekw_codex_[a-z0-9]+(?:\\?.*)?"));
        var ds = new DriverManagerDataSource(url, System.getenv("KNOWLEDGE_TEST_JDBC_USER"),
                System.getenv("KNOWLEDGE_TEST_JDBC_PASSWORD"));
        var jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_meeting_notification (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "user_id BIGINT NOT NULL, meeting_id BIGINT NOT NULL, title VARCHAR(255) NOT NULL, content TEXT NOT NULL, "
                + "is_read TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, "
                + "INDEX idx_meeting_notification_user_read (user_id, is_read, id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        var config = new MybatisConfiguration(); config.addMapper(MeetingNotificationMapper.class);
        var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(config);
        var mapper = new SqlSessionTemplate(factory.getObject()).getMapper(MeetingNotificationMapper.class);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        long userId = 870000000000000000L + System.currentTimeMillis();
        tx.executeWithoutResult(status -> {
            assertEquals(1, mapper.insert(userId, 42L, "会议通知", "测试会议"));
            assertEquals(1, mapper.unread(userId));
            var item = mapper.list(userId).get(0);
            assertEquals("测试会议", item.get("content"));
            assertEquals(42L, ((Number) item.get("meetingId")).longValue());
            assertEquals(0, ((Number) item.get("isRead")).intValue());
            assertNotNull(item.get("createdAt"));
            long id = ((Number) item.get("id")).longValue();
            assertEquals(0, mapper.markRead(id, userId + 1));
            assertEquals(1, mapper.unread(userId));
            assertEquals(1, mapper.markRead(id, userId));
            assertEquals(0, mapper.unread(userId));
            status.setRollbackOnly();
        });
        assertTrue(mapper.list(userId).isEmpty());
    }
}
