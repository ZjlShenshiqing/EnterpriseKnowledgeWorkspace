package com.zjl.knowledge.parser;

import com.zjl.knowledge.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** 从结构对象准备父子分块。 */
@Component
@RequiredArgsConstructor
public class ParentChildChunkPreparation {
    private static final int MAX_BYTES = 100 * 1024 * 1024;
    private final FileStorageService storage;
    private final MineruDocumentPackageParser parser;
    private final ParentChildChunkAssembler assembler;

    /** 加载并校验结构，然后按文档顺序组装可检索分块。 */
    public List<ParentChildChunkAssembler.PreparedChild> prepare(String path, String title) throws IOException {
        try (InputStream input = storage.read(path)) {
            byte[] content = input.readNBytes(MAX_BYTES + 1);
            if (content.length > MAX_BYTES) {
                throw new IllegalArgumentException("结构文件超过允许大小");
            }
            return assembler.prepare(parser.parseStructure(content), title);
        }
    }
}
