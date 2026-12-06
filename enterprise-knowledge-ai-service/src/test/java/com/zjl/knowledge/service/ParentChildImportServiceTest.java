package com.zjl.knowledge.service;

import com.zjl.common.exception.BizException;
import com.zjl.knowledge.dto.KbDocumentUploadRequest;
import com.zjl.knowledge.parser.MineruDocumentPackageParser;
import com.zjl.knowledge.parser.ParentChildPackage;
import com.zjl.knowledge.web.UserContext;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ParentChildImportServiceTest {
    @Test
    void validatesPackageBeforeUploadingPdfAndStructure() throws Exception {
        MineruDocumentPackageParser parser = mock(MineruDocumentPackageParser.class);
        DocumentUploadService uploads = mock(DocumentUploadService.class);
        ParentChildPackage pack = new ParentChildPackage("p", "title", new byte[]{1}, new byte[]{2}, null);
        when(parser.parse(any(java.io.InputStream.class))).thenReturn(pack);
        when(uploads.uploadParentChild(any(), any(), any(), eq(pack))).thenReturn(8L);
        var file = new MockMultipartFile("file", "manual.zip", "application/zip", new byte[]{1});
        assertEquals(8L, new ParentChildImportService(parser, uploads).importPackage(
                UserContext.builder().userId(1L).build(), new KbDocumentUploadRequest(), file));
        verify(uploads).uploadParentChild(any(), any(), argThat(pdf ->
                "manual.pdf".equals(pdf.getOriginalFilename()) && pdf.getSize() == 1), eq(pack));
    }

    @Test
    void invalidPackageDoesNotWriteAnything() {
        MineruDocumentPackageParser parser = mock(MineruDocumentPackageParser.class);
        DocumentUploadService uploads = mock(DocumentUploadService.class);
        when(parser.parse(any(java.io.InputStream.class))).thenThrow(new IllegalArgumentException("invalid"));
        var file = new MockMultipartFile("file", "bad.zip", "application/zip", new byte[]{1});
        assertThrows(BizException.class, () -> new ParentChildImportService(parser, uploads).importPackage(
                UserContext.builder().userId(1L).build(), new KbDocumentUploadRequest(), file));
        verifyNoInteractions(uploads);
    }
}
