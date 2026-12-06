package com.zjl.knowledge.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** 保存本轮检索得到的可追溯来源。 */
public class CitationTrace {
    private static final Pattern CITATION = Pattern.compile("\\[(E\\d+)]");
    private final List<Source> sources = new ArrayList<>();

    /** 来源只保存权威记录的标识，预览时重新加载和授权。 */
    public record Source(String citationId, Long documentId, Long chunkId, String fingerprint) {}

    /** 为服务端检索结果分配本轮唯一引用标识。 */
    @SuppressWarnings("unchecked")
    public void capture(Object data) {
        if (!(data instanceof Map<?, ?> result) || !(result.get("documents") instanceof List<?> documents)) return;
        for (Object item : documents) {
            if (!(item instanceof Map<?, ?> doc) || !(doc.get("matchedChunks") instanceof List<?> chunks)) continue;
            Long docId = id(doc.get("documentId"));
            for (Object entry : chunks) {
                if (!(entry instanceof Map<?, ?> chunk)) continue;
                Long chunkId = id(chunk.get("chunkId"));
                if (docId == null || chunkId == null || !(chunk.get("text") instanceof String text)) continue;
                String fingerprint = fingerprint(text);
                Source source = sources.stream().filter(s -> s.documentId().equals(docId) && s.chunkId().equals(chunkId)
                                && s.fingerprint().equals(fingerprint))
                        .findFirst().orElse(null);
                if (source == null) {
                    source = new Source("E" + (sources.size() + 1), docId, chunkId, fingerprint);
                    sources.add(source);
                }
                ((Map<String, Object>) chunk).put("citationId", source.citationId());
            }
        }
    }

    /** 有来源时要求回答引用至少一个已知标识，不接受虚构标识。 */
    public boolean valid(String answer) {
        Matcher matcher = CITATION.matcher(answer == null ? "" : answer);
        boolean found = false;
        while (matcher.find()) {
            found = true;
            String id = matcher.group(1);
            if (sources.stream().noneMatch(s -> s.citationId().equals(id))) return false;
        }
        return found || sources.isEmpty();
    }

    /** 返回本轮来源快照。 */
    public List<Source> sources() { return List.copyOf(sources); }

    /** 对检索时的正文计算指纹，避免引用指向后来修改的内容。 */
    public static String fingerprint(String text) {
        if (text == null) return null;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Long id(Object value) {
        try { return value == null ? null : Long.valueOf(value.toString()); }
        catch (NumberFormatException e) { return null; }
    }
}
