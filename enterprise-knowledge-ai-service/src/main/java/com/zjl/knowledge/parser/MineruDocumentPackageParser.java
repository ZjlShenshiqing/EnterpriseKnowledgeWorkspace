package com.zjl.knowledge.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * MinerU 结构化文档包解析器
 *
 * 在任何存储或任务副作用前校验 ZIP 项、manifest 哈希/长度及文档结构关系
 *
 * @author yhs
 * @date 2026-09-21
 */
@Component
public class MineruDocumentPackageParser {

    private static final long MAX_EXPANDED_PACKAGE_BYTES = 100L * 1024 * 1024;
    private static final Set<String> REQUIRED_ENTRIES = Set.of("manifest.json", "document.pdf", "parent_child.json");

    private final ObjectMapper objectMapper;

    public MineruDocumentPackageParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 解析并验证导入包
     *
     * 不将 ZIP 条目解压到文件系统，并在校验全部通过后才向调用方返回可持久化内容
     *
     * @param archive ZIP 文件字节
     * @return 通过校验的 Parent-Child 包
     */
    public ParentChildPackage parse(byte[] archive) {
        if (archive == null || archive.length == 0) {
            throw invalid("导入包不能为空");
        }
        return parse(new ByteArrayInputStream(archive));
    }

    /**
     * 流式读取并完整校验 ZIP 包
     *
     * 仅在内存保留三个允许的文件内容，不把压缩包整体复制到 JVM 堆中
     *
     * @param archive 上传文件输入流
     * @return 已验证且按 document_order 排序的 Parent-Child 包
     */
    public ParentChildPackage parse(InputStream archive) {
        if (archive == null) {
            throw invalid("导入包不能为空");
        }
        Map<String, byte[]> entries = readEntries(archive);
        if (!entries.keySet().equals(REQUIRED_ENTRIES)) {
            throw invalid("ZIP 必须且只能包含 manifest.json、document.pdf、parent_child.json 三个根文件");
        }

        try {
            JsonNode manifest = objectMapper.readTree(entries.get("manifest.json"));
            JsonNode tree = objectMapper.readTree(entries.get("parent_child.json"));
            if (manifest == null || tree == null || !tree.isObject()) {
                throw invalid("manifest.json 与 parent_child.json 不能为空 JSON 对象");
            }
            String packageId = requiredText(manifest, "package_id", "manifest.package_id");
            String sourceDocumentTitle = requiredNestedText(tree, "document", "metadata", "document", "title");
            verifyManifestFiles(manifest);
            verifyFile(manifest, "document.pdf", entries.get("document.pdf"));
            verifyFile(manifest, "parent_child.json", entries.get("parent_child.json"));
            if (!startsWithPdfSignature(entries.get("document.pdf"))) {
                throw invalid("document.pdf 文件签名非法");
            }
            ParentChildStructure structure = parseStructureTree(tree);
            verifyCount(manifest, "parent_count", structure.parents().size());
            verifyCount(manifest, "child_count", structure.children().size());
            return new ParentChildPackage(packageId, sourceDocumentTitle, entries.get("document.pdf"),
                    entries.get("parent_child.json"), structure);
        } catch (IOException ex) {
            throw invalid("manifest.json 或 parent_child.json 不是有效 JSON");
        }
    }

    /**
     * 解析已通过 ZIP 完整性校验的父子结构 JSON
     *
     * 分块任务重试时从对象存储读取同一结构 JSON，不重新调用 MinerU 或固定 Token 分块器
     *
     * @param jsonBytes 父子结构 JSON 字节
     * @return 校验后的结构 DTO
     */
    public ParentChildStructure parseStructure(byte[] jsonBytes) {
        if (jsonBytes == null || jsonBytes.length == 0) {
            throw invalid("parent_child.json 不能为空");
        }
        try {
            JsonNode tree = objectMapper.readTree(jsonBytes);
            return parseStructureTree(tree);
        } catch (IOException ex) {
            throw invalid("parent_child.json 不是有效 JSON");
        }
    }

    private ParentChildStructure parseStructureTree(JsonNode tree) {
        if (tree == null || !tree.isObject()) {
            throw invalid("parent_child.json 必须是 JSON 对象");
        }
        JsonNode parentNodes = requiredArray(tree, "parents");
        JsonNode childNodes = requiredArray(tree, "children");
        List<ParentChildStructure.Parent> parents = parseParents(parentNodes);
        List<ParentChildStructure.Child> children = parseChildren(childNodes, parents);
        return new ParentChildStructure(parents, children);
    }

    private Map<String, byte[]> readEntries(InputStream archive) {
        Map<String, byte[]> entries = new HashMap<>();
        long expandedBytes = 0;
        try (ZipInputStream zip = new ZipInputStream(archive)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || name.contains("/") || name.contains("\\") || name.contains("..")) {
                    throw invalid("ZIP 仅允许包含指定名称的根文件");
                }
                if (!REQUIRED_ENTRIES.contains(name)) {
                    throw invalid("ZIP 包含不允许的文件项");
                }
                if (entries.containsKey(name)) {
                    throw invalid("ZIP 包含重复文件项");
                }
                ByteArrayOutputStream content = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    expandedBytes += read;
                    if (expandedBytes > MAX_EXPANDED_PACKAGE_BYTES) {
                        throw invalid("ZIP 解压后体积超过允许范围");
                    }
                    content.write(buffer, 0, read);
                }
                entries.put(name, content.toByteArray());
                zip.closeEntry();
            }
        } catch (IOException ex) {
            throw invalid("ZIP 文件损坏或无法读取");
        }
        return entries;
    }

    private List<ParentChildStructure.Parent> parseParents(JsonNode nodes) {
        List<ParentChildStructure.Parent> parents = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (JsonNode node : nodes) {
            String id = requiredText(node, "parent_id", "parents[].parent_id");
            if (!ids.add(id)) {
                throw invalid("Parent ID 重复");
            }
            String title = optionalText(node, "title");
            Integer level = optionalInteger(node, "level");
            String type = optionalText(node, "type");
            parents.add(new ParentChildStructure.Parent(id, title, level, type));
        }
        return parents;
    }

    private List<ParentChildStructure.Child> parseChildren(JsonNode nodes,
                                                            List<ParentChildStructure.Parent> parents) {
        Map<String, ParentChildStructure.Parent> parentsById = new HashMap<>();
        parents.forEach(parent -> parentsById.put(parent.parentId(), parent));
        Set<String> childIds = new HashSet<>();
        Set<Integer> documentOrders = new HashSet<>();
        List<ParentChildStructure.Child> children = new ArrayList<>();
        for (JsonNode node : nodes) {
            String childId = requiredText(node, "child_id", "children[].child_id");
            if (!childIds.add(childId)) {
                throw invalid("Child ID 重复");
            }
            String parentId = requiredText(node, "parent_id", "children[].parent_id");
            if (!parentsById.containsKey(parentId)) {
                throw invalid("Child.parent_id 未引用包内 Parent");
            }
            JsonNode orderNode = node.get("document_order");
            if (orderNode == null || !orderNode.isIntegralNumber() || !orderNode.canConvertToInt()
                    || orderNode.asInt() < 0
                    || !documentOrders.add(orderNode.asInt())) {
                throw invalid("Child.document_order 缺失、非法或重复");
            }
            String content = requiredText(node, "content", "children[].content");
            children.add(new ParentChildStructure.Child(childId, parentId, orderNode.asInt(), content,
                    optionalText(node, "type")));
        }
        if (children.isEmpty()) {
            throw invalid("parent_child.json 至少需要包含一个 Child");
        }
        children.sort(Comparator.comparingInt(ParentChildStructure.Child::documentOrder));
        return List.copyOf(children);
    }

    private void verifyFile(JsonNode manifest, String name, byte[] content) {
        JsonNode file = manifest.path("files").path(name);
        if (!file.isObject() || !file.path("size_bytes").isIntegralNumber()
                || !file.path("size_bytes").canConvertToLong()
                || file.path("size_bytes").asLong() != content.length) {
            throw invalid("manifest 文件长度与包内内容不一致: " + name);
        }
        String expectedHash = requiredText(file, "sha256", "manifest.files." + name + ".sha256");
        if (!expectedHash.equalsIgnoreCase(sha256(content))) {
            throw invalid("manifest 文件哈希与包内内容不一致: " + name);
        }
    }

    private void verifyManifestFiles(JsonNode manifest) {
        JsonNode files = manifest.path("files");
        if (!files.isObject()) {
            throw invalid("manifest.files 必须声明 document.pdf 与 parent_child.json");
        }
        Set<String> names = new HashSet<>();
        files.fieldNames().forEachRemaining(names::add);
        if (!names.equals(Set.of("document.pdf", "parent_child.json"))) {
            throw invalid("manifest.files 必须且只能声明 document.pdf 与 parent_child.json");
        }
    }

    private void verifyCount(JsonNode manifest, String field, int actual) {
        JsonNode count = manifest.get(field);
        if (count == null || !count.isIntegralNumber() || !count.canConvertToInt()
                || count.asInt() != actual) {
            throw invalid("manifest." + field + " 与 parent_child.json 内容不一致");
        }
    }

    private JsonNode requiredArray(JsonNode parent, String field) {
        JsonNode value = parent.get(field);
        if (value == null || !value.isArray()) {
            throw invalid("parent_child.json 缺少数组字段: " + field);
        }
        return value;
    }

    private String requiredText(JsonNode node, String field, String label) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual() || !StringUtils.hasText(value.asText())) {
            throw invalid("缺少有效字段: " + label);
        }
        return value.asText().trim();
    }

    private String requiredNestedText(JsonNode node, String... fields) {
        JsonNode current = node;
        StringBuilder label = new StringBuilder("parent_child.json");
        for (String field : fields) {
            current = current == null ? null : current.get(field);
            label.append('.').append(field);
        }
        if (current == null || !current.isTextual() || !StringUtils.hasText(current.asText())) {
            throw invalid("缺少有效字段: " + label);
        }
        return current.asText().trim();
    }

    private String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() && StringUtils.hasText(value.asText())
                ? value.asText().trim() : null;
    }

    private Integer optionalInteger(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.canConvertToInt() ? value.asInt() : null;
    }

    private String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", ex);
        }
    }

    private boolean startsWithPdfSignature(byte[] content) {
        return content.length >= 5 && content[0] == '%' && content[1] == 'P'
                && content[2] == 'D' && content[3] == 'F' && content[4] == '-';
    }

    private IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException(message);
    }
}
