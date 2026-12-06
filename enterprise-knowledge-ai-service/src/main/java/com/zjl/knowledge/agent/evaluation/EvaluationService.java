package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.dao.DuplicateKeyException;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/** 评估数据集及运行记录的应用服务。 */
@Service
@RequiredArgsConstructor
public class EvaluationService {
    private final EvaluationMapper mapper;
    private final RetrievalEvaluation evaluation;
    private final ObjectMapper json;

    /** 新建不可变的评估数据集。 */
    public String createDataset(EvaluationController.DatasetRequest request, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        if (request == null || request.version() == null || request.version().isBlank() || request.version().length() > 64
                || request.name() == null || request.name().isBlank() || request.name().length() > 128
                || !validSamples(request.samples())) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        long id = IdWorker.getId();
        try {
            mapper.insertDataset(id, request.version().trim(), request.name().trim(), json.writeValueAsString(request.samples()), user.getUserId());
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, "评估数据集版本已存在");
        }
        return String.valueOf(id);
    }

    static boolean validSamples(List<RetrievalEvaluation.Sample> samples) {
        return samples != null && !samples.isEmpty() && samples.size() <= 100
                && samples.stream().noneMatch(s -> s == null || s.question() == null || s.question().isBlank()
                    || s.question().length() > 2000 || s.anchors() == null || s.anchors().isEmpty()
                    || s.anchors().size() > 20 || s.anchors().stream().anyMatch(a -> a == null || a.documentId() == null
                        || a.evidence() == null || a.evidence().isBlank() || a.evidence().length() > 2000));
    }

    /** 执行观察性评估并保存结果。 */
    public EvaluationController.RunResponse run(EvaluationController.RunRequest request, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        if (request == null || request.datasetId() == null || request.kbId() == null || request.topK() == null
                || request.topK() < 1 || request.topK() > 10) throw new BizException(ErrorCode.PARAM_INVALID);
        String source = mapper.findSamples(request.datasetId());
        if (source == null) throw new BizException(ErrorCode.NOT_FOUND);
        List<RetrievalEvaluation.Sample> samples = json.readValue(source, new TypeReference<>() {});
        var metrics = evaluation.evaluate(samples, request.topK(), request.kbId(), user);
        long id = IdWorker.getId();
        mapper.insertRun(id, request.datasetId(), request.kbId(), request.topK(), json.writeValueAsString(metrics), user.getUserId());
        return new EvaluationController.RunResponse(String.valueOf(id), metrics);
    }

    /** 读取已保存的运行指标。 */
    public EvaluationController.RunResponse get(Long id, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        String metrics = id == null ? null : mapper.findRun(id);
        if (metrics == null) throw new BizException(ErrorCode.NOT_FOUND);
        return new EvaluationController.RunResponse(String.valueOf(id), json.readValue(metrics, RetrievalEvaluation.Result.class));
    }

    /** 列出近期数据集版本。 */
    public List<Map<String, Object>> listDatasets(UserContext user) {
        requireAdmin(user);
        return mapper.listDatasets(100).stream().map(row -> {
            Map<String, Object> result = new LinkedHashMap<>(row);
            if (result.get("id") != null) result.put("id", result.get("id").toString());
            if (result.get("created_by") != null) result.put("created_by", result.get("created_by").toString());
            return result;
        }).toList();
    }

    /** 读取已保存的数据集样本。 */
    public List<RetrievalEvaluation.Sample> getSamples(Long id, UserContext user) throws JsonProcessingException {
        requireAdmin(user);
        String source = id == null ? null : mapper.findSamples(id);
        if (source == null) throw new BizException(ErrorCode.NOT_FOUND);
        return json.readValue(source, new TypeReference<>() {});
    }

    private static void requireAdmin(UserContext user) {
        if (user == null || !user.isAdmin() || user.getUserId() == null) throw new BizException(ErrorCode.FORBIDDEN);
    }
}
