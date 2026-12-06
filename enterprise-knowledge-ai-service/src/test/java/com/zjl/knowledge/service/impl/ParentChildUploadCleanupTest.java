package com.zjl.knowledge.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.dto.KbDocumentUploadRequest;
import com.zjl.knowledge.entity.KbCategory;
import com.zjl.knowledge.entity.KbDocument;
import com.zjl.knowledge.entity.KbDocumentPermission;
import com.zjl.knowledge.mapper.KbDocumentMapper;
import com.zjl.knowledge.mapper.KbDocumentPermissionMapper;
import com.zjl.knowledge.mapper.KbKnowledgeBaseMapper;
import com.zjl.knowledge.parser.ParentChildPackage;
import com.zjl.knowledge.service.FileStorageService;
import com.zjl.knowledge.service.KbCategoryService;
import com.zjl.knowledge.service.TikaDocumentParser;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import org.springframework.transaction.support.TransactionCallback;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ParentChildUploadCleanupTest {
    @Test
    void savesStructureMetadataAndProjectPermissionInSameTransaction() throws Exception {
        FileStorageService storage = mock(FileStorageService.class);
        KbCategoryService categories = mock(KbCategoryService.class);
        KbDocumentMapper documents = mock(KbDocumentMapper.class);
        KbDocumentPermissionMapper permissions = mock(KbDocumentPermissionMapper.class);
        TikaDocumentParser parser = mock(TikaDocumentParser.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(categories.getById(anyLong())).thenReturn(new KbCategory());
        when(parser.detectMime(any(), anyString())).thenReturn("application/pdf");
        when(storage.store(isNull(), anyString(), any(InputStream.class)))
                .thenReturn("pdf-key", "structure-key");
        when(transactions.execute(any(TransactionCallback.class))).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
        when(documents.insert(any(KbDocument.class))).thenAnswer(invocation -> {
            KbDocument document = invocation.getArgument(0);
            document.setId(10L);
            return 1;
        });
        var service = new DocumentUploadServiceImpl(documents, categories, permissions,
                mock(KbKnowledgeBaseMapper.class), parser, storage, new ObjectMapper(), transactions);
        KbDocumentUploadRequest meta = new KbDocumentUploadRequest();
        meta.setTitle("title");
        meta.setCategoryId(1L);
        meta.setPermissionType("PROJECT");
        meta.setGrantProjectId(9L);
        var pdf = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});
        var pack = new ParentChildPackage("p", "Original title", new byte[]{1}, new byte[]{2}, null);
        assertEquals(10L, service.uploadParentChild(UserContext.builder().userId(1L).build(), meta, pdf, pack));
        ArgumentCaptor<KbDocument> saved = ArgumentCaptor.forClass(KbDocument.class);
        verify(documents).insert(saved.capture());
        assertEquals("structure-key", new ObjectMapper().readTree(saved.getValue().getMetadata())
                .get("parentChildJsonUrl").asText());
        ArgumentCaptor<KbDocumentPermission> permission = ArgumentCaptor.forClass(KbDocumentPermission.class);
        verify(permissions).insert(permission.capture());
        assertEquals("PROJECT", permission.getValue().getPermissionTargetType());
        assertEquals(9L, permission.getValue().getPermissionTargetId());
    }

    @Test
    void deletesStoredPdfWhenStructureStorageFails() throws Exception {
        FileStorageService storage = mock(FileStorageService.class);
        KbCategoryService categories = mock(KbCategoryService.class);
        TikaDocumentParser parser = mock(TikaDocumentParser.class);
        when(categories.getById(anyLong())).thenReturn(new KbCategory());
        when(parser.detectMime(any(), anyString())).thenReturn("application/pdf");
        when(storage.store(isNull(), anyString(), any(InputStream.class)))
                .thenReturn("pdf-key").thenThrow(new IOException("storage unavailable"));
        var service = new DocumentUploadServiceImpl(mock(KbDocumentMapper.class), categories,
                mock(KbDocumentPermissionMapper.class), mock(KbKnowledgeBaseMapper.class), parser,
                storage, new ObjectMapper(), mock(TransactionTemplate.class));
        KbDocumentUploadRequest meta = new KbDocumentUploadRequest();
        meta.setTitle("title");
        meta.setCategoryId(1L);
        meta.setPermissionType("ALL");
        var pdf = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});
        var pack = new ParentChildPackage("p", "title", new byte[]{1}, new byte[]{2}, null);
        assertThrows(BizException.class, () -> service.uploadParentChild(
                UserContext.builder().userId(1L).build(), meta, pdf, pack));
        verify(storage).delete("pdf-key");
    }

    @Test
    void deletesBothFilesWhenDatabaseTransactionFails() throws Exception {
        FileStorageService storage = mock(FileStorageService.class);
        KbCategoryService categories = mock(KbCategoryService.class);
        TikaDocumentParser parser = mock(TikaDocumentParser.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(categories.getById(anyLong())).thenReturn(new KbCategory());
        when(parser.detectMime(any(), anyString())).thenReturn("application/pdf");
        when(storage.store(isNull(), anyString(), any(InputStream.class)))
                .thenReturn("pdf-key", "structure-key");
        when(transactions.execute(any(TransactionCallback.class))).thenThrow(new IllegalStateException("database unavailable"));
        var service = new DocumentUploadServiceImpl(mock(KbDocumentMapper.class), categories,
                mock(KbDocumentPermissionMapper.class), mock(KbKnowledgeBaseMapper.class), parser,
                storage, new ObjectMapper(), transactions);
        KbDocumentUploadRequest meta = new KbDocumentUploadRequest();
        meta.setTitle("title");
        meta.setCategoryId(1L);
        meta.setPermissionType("ALL");
        var pdf = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});
        var pack = new ParentChildPackage("p", "title", new byte[]{1}, new byte[]{2}, null);
        assertThrows(IllegalStateException.class, () -> service.uploadParentChild(
                UserContext.builder().userId(1L).build(), meta, pdf, pack));
        verify(storage).delete("pdf-key");
        verify(storage).delete("structure-key");
    }
}
