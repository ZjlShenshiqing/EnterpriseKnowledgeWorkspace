package com.zjl.knowledge.agent.evaluation;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zjl.knowledge.entity.KbDocumentPermission;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.service.DocumentVisibilityService;
import com.zjl.knowledge.service.retrieval.RagRetrievalService;
import com.zjl.knowledge.service.retrieval.RetrievalResult;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.ArrayList;
import java.util.Objects;

/** 使用真实检索和当前权限计算离线评估指标。 */
@Service
@RequiredArgsConstructor
public class RetrievalEvaluation {
    private final RagRetrievalService retrieval;
    private final KbDocumentMapper documents;
    private final KbDocumentPermissionMapper permissions;
    private final DocumentVisibilityService visibility;

    /** 期望命中的文档与正文片段。 */
    public record Anchor(Long documentId, String evidence) {}
    /** 一个查询及其预期证据。 */
    public record Sample(String question, List<Anchor> anchors) {}
    /** 单次评估聚合结果，未命中与失败均计入可评估样本。 */
    public record Result(int sampleCount, int eligible, int unsupported, int failed,
                         Double hitRate, Double recall, Double mrr, List<SampleResult> samples) {
        /** 兼容没有明细的历史评估记录。 */
        public Result(int sampleCount, int eligible, int unsupported, int failed,
                      Double hitRate, Double recall, Double mrr) {
            this(sampleCount, eligible, unsupported, failed, hitRate, recall, mrr, List.of());
        }
    }
    /** 样本序号、命中统计及状态，不保存文档正文。 */
    public record SampleResult(int index, String status, int expectedAnchors, int matchedAnchors, Integer firstHitRank) {}

    /** 按文档排名计算 HitRate、锚点召回率及 MRR。 */
    public Result evaluate(List<Sample> samples, int topK, Long kbId, UserContext user) {
        if (samples == null || samples.size() > 100 || topK < 1 || topK > 10 || kbId == null || user == null) {
            throw new IllegalArgumentException("评估参数无效");
        }
        int eligible = 0, unsupported = 0, failed = 0, hits = 0, expected = 0, matched = 0;
        double reciprocalRank = 0;
        List<SampleResult> details = new ArrayList<>();
        for (Sample sample : samples) {
            int index = details.size() + 1;
            List<Anchor> anchors = sample == null || sample.anchors() == null ? List.of()
                    : sample.anchors().stream().filter(Objects::nonNull)
                    .filter(a -> a.documentId() != null && a.evidence() != null && !a.evidence().isBlank())
                    .map(a -> new Anchor(a.documentId(), normalize(a.evidence()))).distinct().toList();
            if (sample == null || sample.question() == null || sample.question().isBlank() || anchors.isEmpty()
                    || anchors.stream().anyMatch(a -> !permitted(a.documentId(), kbId, user))) {
                unsupported++;
                details.add(new SampleResult(index, "UNSUPPORTED", anchors.size(), 0, null));
                continue;
            }
            eligible++;
            expected += anchors.size();
            try {
                RetrievalResult result = retrieval.retrieve(sample.question(), topK, user, kbId);
                var found = result == null || result.documents() == null ? List.<RetrievalResult.DocumentResult>of()
                        : result.documents().stream().limit(topK).toList();
                int first = 0;
                int sampleMatches = 0;
                for (Anchor anchor : anchors) {
                    for (int i = 0; i < found.size(); i++) {
                        var doc = found.get(i);
                        if (Objects.equals(anchor.documentId(), doc.documentId()) && doc.matchedChunks() != null
                                && doc.matchedChunks().stream().anyMatch(c -> normalize(c.text()).contains(anchor.evidence()))) {
                            sampleMatches++;
                            if (first == 0 || i + 1 < first) first = i + 1;
                            break;
                        }
                    }
                }
                matched += sampleMatches;
                if (first > 0) { hits++; reciprocalRank += 1.0 / first; }
                details.add(new SampleResult(index, first > 0 ? "HIT" : "MISS", anchors.size(), sampleMatches,
                        first > 0 ? first : null));
            } catch (RuntimeException ex) {
                failed++;
                details.add(new SampleResult(index, "FAILED", anchors.size(), 0, null));
            }
        }
        return new Result(samples.size(), eligible, unsupported, failed,
                eligible == 0 ? null : (double) hits / eligible,
                eligible == 0 ? null : (double) matched / expected,
                eligible == 0 ? null : reciprocalRank / eligible, List.copyOf(details));
    }

    private boolean permitted(Long documentId, Long kbId, UserContext user) {
        var doc = documents.selectById(documentId);
        if (doc == null || !Objects.equals(doc.getKbId(), kbId) || !"SUCCESS".equals(doc.getStatus())
                || Integer.valueOf(0).equals(doc.getEnabled()) || Integer.valueOf(1).equals(doc.getDeleted())) return false;
        var grants = permissions.selectList(Wrappers.lambdaQuery(KbDocumentPermission.class)
                .eq(KbDocumentPermission::getDocumentId, documentId));
        return visibility.canView(doc, user, grants);
    }

    private static String normalize(String text) {
        return text == null ? "" : text.trim().replaceAll("\\s+", " ");
    }
}
