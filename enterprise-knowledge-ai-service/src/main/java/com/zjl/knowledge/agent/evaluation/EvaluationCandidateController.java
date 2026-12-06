package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.zjl.common.response.Result;
import com.zjl.common.response.Results;
import com.zjl.knowledge.web.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

/** 评估候选审核接口。 */
@RestController
@RequestMapping("/api/kb/agent/evaluations")
@RequiredArgsConstructor
public class EvaluationCandidateController {
    private final EvaluationCandidateService service;
    private final EvaluationFromMessageService fromMessage;

    /** 候选审核请求。 */
    public record Review(String decision, String reason) {}
    /** 从已批准候选发布数据集。 */
    public record Publish(String version, String name, List<Long> candidateIds) {}
    /** 从本人回答创建候选，问题由审核人员确认。 */
    public record FromMessage(Long messageId, String question) {}

    /** 创建人工候选。 */
    @PostMapping("/candidates")
    public Result<String> create(@RequestBody RetrievalEvaluation.Sample sample) throws JsonProcessingException {
        return Results.success(service.create(sample, UserContextHolder.get()));
    }

    /** 从回答中已引用且仍可访问的来源创建候选。 */
    @PostMapping("/candidates/from-message")
    public Result<String> fromMessage(@RequestBody FromMessage request) throws JsonProcessingException {
        if (request == null) throw new com.zjl.common.exception.BizException(com.zjl.common.enums.ErrorCode.PARAM_INVALID);
        return Results.success(fromMessage.create(request.messageId(), request.question(), UserContextHolder.get()));
    }

    /** 列出近期候选摘要。 */
    @GetMapping("/candidates")
    public Result<List<Map<String, Object>>> list() {
        return Results.success(service.list(UserContextHolder.get()));
    }

    /** 读取待审核候选详情。 */
    @GetMapping("/candidates/{id}")
    public Result<Map<String, Object>> get(@PathVariable Long id) throws JsonProcessingException {
        return Results.success(service.get(id, UserContextHolder.get()));
    }

    /** 审核待审核候选。 */
    @PostMapping("/candidates/{id}/review")
    public Result<Void> review(@PathVariable Long id, @RequestBody Review request) {
        service.review(id, request == null ? null : request.decision(), request == null ? null : request.reason(), UserContextHolder.get());
        return Results.success();
    }

    /** 发布已批准候选。 */
    @PostMapping("/datasets/publish")
    public Result<String> publish(@RequestBody Publish request) throws JsonProcessingException {
        if (request == null) throw new com.zjl.common.exception.BizException(com.zjl.common.enums.ErrorCode.PARAM_INVALID);
        return Results.success(service.publish(request.version(), request.name(), request.candidateIds(), UserContextHolder.get()));
    }
}
