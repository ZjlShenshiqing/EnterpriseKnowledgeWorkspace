package com.zjl.knowledge.service;

import com.zjl.common.enums.ErrorCode;
import com.zjl.common.exception.BizException;
import com.zjl.knowledge.agent.mcp.tool.SimpleMultipartFile;
import com.zjl.knowledge.dto.KbDocumentUploadRequest;
import com.zjl.knowledge.parser.MineruDocumentPackageParser;
import com.zjl.knowledge.parser.ParentChildPackage;
import com.zjl.knowledge.web.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

/** 校验结构化文档包并交给现有上传流程。 */
@Service
@RequiredArgsConstructor
public class ParentChildImportService {
    private final MineruDocumentPackageParser parser;
    private final DocumentUploadService uploads;

    /** 导入包含 PDF 和父子分块的文档包。 */
    public Long importPackage(UserContext user, KbDocumentUploadRequest meta, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "结构化文档包不能为空");
        }
        try (InputStream input = file.getInputStream()) {
            ParentChildPackage pack = parser.parse(input);
            String name = StringUtils.hasText(file.getOriginalFilename())
                    ? file.getOriginalFilename().replaceFirst("(?i)\\.zip$", ".pdf") : "document.pdf";
            return uploads.uploadParentChild(user, meta,
                    new SimpleMultipartFile(name, "application/pdf", pack.pdfBytes()), pack);
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, ex.getMessage());
        } catch (IOException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "读取结构化文档包失败");
        }
    }
}
