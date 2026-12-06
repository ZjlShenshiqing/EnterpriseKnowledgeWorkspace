package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.web.UserContext;
import com.zjl.knowledge.web.UserContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;

class EvaluationControllerTest {
    @AfterEach
    void clearUser() { UserContextHolder.clear(); }

    @Test
    void nonAdministratorCannotReadOrWriteEvaluationData() {
        var mapper = mock(EvaluationMapper.class);
        var controller = new EvaluationController(new EvaluationService(mapper, mock(RetrievalEvaluation.class), new ObjectMapper()));
        UserContextHolder.set(UserContext.builder().userId(1L).build());
        assertThrows(BizException.class, () -> controller.createDataset(new EvaluationController.DatasetRequest("v1", "x", List.of())));
        assertThrows(BizException.class, () -> controller.run(new EvaluationController.RunRequest(1L, 2L, 5)));
        assertThrows(BizException.class, () -> controller.get(1L));
        assertThrows(BizException.class, controller::listDatasets);
        assertThrows(BizException.class, () -> controller.getDataset(1L));
        verifyNoInteractions(mapper);
    }

    @Test
    void administratorRunsSavedDatasetAndPersistsMetrics() throws Exception {
        var mapper = mock(EvaluationMapper.class);
        var engine = mock(RetrievalEvaluation.class);
        var controller = new EvaluationController(new EvaluationService(mapper, engine, new ObjectMapper()));
        var admin = UserContext.builder().userId(1L).admin(true).build();
        UserContextHolder.set(admin);
        when(mapper.findSamples(1L)).thenReturn("[{\"question\":\"q\",\"anchors\":[{\"documentId\":3,\"evidence\":\"x\"}]}]");
        var metrics = new RetrievalEvaluation.Result(1, 1, 0, 0, 1.0, 1.0, 1.0);
        when(engine.evaluate(anyList(), eq(5), eq(2L), eq(admin))).thenReturn(metrics);
        var result = controller.run(new EvaluationController.RunRequest(1L, 2L, 5));
        assertNotNull(result.getData().id());
        assertEquals(metrics, result.getData().metrics());
        verify(mapper).insertRun(anyLong(), eq(1L), eq(2L), eq(5), contains("hitRate"), eq(1L));
    }

    @Test
    void duplicateDatasetVersionIsRejectedAsInvalid() {
        var mapper = mock(EvaluationMapper.class);
        var controller = new EvaluationController(new EvaluationService(mapper, mock(RetrievalEvaluation.class), new ObjectMapper()));
        UserContextHolder.set(UserContext.builder().userId(1L).admin(true).build());
        when(mapper.insertDataset(anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("duplicate"));
        var sample = new RetrievalEvaluation.Sample("q", List.of(new RetrievalEvaluation.Anchor(1L, "x")));
        assertThrows(BizException.class, () -> controller.createDataset(new EvaluationController.DatasetRequest("v1", "name", List.of(sample))));
    }

    @Test
    void readsOldAndNewRunRecords() throws Exception {
        var mapper = mock(EvaluationMapper.class);
        var controller = new EvaluationController(new EvaluationService(mapper, mock(RetrievalEvaluation.class), new ObjectMapper()));
        UserContextHolder.set(UserContext.builder().userId(1L).admin(true).build());
        when(mapper.findRun(1L)).thenReturn("{\"sampleCount\":1,\"eligible\":1,\"unsupported\":0,\"failed\":0,\"hitRate\":1.0,\"recall\":1.0,\"mrr\":1.0}");
        when(mapper.findRun(2L)).thenReturn("{\"sampleCount\":1,\"eligible\":1,\"unsupported\":0,\"failed\":0,\"hitRate\":1.0,\"recall\":1.0,\"mrr\":1.0,\"samples\":[{\"index\":1,\"status\":\"HIT\",\"expectedAnchors\":1,\"matchedAnchors\":1,\"firstHitRank\":1}]}");
        assertEquals(1.0, controller.get(1L).getData().metrics().hitRate());
        assertEquals("HIT", controller.get(2L).getData().metrics().samples().get(0).status());
    }

    @Test
    void listsDatasetsAndPreservesLargeIdsAsStrings() throws Exception {
        var mapper = mock(EvaluationMapper.class);
        var controller = new EvaluationController(new EvaluationService(mapper, mock(RetrievalEvaluation.class), new ObjectMapper()));
        UserContextHolder.set(UserContext.builder().userId(1L).admin(true).build());
        when(mapper.listDatasets(100)).thenReturn(List.of(Map.of("id", 1234567890123456789L, "name", "x")));
        when(mapper.findSamples(2L)).thenReturn("[{\"question\":\"q\",\"anchors\":[{\"documentId\":3,\"evidence\":\"x\"}]}]");
        assertEquals("1234567890123456789", controller.listDatasets().getData().get(0).get("id"));
        assertEquals("q", controller.getDataset(2L).getData().get(0).question());
    }
}
