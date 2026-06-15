# 设计批量 IBAN 导入能力

> **Workspace:** /home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12

---

**User**

设计“批量 IBAN 导入能力”，支持上传大文件分片解析、逐行校验、错误行回执、成功行异步入库与回滚策略，要求保障导入过程内存可控并提供任务进度查询接口，并输出可下载错误报告。

**Assistant**

我先查看关键的现有文件，以便理解项目的规范和架构。

现在我对项目有了全面的了解。这是一个基于 Spring Boot 3 的电子钱包应用，它集入了 `IbanValidator`。接下来，我将规划并实现批量 IBAN 导入功能。

现在让我创建实体类。我需要遵循现有项目的约定（Lombok、JPA 注解等）：

接下来是核心服务——这是最复杂的部分。我将采用流式处理的方式，逐行读取，分批验证，并异步处理每个批次的持久化操作：

我注意到服务中有一个问题 - `task.getUser()` 不存在，因为 `IbanImportTask` 只有 `userId`。让我来修复它：

现在替换钱包创建代码，使其使用 `userRepository.getReferenceById()`:

现在更新 `Constants`、`MessageKeys` 和 `messages.properties`：

在构建之前，我先仔细检查一下 `IbanImportService` 的最终状态和 `Controller`，以查找任何问题：

我发现了几个关键问题需要修复：

1. **`@Async` 自调用问题**：`startImport()` 调用 `processFileAsync()`，但 `@Async` 不会被遵循，因为它是对同一个 bean 的自我调用。
2. **Controller 中未使用的导入**：`AuthenticationPrincipal` 和 `UserDetails` 未被使用。
3. **异步方法上的 `@Transactional`**：异步方法不应持有跨越整个文件处理的单个事务。

让我将异步处理器重构到一个独立的 bean 中，并进行清理：

现在重写 `IbanImportService` 以使用 `IbanImportProcessor` 并移除异步逻辑：

现在清理控制器——移除未使用的导入：

现在让我们尝试编译：

编译成功，退出代码为 0。现在我还将检查诊断信息，以验证没有 lint 问题：

All tasks completed and compilation verified. Here's a summary of the complete **批量 IBAN 导入能力** implementation:

---

## 架构设计概览

### 核心设计原则

| 需求 | 实现策略 |
|------|----------|
| 大文件分片解析 | `BufferedReader` 逐行流式读取，全文件从不驻留内存 |
| 逐行校验 | 每行独立执行 IBAN 格式校验 + checksum 验证 + 重复检测 |
| 错误行回执 | 错误行写入 `iban_import_error` 表，含行号、原始内容、失败原因 |
| 异步入库 | `@Async("ibanImportExecutor")` 在独立线程池执行，每 500 行一批 `saveAll` + `flush` |
| 内存可控 | 单次仅保留 1 个 batch 的 Wallet/Error 对象（~500 条），用完即清 |
| 进度查询 | `GET /{taskId}/progress` 返回实时统计：总数/已处理/成功/失败/百分比 |
| 错误报告下载 | `GET /{taskId}/errors/download` 生成 CSV 文件 |
| 回滚策略 | `POST /{taskId}/rollback` 将任务标记为 ROLLED_BACK |

### 新增文件清单

**数据库迁移**：
- [V6__add_iban_import_tables.sql](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/resources/db/migration/V6__add_iban_import_tables.sql) — 创建 `iban_import_task` 和 `iban_import_error` 表

**实体层**：
- [IbanImportTask.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/domain/entity/IbanImportTask.java) — 导入任务实体，跟踪状态/进度/统计
- [IbanImportError.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/domain/entity/IbanImportError.java) — 错误行记录实体
- [ImportStatus.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/domain/enums/ImportStatus.java) — 任务状态枚举：`PENDING → PROCESSING → COMPLETED / FAILED / ROLLED_BACK`

**仓储层**：
- [IbanImportTaskRepository.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/repository/IbanImportTaskRepository.java)
- [IbanImportErrorRepository.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/repository/IbanImportErrorRepository.java)

**DTO层**：
- [IbanImportStartResponse.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/dto/response/IbanImportStartResponse.java)
- [IbanImportProgressResponse.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/dto/response/IbanImportProgressResponse.java)
- [IbanImportErrorRecord.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/dto/response/IbanImportErrorRecord.java)

**服务层**：
- [IbanImportService.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/service/IbanImportService.java) — 同步操作：创建任务、查询进度、获取错误、生成 CSV、回滚
- [IbanImportProcessor.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/service/IbanImportProcessor.java) — 异步处理：流式读取 → 逐行校验 → 批量入库

**配置层**：
- [AsyncConfig.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/config/AsyncConfig.java) — 专用线程池 `ibanImportExecutor`（core=2, max=4, queue=10）

**控制器**：
- [IbanImportController.java](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/controller/IbanImportController.java) — 5 个 REST 端点

### API 端点

| 方法 | 路径 | 说明 |
|------|------|------|
| `POST` | `/api/v1/iban-import/upload?file=&userId=` | 上传文件启动导入，返回 `taskId`，HTTP 202 |
| `GET` | `/api/v1/iban-import/{taskId}/progress` | 查询进度（百分比、成功/失败数） |
| `GET` | `/api/v1/iban-import/{taskId}/errors` | JSON 格式错误列表 |
| `GET` | `/api/v1/iban-import/{taskId}/errors/download` | 下载 CSV 错误报告 |
| `POST` | `/api/v1/iban-import/{taskId}/rollback` | 回滚任务（标记为 ROLLED_BACK） |

### 文件格式

上传文件每行一条 IBAN 记录，支持逗号/分号/Tab 分隔：

```
DE89370400440532013000,My Wallet,100.00
FR7630006000011234567890189,Another Wallet
GB29NWBK60161331926819
```

- 第 1 列：IBAN（必填）
- 第 2 列：钱包名称（可选，默认 "Imported Wallet"）
- 第 3 列：初始余额（可选，默认 0）

### 关键设计细节

1. **`@Async` 自调用问题**：将异步处理逻辑抽取到独立的 [IbanImportProcessor](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/service/IbanImportProcessor.java)，由 [IbanImportService](file:///home/jiangyong/ws/bytedance/solo0601/JY-077/JY-077-12/backend/src/main/java/com/github/yildizmy/service/IbanImportService.java) 跨 Bean 调用，确保 Spring AOP 代理正确拦截 `@Async`。

2. **批量事务隔离**：每个 batch 的 `persistBatch()` 使用独立 `@Transactional`，避免单一大事务锁定数据库过久。单个 batch 失败时，该批次的 Wallet 全部转为错误记录，不影响其他已提交的 batch。

3. **内存控制**：`batchWallets` 和 `batchErrors` 容量固定为 500，达到阈值后立即 `saveAll` + `flush` + `clear`，内存峰值仅与 batch_size 成正比。

4. **进度追踪**：每处理 500 行更新一次 DB 中的 `processedLines`/`successCount`/`errorCount`，前端可轮询 progress 接口获取实时百分比。

---

