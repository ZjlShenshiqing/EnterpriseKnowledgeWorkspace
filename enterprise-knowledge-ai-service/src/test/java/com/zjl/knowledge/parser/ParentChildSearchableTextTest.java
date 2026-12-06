package com.zjl.knowledge.parser;

import com.zjl.knowledge.entity.KbDocumentChunk;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ParentChildSearchableTextTest {
    @Test
    void reconstructsSearchTextForReindexAndKeepsOrdinaryChunksUnchanged() {
        KbDocumentChunk chunk = new KbDocumentChunk();
        chunk.setChunkText("Body");
        chunk.setMetadataJson("{\"parentNodeId\":\"p\",\"sourceDocumentTitle\":\"Manual\",\"headingPath\":\"Section\"}");
        assertEquals("Manual\nSection\nBody", ParentChildSearchableText.forChunk(chunk));
        chunk.setMetadataJson("{}");
        assertEquals("Body", ParentChildSearchableText.forChunk(chunk));
    }
}
