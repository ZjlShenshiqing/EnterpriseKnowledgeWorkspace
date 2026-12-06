package com.zjl.knowledge.config;

import com.zjl.knowledge.KnowledgeAiApplication;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import java.util.Arrays;
import com.zjl.knowledge.agent.AgentController;
import org.springframework.beans.factory.annotation.Qualifier;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvaluationMapperScanTest {
    @Test
    void evaluationMapperPackageIsIncludedInApplicationScan() {
        var scan = KnowledgeAiApplication.class.getAnnotation(MapperScan.class);
        assertTrue(Arrays.asList(scan.value()).contains("com.zjl.knowledge.agent.evaluation"));
    }

    @Test
    void agentControllerSelectsItsOwnExecutor() {
        var constructors = AgentController.class.getConstructors();
        assertTrue(Arrays.stream(constructors[0].getParameters()).anyMatch(p ->
                p.isAnnotationPresent(Qualifier.class) && "agentExecutor".equals(p.getAnnotation(Qualifier.class).value())));
    }
}
