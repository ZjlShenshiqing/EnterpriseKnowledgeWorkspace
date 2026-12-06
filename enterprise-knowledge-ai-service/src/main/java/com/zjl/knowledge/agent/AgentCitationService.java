package com.zjl.knowledge.agent;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.mapper.KbAgentMessageMapper;
import com.zjl.knowledge.entity.KbDocumentPermission;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.metadata.ChunkMetadata;
import com.zjl.knowledge.service.DocumentVisibilityService;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/** 预览当前仍有权访问的回答来源。 */
@Service
@RequiredArgsConstructor
public class AgentCitationService {
    private final KbAgentMessageMapper messages;
    private final AgentSessionService sessions;
    private final KbDocumentMapper documents;
    private final KbDocumentChunkMapper chunks;
    private final KbDocumentPermissionMapper permissions;
    private final DocumentVisibilityService visibility;
    private final ObjectMapper json;

    /** 当前可见的来源内容。 */
    public record Preview(String citationId, String title, String content) {}

    /** 先验证消息归属，再从来源快照查找并实时复核权限。 */
    public Preview preview(Long messageId, String citationId, UserContext user) {
        var message = messageId == null ? null : messages.selectById(messageId);
        if (message == null || !"assistant".equals(message.getRole()) || user == null || user.getUserId() == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        sessions.requireSession(message.getSessionId(), user.getUserId());
        List<CitationTrace.Source> sources;
        try {
            sources = json.readValue(message.getSourceCards(), new TypeReference<>() {});
        } catch (Exception e) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (sources == null) throw new BizException(ErrorCode.NOT_FOUND);
        CitationTrace.Source source = sources.stream().filter(s -> Objects.equals(s.citationId(), citationId))
                .findFirst().orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND));
        var doc = documents.selectById(source.documentId());
        if (doc == null || !"SUCCESS".equals(doc.getStatus()) || Integer.valueOf(0).equals(doc.getEnabled())
                || Integer.valueOf(1).equals(doc.getDeleted())) throw new BizException(ErrorCode.NOT_FOUND);
        var grants = permissions.selectList(Wrappers.lambdaQuery(KbDocumentPermission.class)
                .eq(KbDocumentPermission::getDocumentId, source.documentId()));
        if (!visibility.canView(doc, user, grants)) throw new BizException(ErrorCode.NOT_FOUND);
        var chunk = chunks.selectById(source.chunkId());
        if (chunk == null || !Objects.equals(chunk.getDocumentId(), source.documentId())
                || Integer.valueOf(0).equals(chunk.getEnabled())) throw new BizException(ErrorCode.NOT_FOUND);
        if (source.fingerprint() == null
                || !source.fingerprint().equals(CitationTrace.fingerprint(chunk.getChunkText()))) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        ChunkMetadata metadata = ChunkMetadata.fromJson(chunk.getMetadataJson());
        if (chunk.getMetadataJson() != null && !chunk.getMetadataJson().isBlank()
                && !"{}".equals(chunk.getMetadataJson().trim()) && metadata == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!user.isAdmin() && metadata != null && "ADMIN_ONLY".equals(metadata.getSensitivityLevel())) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return new Preview(citationId, doc.getTitle(), chunk.getChunkText());
    }
}
