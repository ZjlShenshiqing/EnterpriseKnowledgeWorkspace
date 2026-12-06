package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 评估候选的人工审核与数据集发布。 */
@Service
@RequiredArgsConstructor
public class EvaluationCandidateService {
    private final EvaluationMapper mapper;
    private final EvaluationService datasets;
    private final ObjectMapper json;

    /** 创建待审核候选。 */
    @Transactional(rollbackFor = Exception.class)
    public String create(RetrievalEvaluation.Sample sample, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        if (sample == null || !EvaluationService.validSamples(List.of(sample))) throw new BizException(ErrorCode.PARAM_INVALID);
        long id = IdWorker.getId();
        mapper.insertCandidate(id, json.writeValueAsString(sample), user.getUserId());
        mapper.insertCandidateAudit(IdWorker.getId(), id, "CREATE", null, user.getUserId());
        return String.valueOf(id);
    }

    /** 条件审核并保存审计。 */
    @Transactional(rollbackFor = Exception.class)
    public void review(Long id, String decision, String reason, UserContext user) {
        requireAdmin(user);
        if (id == null || decision == null || !Set.of("APPROVED", "REJECTED").contains(decision)
                || reason == null || reason.isBlank() || reason.length() > 1000) throw new BizException(ErrorCode.PARAM_INVALID);
        if (mapper.reviewCandidate(id, decision, reason.trim(), user.getUserId()) != 1) {
            throw new BizException(ErrorCode.PARAM_INVALID, "候选不存在或已审核");
        }
        mapper.insertCandidateAudit(IdWorker.getId(), id, decision, reason.trim(), user.getUserId());
    }

    /** 锁定已审核候选并发布不可变数据集。 */
    @Transactional(rollbackFor = Exception.class)
    public String publish(String version, String name, List<Long> ids, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(java.util.Objects::isNull)
                || ids.stream().distinct().count() != ids.size()) throw new BizException(ErrorCode.PARAM_INVALID);
        List<RetrievalEvaluation.Sample> samples = new ArrayList<>();
        for (Long id : ids.stream().sorted().toList()) {
            Map<String, Object> row = mapper.lockCandidate(id);
            if (row == null || !"APPROVED".equals(row.get("status")) || !(row.get("sample_json") instanceof String sample)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "候选不存在或尚未批准");
            }
            samples.add(json.readValue(sample, RetrievalEvaluation.Sample.class));
        }
        String datasetId = datasets.createDataset(new EvaluationController.DatasetRequest(version, name, samples), user);
        for (Long id : ids) mapper.insertCandidateAudit(IdWorker.getId(), id, "PUBLISH", datasetId, user.getUserId());
        return datasetId;
    }

    /** 查看候选摘要。 */
    public List<Map<String, Object>> list(UserContext user) {
        requireAdmin(user);
        return mapper.listCandidates().stream().map(EvaluationCandidateService::stringifyIds).toList();
    }

    /** 查看候选内容后再决定审核。 */
    public Map<String, Object> get(Long id, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        Map<String, Object> row = id == null ? null : mapper.findCandidate(id);
        if (row == null || !(row.get("sample_json") instanceof String sample)) throw new BizException(ErrorCode.NOT_FOUND);
        Map<String, Object> result = stringifyIds(row);
        result.remove("sample_json");
        result.put("sample", json.readValue(sample, RetrievalEvaluation.Sample.class));
        return result;
    }

    private static Map<String, Object> stringifyIds(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>(row);
        for (String key : List.of("id", "created_by", "reviewed_by")) {
            if (result.get(key) != null) result.put(key, result.get(key).toString());
        }
        return result;
    }

    private static void requireAdmin(UserContext user) {
        if (user == null || !user.isAdmin() || user.getUserId() == null) throw new BizException(ErrorCode.FORBIDDEN);
    }
}
