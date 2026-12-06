package com.zjl.knowledge.parser;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class MineruDocumentPackageParserTest {
    private final MineruDocumentPackageParser parser = new MineruDocumentPackageParser(new ObjectMapper());

    @Test
    void acceptsVerifiedPackageAndSortsChildren() throws Exception {
        var result = parser.parse(archive("p", false, false));
        assertEquals("Manual", result.sourceDocumentTitle());
        assertEquals(2, result.structure().children().get(0).documentOrder());
        assertEquals(9, result.structure().children().get(1).documentOrder());
    }

    @Test
    void rejectsChildReferencingUnknownParent() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> parser.parse(archive("missing", false, false)));
    }

    @Test
    void rejectsHashMismatchAndUnexpectedArchiveEntries() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> parser.parse(archive("p", true, false)));
        assertThrows(IllegalArgumentException.class, () -> parser.parse(archive("p", false, true)));
    }

    private byte[] archive(String parent, boolean badHash, boolean extra) throws Exception {
        byte[] pdf = "%PDF-1.4 fixture".getBytes(StandardCharsets.UTF_8);
        byte[] json = ("{\"document\":{\"metadata\":{\"document\":{\"title\":\"Manual\"}}},"
                + "\"parents\":[{\"parent_id\":\"p\",\"title\":\"Section\"}],\"children\":["
                + "{\"child_id\":\"b\",\"parent_id\":\"" + parent + "\",\"document_order\":9,\"content\":\"B\"},"
                + "{\"child_id\":\"a\",\"parent_id\":\"" + parent + "\",\"document_order\":2,\"content\":\"A\"}]}")
                .getBytes(StandardCharsets.UTF_8);
        String manifest = "{\"package_id\":\"test\",\"parent_count\":1,\"child_count\":2,\"files\":{"
                + "\"document.pdf\":{\"size_bytes\":" + pdf.length + ",\"sha256\":\""
                + (badHash ? "bad" : hash(pdf)) + "\"},\"parent_child.json\":{\"size_bytes\":"
                + json.length + ",\"sha256\":\"" + hash(json) + "\"}}}";
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            entry(zip, "manifest.json", manifest.getBytes(StandardCharsets.UTF_8));
            entry(zip, "document.pdf", pdf);
            entry(zip, "parent_child.json", json);
            if (extra) entry(zip, "../other", pdf);
        }
        return output.toByteArray();
    }

    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void entry(ZipOutputStream zip, String name, byte[] bytes) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }
}
