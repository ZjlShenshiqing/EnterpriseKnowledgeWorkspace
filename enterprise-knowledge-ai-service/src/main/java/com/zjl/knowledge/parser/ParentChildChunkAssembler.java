package com.zjl.knowledge.parser;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * MinerU Child 分块映射器
 *
 * 将 JSON 定义的 Child 按原文顺序映射为连续系统序号，并分离检索文本与原文内容
 *
 * @author yhs
 * @date 2026-09-21
 */
@Component
public class ParentChildChunkAssembler {

    /**
     * 组装可检索 Child
     *
     * `document_order` 仅负责确定顺序，连续 `chunk_index` 在本地生成，避免将外部稀疏序号混作系统序号
     *
     * @param structure 已验证的 Parent-Child 结构
     * @param sourceDocumentTitle parent_child.json 中冻结的文档标题
     * @return 按原文顺序排列的 Child 映射
     */
    public List<PreparedChild> prepare(ParentChildStructure structure, String sourceDocumentTitle) {
        if (structure == null || structure.children().isEmpty()) {
            return List.of();
        }
        Map<String, ParentChildStructure.Parent> parentsById = new HashMap<>();
        structure.parents().forEach(parent -> parentsById.put(parent.parentId(), parent));

        List<ParentChildStructure.Child> children = structure.children().stream()
                .sorted(Comparator.comparingInt(ParentChildStructure.Child::documentOrder))
                .toList();
        List<PreparedChild> prepared = new ArrayList<>(children.size());
        for (int i = 0; i < children.size(); i++) {
            ParentChildStructure.Child child = children.get(i);
            ParentChildStructure.Parent parent = parentsById.get(child.parentId());
            if (parent == null || !StringUtils.hasText(child.childId())
                    || !StringUtils.hasText(child.parentId()) || !StringUtils.hasText(child.content())) {
                throw new IllegalArgumentException("Parent-Child 结构缺少有效关联或正文");
            }
            String headingPath = StringUtils.hasText(parent.title()) ? parent.title().trim() : "";
            String searchableContent = ParentChildSearchableText.assemble(
                    sourceDocumentTitle, headingPath, child.content());
            prepared.add(new PreparedChild(i, child.documentOrder(), child.childId(), child.parentId(),
                    headingPath, child.content(), searchableContent, child.type()));
        }
        return List.copyOf(prepared);
    }

    /**
     * 系统内 Child 分块映射
     *
     * @param chunkIndex 连续系统分块序号
     * @param documentOrder JSON 中的稀疏原文顺序
     * @param sourceChildId JSON 中的 Child 标识
     * @param parentNodeId JSON 中直接声明的 Parent 标识
     * @param headingPath 所属 Parent 标题
     * @param sourceContent 用于 SQL 与生成上下文的 Child 原文
     * @param searchableContent 用于向量检索的标题与原文组合
     * @param type JSON 中的 Child 节点类型
     * @author yhs
     * @date 2026-09-21
     */
    public record PreparedChild(int chunkIndex, int documentOrder, String sourceChildId, String parentNodeId,
                                String headingPath, String sourceContent, String searchableContent, String type) {
    }
}
