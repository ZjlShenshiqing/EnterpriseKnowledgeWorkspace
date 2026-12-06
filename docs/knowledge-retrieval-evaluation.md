# 检索评估

仅管理员可使用 `/api/kb/agent/evaluations`。上线前手动执行 `resouces/migrations/2026-12-03-kb-retrieval-evaluation.sql`。

创建不可修改的版本化数据集：

```http
POST /api/kb/agent/evaluations/datasets
Content-Type: application/json

{"version":"v1","name":"报销查询","samples":[{"question":"报销需要什么？","anchors":[{"documentId":123,"evidence":"发票原件"}]}]}
```

接口返回数据集 ID。单次最多 100 个样本，每个样本最多 20 个锚点。
通过 `GET /api/kb/agent/evaluations/datasets` 查看最近 100 个版本，通过 `GET /api/kb/agent/evaluations/datasets/{id}` 读取样本。

人工审核流程还需执行 `resouces/migrations/2026-12-03-kb-evaluation-candidates.sql`：用 `POST /candidates` 提交样本，通过 `GET /candidates` 和 `GET /candidates/{id}` 查看候选，`POST /candidates/{id}/review` 提交 `{"decision":"APPROVED","reason":"审核说明"}` 或 `REJECTED`，最后用 `POST /datasets/publish` 提交 `{"version":"v2","name":"已审核样本","candidateIds":[123]}`。上述路径均以 `/api/kb/agent/evaluations` 为前缀；发布只接受已批准的候选。

也可通过 `POST /api/kb/agent/evaluations/candidates/from-message` 提交 `{"messageId":123,"question":"审核人确认的问题"}`，从本人会话中助手回答使用的引用创建候选。系统会复核当前文档权限、分块状态和正文指纹；问题由审核人确认，并非自动推断原始问题。

运行评估：

```http
POST /api/kb/agent/evaluations/runs
Content-Type: application/json

{"datasetId":123,"kbId":456,"topK":5}
```

返回运行 ID、`hitRate`、`recall`、`mrr` 和样本级命中统计。通过 `GET /api/kb/agent/evaluations/runs/{id}` 可再次读取结果。调用同步执行真实检索；不可访问、不属于目标知识库或不可用的锚点所在样本不计入分母，检索失败的有效样本以未命中计入分母。结果不包含文档正文，也不评估生成答案的质量。

管理员可以用 `POST /api/kb/agent/generation-routes/shadow-comparisons` 提交 `{"knowledgeBaseId":456,"query":"问题","topK":5,"candidateCollection":"candidate_v2"}`，对当前生产检索与预先准备好的候选 Milvus 集合执行只读比较。返回两侧文档数量、重叠数量和对比 ID；通过 `GET /api/kb/agent/generation-routes/shadow-comparisons/{id}` 可读取本人记录。比较会重新检查文档权限，不会切换生产集合；候选集合必须已经建立并索引好。

也可以通过 `POST /api/kb/agent/generation-routes/candidates/build?knowledgeBaseId=456` 同步构建新的候选集合。服务会为该知识库中最多 1000 个成功且启用的文档创建独立集合，并返回候选 ID、集合名、已索引数量、跳过数量及失败文档 ID；构建会消耗 embedding 和 Milvus 资源。需要先执行 `resouces/migrations/2026-12-04-kb-candidate-generation.sql`。

构建开始前会持久化 `BUILDING` 记录，完成后记录 `SHADOW_READY` 或 `FAILED`；管理员可通过 `GET /api/kb/agent/generation-routes/candidates` 查看本人最近的候选版本，进程中断时的 `BUILDING` 记录需要人工排查。构建期间业务文档仍可能变化，因此 `complete` 仅表示本次没有记录构建失败；`productionReady` 固定为 `false`，`SHADOW_READY` 仅表示可供影子检索，均不能作为生产切换依据。

对已登记且状态为 `SHADOW_READY` 的版本，可以使用 `POST /api/kb/agent/generation-routes/candidates/{id}/shadow-comparisons`，请求体为 `{"query":"问题","topK":5}`。服务端读取候选版本对应的知识库和集合，仅允许创建者访问；如果当前检索模式与构建时不同，则拒绝比较。
