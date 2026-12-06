package com.zjl.knowledge.scheduler;

import com.zjl.knowledge.service.KbChunkTaskService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class LegacyChunkTaskSchedulerTest {
    @Test
    void enablingSchedulingDoesNotStartUnfencedLegacyRecovery() {
        new ApplicationContextRunner()
                .withBean(KbChunkTaskService.class, () -> mock(KbChunkTaskService.class))
                .withUserConfiguration(ChunkTaskScheduler.class)
                .run(context -> assertThat(context).doesNotHaveBean(ChunkTaskScheduler.class));
    }
}
