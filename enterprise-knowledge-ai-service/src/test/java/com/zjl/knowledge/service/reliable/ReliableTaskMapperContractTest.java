package com.zjl.knowledge.service.reliable;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.zjl.knowledge.mapper.ReliableTaskMapper;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class ReliableTaskMapperContractTest {
    @Test
    void taskCompletionAndRecoveryAreFencedByStatusAndLease() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.addMapper(ReliableTaskMapper.class);
        String prefix = ReliableTaskMapper.class.getName() + ".";
        String complete = configuration.getMappedStatement(prefix + "complete")
                .getBoundSql(Map.of("id", 1L, "token", "old")).getSql();
        String recover = configuration.getMappedStatement(prefix + "recoverTimedOut")
                .getBoundSql(Map.of("id", 1L, "token", "old", "timeout", 60, "retryDelay", 3)).getSql();
        String expired = configuration.getMappedStatement(prefix + "findExpired")
                .getBoundSql(Map.of("timeout", 60, "limit", 10)).getSql();
        assertThat(complete).contains("status='RUNNING'", "lock_token=?");
        assertThat(recover).contains("status='RUNNING'", "lock_token=?", "COALESCE(heartbeat_at, locked_at)");
        assertThat(expired).contains("FOR UPDATE SKIP LOCKED");
    }
}
