package com.zjl.knowledge.parser;

import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.metadata.ChunkMetadata;
import java.util.Map;

/**
 * Parent-Child 检索文本
 *
 * 仅负责将已验证的标题与 Child 原文投影为检索表示，不改变 SQL 权威原文
 *
 * @author yhs
 * @date 2026-09-24
 */
public final class ParentChildSearchableText {

    private ParentChildSearchableText() {
    }

    /** 重建索引时使用与初次导入一致的检索文本。 */
    public static String forChunk(KbDocumentChunk chunk) {
        ChunkMetadata metadata = ChunkMetadata.fromJson(chunk.getMetadataJson());
        if (metadata == null) {
            return chunk.getChunkText();
        }
        Map<String, Object> extra = metadata.extensionFields();
        if (!extra.containsKey("parentNodeId")) {
            return chunk.getChunkText();
        }
        Object title = extra.get("sourceDocumentTitle");
        Object heading = extra.get("headingPath");
        if (!(title instanceof String)) {
            throw new IllegalArgumentException("父子分块缺少源文档标题");
        }
        return assemble((String) title, heading instanceof String ? (String) heading : null, chunk.getChunkText());
    }

    /**
     * 组装 Parent-Child Child 的检索文本
     *
     * @param sourceDocumentTitle parent_child.json 中冻结的文档标题
     * @param parentTitle 当前 Parent 标题
     * @param childContent Child 原文
     * @return 用于 Embedding 与 rerank 的检索文本
     */
    public static String assemble(String sourceDocumentTitle, String parentTitle, String childContent) {
        if (!hasText(sourceDocumentTitle) || !hasText(childContent)) {
            throw new IllegalArgumentException("Parent-Child 检索文本缺少文档标题或 Child 原文");
        }
        if (!hasText(parentTitle)) {
            return sourceDocumentTitle.trim() + "\n" + childContent.trim();
        }
        return sourceDocumentTitle.trim() + "\n" + parentTitle.trim() + "\n" + childContent.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
