package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.zjl.common.response.Result;
import com.zjl.common.response.Results;
import com.zjl.knowledge.web.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 管理员只读影子对比接口。 */
@RestController
@RequestMapping("/api/kb/agent/generation-routes/shadow-comparisons")
@RequiredArgsConstructor
public class ShadowComparisonController {
    private final ShadowComparisonService service;
    /** 比较当前生产检索与候选集合。 */
    public record Request(Long knowledgeBaseId, String query, Integer topK, String candidateCollection) {}

    /** 发起一次只读检索对比。 */
    @PostMapping
    public Result<ShadowComparisonService.Comparison> compare(@RequestBody Request request) throws JsonProcessingException {
        if (request == null || request.topK() == null) throw new com.zjl.common.exception.BizException(com.zjl.common.enums.ErrorCode.PARAM_INVALID);
        return Results.success(service.compare(request.knowledgeBaseId(), request.query(), request.topK(), request.candidateCollection(), UserContextHolder.get()));
    }

    /** 查看已保存的比较记录。 */
    @GetMapping("/{id}")
    public Result<ShadowComparisonService.Comparison> get(@PathVariable Long id) throws JsonProcessingException {
        return Results.success(service.get(id, UserContextHolder.get()));
    }
}
