package com.zjl.knowledge.parser;

/**
 * MinerU 父子分块导入包
 *
 * 保存通过完整性校验的 PDF、结构 JSON 与可跨文档分块领域传递的结构 DTO
 *
 * @author yhs
 * @date 2026-09-21
 */
public record ParentChildPackage(
        String packageId,
        String sourceDocumentTitle,
        byte[] pdfBytes,
        byte[] parentChildJsonBytes,
        ParentChildStructure structure) {
}
