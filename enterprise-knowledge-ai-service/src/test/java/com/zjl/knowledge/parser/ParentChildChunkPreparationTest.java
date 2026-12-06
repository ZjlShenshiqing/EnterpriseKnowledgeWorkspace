package com.zjl.knowledge.parser;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjl.knowledge.service.FileStorageService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ParentChildChunkPreparationTest {
    @Test
    void loadsStructureAndPreservesOriginalText() throws Exception {
        FileStorageService storage = mock(FileStorageService.class);
        String json = "{\"parents\":[{\"parent_id\":\"p\",\"title\":\"Section\"}],"
                + "\"children\":[{\"child_id\":\"c\",\"parent_id\":\"p\",\"document_order\":1,\"content\":\"Body\"}]}";
        when(storage.read("structure-key")).thenReturn(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        var prep = new ParentChildChunkPreparation(storage, new MineruDocumentPackageParser(new ObjectMapper()),
                new ParentChildChunkAssembler());
        var chunks = prep.prepare("structure-key", "Manual");
        assertEquals("Body", chunks.get(0).sourceContent());
        assertEquals("Manual\nSection\nBody", chunks.get(0).searchableContent());
    }
}
