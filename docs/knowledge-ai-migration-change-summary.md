# 知识 AI 服务迁移改动总结

> 记录范围：截至 2026-12-04，本工作区将 `enterprise-knowledge-ai-service-new` 的通用能力整合到 `enterprise-knowledge-ai-service` 的实施情况。本文描述代码和已执行的验证，不表示迁移已经全部完成或代码已经发布。

## 1. 目标与范围

本次采用“以现有服务为基础逐项整合”的方案，继续使用现有的 `com.zjl` 包结构、共享框架、MyBatis-Plus 和响应格式，保留原有知识库接口、会议工具与用户上下文中的项目权限。

明确排除依赖 Autophix 售后系统的投诉草稿、翻译、创建投诉及其专用依赖。迁移目标是通用知识处理和 AI 能力，不是用 `new` 服务整体替换现有服务。

设计和实施清单分别见 [整合设计](superpowers/specs/2026-12-03-knowledge-ai-integration-design.md) 与 [实施计划](superpowers/plans/2026-12-03-knowledge-ai-integration.md)。

## 2. 当前状态

| 能力 | 状态 | 说明 |
| --- | --- | --- |
| 异步上下文传递 | 已接入 | 向 Agent 工作线程传递用户和链路上下文，执行结束后恢复线程原有状态。 |
| 结构化 ZIP 导入、父子分块 | 已接入 | 已有解析、校验、导入和权限测试；真实对象存储完整端到端链路仍待验证。 |
| 分块持久化任务与失败重试 | 已接入，仍有限制 | 已验证常见并发认领和中断重试；持锁线程永久挂起时仍不能安全自动回收。 |
| 文档删除补偿 | 已接入 | 数据库删除与删除任务入库关联，外部存储和向量删除由任务执行及重试。 |
| 引用、证据预览、反馈 | 基础能力已接入 | 已支持编号、预览、权限终检、正文指纹和反馈；完整 Agent 证据及追踪体系仍待完善。 |
| 评估与候选审核 | 基础能力已接入 | 支持数据集、同步检索评估、样本明细、人工审核和发布；并非 `new` 全部评估治理功能。 |
| 影子对比 | 基础能力已接入 | 已支持现有生产集合与已准备候选集合的只读比较，不会切换生产路由。 |
| 生成路由 | 部分接入 | 已支持构建和登记独立候选快照供影子对比；持续同步、完整版本治理、生产切换及回滚尚未接入。 |
| 一致性治理 | 未完成 | 需继续完善长期挂起恢复、向量写入并发防护及一致性检查。 |

## 3. 文档导入与父子分块

### 3.1 结构化包导入

新增 `POST /api/kb/documents/upload-package`，使用 `multipart/form-data`，请求部分为 `meta` 和 `packageFile`。导入包根目录必须且只能包含：

- `manifest.json`：声明包信息、文件及完整性信息。
- `document.pdf`：文档原件，导入时校验 PDF 签名。
- `parent_child.json`：父子节点结构与来源标题等信息。

解析器会检查文件名、清单、文件完整性及父子节点关系等；ZIP 解压后的总大小限制为 100 MiB。解析在内存中完成，不将 ZIP 条目直接解压到服务器目录。应用还受现有 multipart 上传大小配置约束。

导入沿用当前文档和权限模型。发生数据库操作失败时，相关实现会尝试补偿清理已保存的对象；父子 JSON 用于后续分块重试，不依赖重新调用 MinerU。

关键代码：

- `parser/MineruDocumentPackageParser.java`、`ParentChildChunkAssembler.java`。
- `service/ParentChildImportService.java`、`service/impl/DocumentUploadServiceImpl.java`。
- `web/KbDocumentController.java`。

### 3.2 召回与上下文

子节点进入检索时会保留文档标题、父节点标题及正文相关信息。命中后，可按父节点扩展上下文；扩展前重新检查文档状态、用户权限、分块启用状态和敏感级别。元数据中的扩展字段在更新时会保留，降低敏感级别等字段被意外覆盖的风险。

项目权限继续使用现有 `ALL`、`DEPARTMENT`、`PROJECT`、`USER`、`ADMIN` 规则；权限判断以数据库中的文档和授权记录为准，向量结果不是最终授权依据。

## 4. 持久化任务、分块与删除

### 4.1 任务基础

新增 `kb_reliable_task`、`ReliableTaskMapper` 和 `ReliableTaskService`，提供任务创建、幂等键、条件认领、租约令牌、心跳、完成、失败和超时回收等基础操作。定时调度器负责扫描到期任务和恢复可重试任务。

可靠任务默认启用，可通过 `app.knowledge.reliable-task.enabled` 控制；默认扫描间隔由 `app.knowledge.reliable-task.poll-interval-ms` 控制，默认值为 30000 毫秒。旧版未实现安全租约的定时器默认不直接启用。

### 4.2 分块执行链

分块提交时，将文档状态变更和任务入库纳入事务。事务提交后监听器尝试派发，监听器未执行时由调度器扫描补偿。

新分块首先写入 `kb_chunk_staging` 与 `kb_chunk_staging_item`。任务记录准备阶段及是否需要向量同步；后续任务在锁定任务和文档后同步向量，再将暂存分块发布为当前分块、更新文档状态和完成任务。失败后旧数据库分块保留，任务可按状态重试。

文档设置和手工分块变更增加了文档行锁及 `RUNNING` 状态检查，减少编辑和重分块并发覆盖。分块扫描与执行线程隔离；执行池已满时任务留在数据库中，等待后续扫描。

**一致性边界：** Milvus 操作与 MySQL 提交不是一个分布式事务。向量写入后数据库发布失败时，旧数据库分块会保留，但向量侧可能暂时不完整，直到任务重试完成。当前任务持有数据库行锁执行部分外部工作；如果线程或外部调用永久挂起且连接仍持锁，`SKIP LOCKED` 不会强制解除该锁，不能将其视为已解决的挂起恢复。

### 4.3 删除与旧任务升级

文档删除时会持久化外部删除补偿任务，再由调度器处理对象存储与向量删除；失败任务按条件重试。S3 请求设置了有界调用时间，Milvus 每次 RPC 单独设置 deadline，但这些超时并不能覆盖全部线程或解析挂起情况。

删除任务由独立的有界线程池执行，外部调用卡住时不会占住租约恢复的定时扫描线程；线程池满后剩余任务留待下次扫描。此隔离不释放挂起线程已经持有的数据库锁，也不保证永久挂起的任务能自动回收。

旧版本遗留的 `RUNNING` 文档没有新任务记录时，不能在旧节点可能仍写入向量的情况下直接重跑。处理步骤见 [旧版分块任务升级处理](knowledge-ai-legacy-running-recovery.md)。

主要实现位于 `service/reliable/`、`scheduler/ReliableChunkScheduler.java`、`scheduler/ReliableDeletionScheduler.java`、`mapper/KbChunkStagingMapper.java` 和 `service/impl/DocumentChunkingServiceImpl.java`。

## 5. Agent 引用、反馈与异步上下文

### 5.1 引用与预览

`rag_qa` 命中内容获得本轮引用编号，例如 `E1`。助手消息保存来源标识及正文指纹；引用回答会在发送前检查是否引用了本轮有效编号。检索无来源、失败或回答引用虚构编号时，相关回答会使用无可靠依据提示。普通不涉及 RAG 的对话仍走原有对话流程。

`GET /api/kb/agent/messages/{messageId}/citations/{citationId}` 预览来源时，会检查：

1. 消息是助手消息，且当前用户拥有对应会话。
2. 引用编号属于该消息的服务端来源快照。
3. 当前文档仍存在、可检索且用户有权限访问。
4. 当前分块仍属于该文档、处于启用状态，敏感级别允许访问。
5. 当前正文指纹与回答引用时一致。

文档内容改变或权限撤销后，旧引用不再返回新内容。没有正文指纹的旧来源快照也不能通过该预览。会话历史不再直接返回 `rag_qa` 工具保存的来源正文；历史助手消息保留可用于预览的引用编号。

该校验主要确认编号和来源可追溯，不能证明回答的每一句事实都被证据充分支持；完整证据质量与 Agent 追踪体系仍未迁完。

### 5.2 反馈与 SSE

`POST /api/kb/agent/messages/{messageId}/feedback` 接受 `rating`（`good` / `bad`）和可选 `comment`，服务端检查消息角色和会话归属，并按用户、消息保存当前反馈。SSE 结束事件在消息保存成功时包含 `messageId`，便于反馈和引用预览。

涉及代码包括 `AgentLoop`、`AgentCitationService`、`CitationTrace`、`AgentFeedbackService` 和 `AgentSessionServiceImpl`。

### 5.3 上下文传递

新增 `ContextPropagatingTaskDecorator`，在 Agent 工作线程执行时传递并恢复用户上下文和链路标识，避免线程复用时遗留上一请求的上下文。项目 ID 继续参与现有权限判断。

## 6. 评估、候选审核与影子对比

### 6.1 数据集和评估

新增管理员接口，支持创建不可修改的版本化样本集、列出数据集、读取样本、执行检索评估和查询运行结果：

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST / GET | `/api/kb/agent/evaluations/datasets` | 创建或列出数据集。 |
| GET | `/api/kb/agent/evaluations/datasets/{id}` | 读取数据集样本。 |
| POST | `/api/kb/agent/evaluations/runs` | 执行一次同步检索评估。 |
| GET | `/api/kb/agent/evaluations/runs/{id}` | 读取已保存结果。 |

单个数据集最多 100 个样本，每个样本最多 20 个锚点；`topK` 范围为 1–10。评估调用现有 RAG 检索链路，返回 HitRate、Recall、MRR 和样本级命中/未命中/不可评估/失败信息。不符合权限、目标知识库或生命周期条件的样本不进入有效分母；检索失败的有效样本按未命中计入分母。

评估记录不保存检索正文，也不判断生成答案的语义正确性。当前运行是同步请求，尚未具备 `new` 中完整的异步评估与治理生命周期。

### 6.2 候选审核

支持管理员创建、列表、查看、批准或拒绝候选，并将已批准候选发布为不可修改的数据集。审核使用条件更新，发布时按固定顺序锁定候选；创建、审核和发布写入审计记录。也可从本人会话中的助手回答创建候选：审核人提供并确认问题，系统只使用回答实际引用、当前仍有权限访问且指纹有效的来源。

对应接口位于 `/api/kb/agent/evaluations/candidates` 和 `/api/kb/agent/evaluations/datasets/publish`；完整请求示例见 [检索评估说明](knowledge-retrieval-evaluation.md)。候选管理仍是本项目适配后的基础版本，不等同于 `new` 全部候选生命周期功能。

### 6.3 影子对比

`POST /api/kb/agent/generation-routes/shadow-comparisons` 接收知识库 ID、查询、`topK` 和候选集合名，分别对生产集合和候选集合进行检索，再经现有文档、分块及权限终检，保存两侧命中数量和重叠数量。比较不保存文档正文，不执行业务写工具，也不会改变生产路由；对比记录本身会写入数据库。

管理员可调用 `POST /api/kb/agent/generation-routes/candidates/build?knowledgeBaseId={id}`，为当前知识库创建独立候选集合，按当前检索模式重建向量并返回处理数量和失败文档 ID。构建为同步操作，最多处理 1000 个文档；不会写入或删除生产集合。候选集合也可由使用方预先建立，但结构、向量维度和当前检索配置必须兼容。

候选构建在创建集合前会持久化 `BUILDING` 记录，结束后更新为 `SHADOW_READY` 或 `FAILED`；管理员可查询本人最近的候选记录。进程中断时 `BUILDING` 记录和集合名可用于排查，但当前不会自动恢复或清理。

候选构建期间文档仍可发生变化，`complete` 仅表示本次未记录构建失败，`productionReady` 固定为 `false`；该结果不能证明候选集合持续同步，更不能作为安全切换依据。当前尚无增量同步、生产切换或回滚，不能将影子对比当作这些功能已经完成。

构建时固定检索模式，版本登记、集合创建和分块写入使用同一模式，避免配置刷新导致集合类型与登记不一致。可通过 `POST /api/kb/agent/generation-routes/candidates/{id}/shadow-comparisons` 按候选版本发起对比，服务端校验版本归属、状态及当前检索模式。

## 7. Milvus 和运行环境修复

- Milvus SDK 返回 JSON 元数据为 `JsonObject` 时，原实现只接受 `Map`，会丢失 `doc_id`，随后结果被权限链过滤。现已兼容 `JsonObject` 并保留整数类型。
- 混合检索的集合同时含稠密和稀疏向量字段；现明确为两路请求指定 `dense_vector` 和 `sparse_vector`，避免 Milvus 因多个向量字段而拒绝检索。
- Milvus SDK 的客户端级 deadline 会从客户端创建时开始计时；现改为每次 RPC 单独计时，避免服务运行超过期限后所有请求持续超时。
- 为 ARM64 macOS 增加对应 Netty DNS 原生依赖配置，解决本机 ARM Java 加载 x86_64 DNS 原生库失败的问题；需在 IDEA 重新加载 Maven 后重启服务。
- 评估 Mapper 包已加入应用扫描，Agent 和可靠分块执行使用各自指定的执行器。

## 8. 数据库变更和本机执行情况

完整建表定义位于 `resouces/enterprise_knowledge_workspace.sql`。本次增量脚本均位于 `resouces/migrations/`，应用启动不会自动执行 schema。

| 脚本 | 作用 |
| --- | --- |
| `2026-12-03-kb-document-metadata.sql` | 为文档补充 `metadata`、`filter_tags`。 |
| `2026-12-03-kb-reliable-task.sql` | 可靠任务表及分块暂存表。 |
| `2026-12-03-kb-agent-citations.sql` | 助手消息 `source_cards` 字段。 |
| `2026-12-03-kb-agent-feedback.sql` | 助手回答反馈表。 |
| `2026-12-03-kb-retrieval-evaluation.sql` | 评估数据集和运行记录表。 |
| `2026-12-03-kb-evaluation-candidates.sql` | 评估候选和审核审计表。 |
| `2026-12-03-kb-shadow-comparison.sql` | 影子对比记录表。 |
| `2026-12-04-kb-candidate-generation.sql` | 候选版本构建状态与集合登记表。 |

本会话曾只读核对本机 `enterprise_knowledge_ai`：文档元数据字段、`source_cards` 和可靠任务表已存在；随后创建了当时缺失的反馈、分块暂存、评估、影子对比及候选版本登记表。核对时无没有可靠任务记录的旧版 `RUNNING` 文档。此状态仅适用于当时核对的本机数据库，不能推断其他环境已迁移。

迁移前应核对目标库实际结构。尤其 `kb-agent-citations.sql` 使用普通 `ALTER TABLE ... ADD COLUMN`，字段已存在时不能直接重复执行；不要把完整初始化 SQL 当作增量脚本在现有业务库执行。

## 9. 验证记录

最近一次知识服务完整 Maven 测试：178 项，失败 0 项，跳过 5 项。常规命令为：

```bash
mvn -o -q -pl enterprise-knowledge-ai-service -am test
```

已另外在本机隔离 MySQL 与临时 Milvus 集合中执行的集成验证包括：

- 可靠任务竞争认领、错误租约、数据库事务回滚和暂存发布。
- 向量同步后数据库发布失败，再从已提交的暂存阶段重试。
- 评估候选并发审核，以及发布失败时数据集与审计记录回滚。
- 候选构建记录在调用方事务回滚后仍可追踪，并验证用户隔离与条件状态更新。
- 生产/候选临时集合的只读影子对比，以及新候选快照的构建和检索；覆盖普通向量和混合检索，以及无权限访问过滤。

影子对比集成测试使用模拟 embedding 和测试数据；它不是对真实模型、生产候选索引或真实对象存储的完整验证。测试创建的临时 Milvus 集合会在测试中清理；本机会话中建立过隔离测试数据库。

## 10. 尚未完成与使用限制

1. **生产生成路由**：候选快照和基础构建状态可供只读比较，但尚未实现增量同步、完整版本状态、生产切换、审计关联及回滚。
2. **永久挂起恢复**：仍需解决持锁外部调用永久挂起的回收，以及旧执行者在租约失效后可能继续写入向量时的隔离；不能只靠超时后重新派发。
3. **跨系统一致性**：需继续验证并完善数据库与 Milvus 发布、失败补偿和一致性检查，尤其是网络分区或向量写入结果不确定的情况。
4. **完整证据和评估治理**：仍缺少 `new` 中全部 Agent 追踪、证据治理、候选生命周期和答案质量评估能力。
5. **端到端验证**：结构化包经真实对象存储、真实 embedding、MySQL 和 Milvus 的完整链路尚未完成；此前 DeepSeek 返回过 402，账户余额和当前 API Key 的实际状态未在本次工作中核实。
6. **部署状态**：工作区仍有未提交改动和未跟踪文件；本次未创建提交、合并或部署。重启服务前应核对实际代码、配置及目标环境迁移状态。
