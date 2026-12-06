package com.zjl.knowledge.service.retrieval;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.entity.KbDocumentPermission;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.metadata.ChunkMetadata;
import com.zjl.knowledge.service.DocumentVisibilityService;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 依据权威分块记录展开同一父节点的可见正文。 */
@Service
@RequiredArgsConstructor
public class ParentContextExpansionService {
    private final KbDocumentMapper documents;
    private final KbDocumentChunkMapper chunks;
    private final KbDocumentPermissionMapper permissions;
    private final DocumentVisibilityService visibility;

    /** 重新校验文档权限、状态及每个相邻分块的敏感级别。 */
    public List<RetrievalResult.ParentContext> expand(Long documentId, List<Long> hitIds, UserContext user) {
        if (documentId == null || user == null || hitIds == null || hitIds.isEmpty()) return List.of();
        KbDocument document = documents.selectById(documentId);
        if (document == null || !"SUCCESS".equals(document.getStatus())
                || Integer.valueOf(0).equals(document.getEnabled())
                || Integer.valueOf(1).equals(document.getDeleted())) return List.of();
        List<KbDocumentPermission> grants = permissions.selectList(Wrappers.lambdaQuery(KbDocumentPermission.class)
                .eq(KbDocumentPermission::getDocumentId, documentId));
        if (!visibility.canView(document, user, grants)) return List.of();

        Set<String> parents = new LinkedHashSet<>();
        for (KbDocumentChunk hit : chunks.selectBatchIds(hitIds)) {
            if (visible(hit, documentId, user)) {
                String parent = parentId(hit);
                if (parent != null) parents.add(parent);
            }
        }
        if (parents.isEmpty()) return List.of();
        List<KbDocumentChunk> candidates = chunks.selectList(Wrappers.lambdaQuery(KbDocumentChunk.class)
                .eq(KbDocumentChunk::getDocumentId, documentId));
        return parents.stream().map(parent -> {
            List<KbDocumentChunk> siblings = candidates.stream()
                    .filter(chunk -> visible(chunk, documentId, user) && parent.equals(parentId(chunk)))
                    .filter(chunk -> chunk.getChunkText() != null && !chunk.getChunkText().isBlank())
                    .sorted(Comparator.comparing(KbDocumentChunk::getChunkIndex,
                            Comparator.nullsLast(Integer::compareTo)))
                    .toList();
            String text = siblings.stream().map(KbDocumentChunk::getChunkText)
                    .collect(java.util.stream.Collectors.joining("\n"));
            return new RetrievalResult.ParentContext(parent, siblings.stream().map(KbDocumentChunk::getChunkIndex)
                    .filter(Objects::nonNull).toList(), text);
        }).filter(context -> !context.text().isBlank()).toList();
    }

    private static boolean visible(KbDocumentChunk chunk, Long documentId, UserContext user) {
        if (chunk == null || !Objects.equals(chunk.getDocumentId(), documentId)
                || Integer.valueOf(0).equals(chunk.getEnabled())) return false;
        ChunkMetadata metadata = ChunkMetadata.fromJson(chunk.getMetadataJson());
        return user.isAdmin() || metadata == null || !"ADMIN_ONLY".equals(metadata.getSensitivityLevel());
    }

    private static String parentId(KbDocumentChunk chunk) {
        ChunkMetadata metadata = ChunkMetadata.fromJson(chunk.getMetadataJson());
        if (metadata == null) return null;
        Object value = metadata.extensionFields().get("parentNodeId");
        return value instanceof String s && !s.isBlank() ? s : null;
    }
}
