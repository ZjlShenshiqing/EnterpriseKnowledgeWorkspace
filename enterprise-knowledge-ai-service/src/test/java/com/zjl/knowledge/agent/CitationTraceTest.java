package com.zjl.knowledge.agent;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CitationTraceTest {
    @Test
    void assignsStableTurnLocalIdsAndDetectsFabricatedCitations() {
        Map<String, Object> chunk = new LinkedHashMap<>(Map.of("chunkId", "11", "text", "evidence"));
        Map<String, Object> doc = Map.of("documentId", 7L, "title", "doc", "matchedChunks", List.of(chunk));
        CitationTrace trace = new CitationTrace();
        trace.capture(Map.of("documents", List.of(doc)));
        trace.capture(Map.of("documents", List.of(doc)));
        assertEquals("E1", chunk.get("citationId"));
        assertEquals(1, trace.sources().size());
        assertTrue(trace.valid("结论 [E1]"));
        assertFalse(trace.valid("结论 [E2]"));
        assertFalse(trace.valid("没有引用"));
    }
}
