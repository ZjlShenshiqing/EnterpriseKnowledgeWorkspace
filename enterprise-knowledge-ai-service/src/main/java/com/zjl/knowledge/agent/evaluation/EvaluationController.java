package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.zjl.common.response.Result;
import com.zjl.common.response.Results;
import com.zjl.knowledge.web.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

/** 管理员维护评估快照及执行只读检索评估。 */
@RestController
@RequestMapping("/api/kb/agent/evaluations")
@RequiredArgsConstructor
public class EvaluationController {
    private final EvaluationService service;

    /** 创建不可变数据集。 */
    public record DatasetRequest(String version, String name, List<RetrievalEvaluation.Sample> samples) {}
    /** 运行请求。 */
    public record RunRequest(Long datasetId, Long kbId, Integer topK) {}
    /** 已持久化的评估指标。 */
    public record RunResponse(String id, RetrievalEvaluation.Result metrics) {}

    /** 保存数据集版本及其样本。 */
    @PostMapping("/datasets")
    public Result<String> createDataset(@RequestBody DatasetRequest request) throws JsonProcessingException {
        return Results.success(service.createDataset(request, UserContextHolder.get()));
    }

    /** 列出近期数据集。 */
    @GetMapping("/datasets")
    public Result<List<Map<String, Object>>> listDatasets() {
        return Results.success(service.listDatasets(UserContextHolder.get()));
    }

    /** 查询指定版本中的样本。 */
    @GetMapping("/datasets/{id}")
    public Result<List<RetrievalEvaluation.Sample>> getDataset(@PathVariable Long id) throws JsonProcessingException {
        return Results.success(service.getSamples(id, UserContextHolder.get()));
    }

    /** 对指定知识库执行一次观察性评估。 */
    @PostMapping("/runs")
    public Result<RunResponse> run(@RequestBody RunRequest request) throws JsonProcessingException {
        return Results.success(service.run(request, UserContextHolder.get()));
    }

    /** 查询评估指标。 */
    @GetMapping("/runs/{id}")
    public Result<RunResponse> get(@PathVariable Long id) throws JsonProcessingException {
        return Results.success(service.get(id, UserContextHolder.get()));
    }
}
