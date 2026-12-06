package com.zjl.knowledge.agent.evaluation;

import com.zjl.common.response.Result;
import com.zjl.common.response.Results;
import com.zjl.knowledge.web.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 候选集合准备接口。 */
@RestController
@RequestMapping("/api/kb/agent/generation-routes")
@RequiredArgsConstructor
public class CandidateIndexController {
    private final CandidateIndexService service;

    /** 构建一个独立候选集合供只读对比。 */
    @PostMapping("/candidates/build")
    public Result<CandidateIndexService.Result> build(@RequestParam Long knowledgeBaseId) {
        return Results.success(service.build(knowledgeBaseId, UserContextHolder.get()));
    }

    /** 查看本人最近创建的候选版本。 */
    @GetMapping("/candidates")
    public Result<java.util.List<java.util.Map<String, Object>>> list() {
        return Results.success(service.list(UserContextHolder.get()));
    }
}
