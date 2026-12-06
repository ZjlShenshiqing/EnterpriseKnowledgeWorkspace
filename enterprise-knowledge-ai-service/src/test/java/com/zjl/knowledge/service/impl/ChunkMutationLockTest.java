package com.zjl.knowledge.service.impl;

import com.zjl.common.exception.BizException;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.service.DocumentVisibilityService;
import com.zjl.knowledge.service.KbMilvusRoutingService;
import com.zjl.knowledge.service.VectorSyncService;
import com.zjl.knowledge.token.TokenCounterService;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChunkMutationLockTest {
    @Test
    void chunkEditChecksRunningStatusUnderDocumentLock() {
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        KbDocumentPermissionMapper permissions = mock(KbDocumentPermissionMapper.class);
        DocumentVisibilityService visibility = mock(DocumentVisibilityService.class);
        KbDocument doc = new KbDocument();
        doc.setId(1L);
        doc.setOwnerId(2L);
        doc.setStatus("RUNNING");
        when(documents.selectForUpdate(1L)).thenReturn(doc);
        when(visibility.canView(eq(doc), any(), anyList())).thenReturn(true);
        var service = new KbChunkServiceImpl(documents, permissions, mock(VectorSyncService.class),
                mock(KbMilvusRoutingService.class), mock(TokenCounterService.class),
                mock(TransactionTemplate.class), visibility);
        assertThrows(BizException.class, () -> service.update(1L, 3L, null,
                UserContext.builder().userId(2L).build()));
        verify(documents).selectForUpdate(1L);
        verify(documents, never()).selectById(anyLong());
    }
}
