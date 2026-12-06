package com.zjl.knowledge.service.retrieval;

import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.KbDocumentChunk;
import com.zjl.knowledge.mapper.KbDocumentChunkMapper;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.service.DocumentVisibilityService;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ParentContextExpansionServiceTest {
    @Test
    void expandsOnlyEnabledVisibleChildrenOfAuthorizedDocumentAndParent() {
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        KbDocumentChunkMapper chunks = mock(KbDocumentChunkMapper.class);
        KbDocumentPermissionMapper permissions = mock(KbDocumentPermissionMapper.class);
        DocumentVisibilityService visibility = mock(DocumentVisibilityService.class);
        UserContext user = UserContext.builder().userId(1L).projectId(2L).build();
        KbDocument doc = new KbDocument();
        doc.setId(10L);
        doc.setStatus("SUCCESS");
        doc.setEnabled(1);
        when(documents.selectById(10L)).thenReturn(doc);
        when(visibility.canView(eq(doc), eq(user), anyList())).thenReturn(true);
        KbDocumentChunk hit = chunk(1L, 10L, "p", "first", 0);
        KbDocumentChunk sibling = chunk(2L, 10L, "p", "second", 1);
        KbDocumentChunk sensitive = chunk(3L, 10L, "p", "secret", 2);
        sensitive.setMetadataJson("{\"parentNodeId\":\"p\",\"sensitivityLevel\":\"ADMIN_ONLY\"}");
        KbDocumentChunk other = chunk(4L, 99L, "p", "other document", 3);
        KbDocumentChunk otherParent = chunk(5L, 10L, "q", "other parent", 4);
        KbDocumentChunk disabled = chunk(6L, 10L, "p", "disabled", 5);
        disabled.setEnabled(0);
        when(chunks.selectBatchIds(anyCollection())).thenReturn(List.of(hit));
        when(chunks.selectList(any())).thenReturn(List.of(disabled, sibling, other, hit, sensitive, otherParent));
        var service = new ParentContextExpansionService(documents, chunks, permissions, visibility);
        var result = service.expand(10L, List.of(1L), user);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).text()).isEqualTo("first\nsecond");
        assertThat(result.get(0).chunkIndexes()).containsExactly(0, 1);
    }

    @Test
    void returnsNothingWhenCurrentDocumentIsNotVisible() {
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        KbDocumentChunkMapper chunks = mock(KbDocumentChunkMapper.class);
        KbDocumentPermissionMapper permissions = mock(KbDocumentPermissionMapper.class);
        DocumentVisibilityService visibility = mock(DocumentVisibilityService.class);
        KbDocument doc = new KbDocument();
        doc.setStatus("SUCCESS");
        doc.setEnabled(1);
        when(documents.selectById(10L)).thenReturn(doc);
        assertThat(new ParentContextExpansionService(documents, chunks, permissions, visibility)
                .expand(10L, List.of(1L), UserContext.builder().userId(1L).build())).isEmpty();
        verifyNoInteractions(chunks);
    }

    private static KbDocumentChunk chunk(long id, long docId, String parent, String text, int index) {
        KbDocumentChunk chunk = new KbDocumentChunk();
        chunk.setId(id);
        chunk.setDocumentId(docId);
        chunk.setChunkIndex(index);
        chunk.setChunkText(text);
        chunk.setEnabled(1);
        chunk.setMetadataJson("{\"parentNodeId\":\"" + parent + "\"}");
        return chunk;
    }
}
