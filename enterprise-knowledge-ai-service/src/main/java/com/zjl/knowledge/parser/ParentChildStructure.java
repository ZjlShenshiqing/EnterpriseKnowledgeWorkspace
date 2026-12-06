package com.zjl.knowledge.parser;

import java.util.List;

/**
 * MinerU 文档结构模型
 *
 * 在文档解析与分块领域之间传递已验证的节点关系和原始内容
 *
 * @author yhs
 * @date 2026-09-21
 */
public record ParentChildStructure(List<Parent> parents, List<Child> children) {

    /**
     * 创建不可变的节点列表快照
     *
     * @param parents Parent 节点列表
     * @param children Child 节点列表
     */
    public ParentChildStructure {
        parents = parents == null ? List.of() : List.copyOf(parents);
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * Parent 节点
     *
     * @param parentId JSON 中的 Parent 标识
     * @param title Parent 标题
     * @param level JSON 中的节点层级
     * @param type JSON 中的节点类型
     * @author yhs
     * @date 2026-09-21
     */
    public record Parent(String parentId, String title, Integer level, String type) {
    }

    /**
     * Child 检索节点
     *
     * @param childId JSON 中的 Child 标识
     * @param parentId JSON 中直接声明的 Parent 标识
     * @param documentOrder JSON 中的原始文档顺序
     * @param content Child 原始正文
     * @param type JSON 中的节点类型
     * @author yhs
     * @date 2026-09-21
     */
    public record Child(String childId, String parentId, int documentOrder, String content, String type) {
    }
}
