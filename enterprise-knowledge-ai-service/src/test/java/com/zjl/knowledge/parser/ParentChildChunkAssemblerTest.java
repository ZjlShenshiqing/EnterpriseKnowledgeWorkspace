package com.zjl.knowledge.parser;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ParentChildChunkAssemblerTest {
    @Test
    void preservesSourceAndBuildsSearchTextInDocumentOrder() {
        var structure = new ParentChildStructure(List.of(new ParentChildStructure.Parent("p", " Section ", 1, "section")),
                List.of(new ParentChildStructure.Child("later", "p", 9, "Second", "text"),
                        new ParentChildStructure.Child("first", "p", 2, "First", "text")));
        var chunks = new ParentChildChunkAssembler().prepare(structure, " Manual ");
        assertEquals(0, chunks.get(0).chunkIndex());
        assertEquals("first", chunks.get(0).sourceChildId());
        assertEquals("First", chunks.get(0).sourceContent());
        assertEquals("Manual\nSection\nFirst", chunks.get(0).searchableContent());
    }

    @Test
    void rejectsOrphanChild() {
        var structure = new ParentChildStructure(List.of(),
                List.of(new ParentChildStructure.Child("c", "missing", 1, "text", "text")));
        assertThrows(IllegalArgumentException.class, () -> new ParentChildChunkAssembler().prepare(structure, "Title"));
    }
}
