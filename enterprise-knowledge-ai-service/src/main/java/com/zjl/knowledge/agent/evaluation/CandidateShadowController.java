package com.zjl.knowledge.agent.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.common.response.Result;
import com.zjl.common.response.Results;
import com.zjl.knowledge.web.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 对已登记的候选版本发起只读影子比较。 */
@RestController
@RequestMapping("/api/kb/agent/generation-routes/candidates")
@RequiredArgsConstructor
public class CandidateShadowController {
    private final CandidateShadowService service;
    /** 只读查询参数。 */
    public record Request(String query, Integer topK) {}

    /** 使用服务端登记的候选集合和知识库。 */
    @PostMapping("/{id}/shadow-comparisons")
    public Result<ShadowComparisonService.Comparison> compare(@PathVariable Long id, @RequestBody Request request)
            throws JsonProcessingException {
        if (request == null || request.topK() == null) throw new BizException(ErrorCode.PARAM_INVALID);
        return Results.success(service.compare(id, request.query(), request.topK(), UserContextHolder.get()));
    }
}
