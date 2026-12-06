package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 在独立事务中登记和更新候选构建状态。 */
@Service
@RequiredArgsConstructor
public class CandidateGenerationRegistry {
    private final CandidateGenerationMapper mapper;
    private final ObjectMapper json;

    /** 创建可追踪的构建记录。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public long start(long kbId, String collection, String mode, long userId, int count) {
        long id = IdWorker.getId();
        if (mapper.insert(id, kbId, collection, mode, userId, count) != 1) throw new IllegalStateException("候选记录创建失败");
        return id;
    }

    /** 保存结果；SHADOW_READY 仅表示可供影子检索。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void finish(long id, int indexed, int skipped, List<String> failed) {
        try {
            if (mapper.finish(id, failed.isEmpty() ? "SHADOW_READY" : "FAILED", indexed, skipped,
                    json.writeValueAsString(failed)) != 1) throw new IllegalStateException("候选状态已变更");
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("候选结果序列化失败", ex);
        }
    }

    /** 异常退出时标记失败；进程中断则保留 BUILDING 供排查。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void fail(long id) { mapper.fail(id); }

    /** 返回本人可追踪的候选记录。 */
    public List<Map<String, Object>> list(long userId) {
        return mapper.list(userId).stream().map(row -> {
            Map<String, Object> value = new LinkedHashMap<>(row);
            for (String key : List.of("id", "kb_id")) {
                if (value.get(key) != null) value.put(key, value.get(key).toString());
            }
            return value;
        }).toList();
    }

    /** 供影子对比使用的候选索引信息。 */
    public record Candidate(long knowledgeBaseId, String collection, String mode) {}

    /** 只读取本人且构建成功的候选版本。 */
    public Candidate findShadowReady(long id, long userId) {
        Map<String, Object> row = mapper.findShadowReady(id, userId);
        if (row == null || !(row.get("kb_id") instanceof Number kbId)
                || !(row.get("collection_name") instanceof String collection)
                || !(row.get("retrieval_mode") instanceof String mode)) throw new BizException(ErrorCode.NOT_FOUND);
        return new Candidate(kbId.longValue(), collection, mode);
    }
}
