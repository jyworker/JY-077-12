---
name: spring-batch-file-import
description: 在 Spring Boot 应用中实现大文件批量导入的完整模式：流式读取、分批校验与持久化、异步处理、进度追踪、错误收集与报告下载、回滚策略。包含常见的 Spring 代理陷阱规避。
source: auto-skill
extracted_at: '2026-06-15T12:05:54.328Z'
---

# Spring Boot 大文件批量导入模式

在 Spring Boot 项目中实现大文件批量导入功能的标准流程和常见陷阱。

## 架构分层

一个完整的批量导入功能需要以下组件：

1. **数据库迁移** (Flyway)：创建任务表和错误记录表
2. **实体层**：IbanImportTask（任务状态/进度）+ IbanImportError（错误行记录）
3. **枚举**：任务状态枚举 (PENDING → PROCESSING → COMPLETED / FAILED / ROLLED_BACK)
4. **DTO**：请求/响应 record，用于 API 层数据传输
5. **Repository**：JPA 仓储接口
6. **Service**：同步操作（创建任务、查询进度、生成报告、回滚）
7. **Processor**：异步批处理核心逻辑（独立 Bean）
8. **Controller**：REST 端点（上传/进度/错误列表/下载报告/回滚）
9. **Config**：异步线程池配置

## 核心设计要点

### 1. 流式读取（内存可控）

使用 `BufferedReader` 逐行读取，全文件从不驻留内存：

```java
try (BufferedReader reader = new BufferedReader(
        new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
    String line;
    while ((line = reader.readLine()) != null) {
        // 逐行处理
    }
}
```

### 2. 分批持久化

单次仅保留一个 batch 的对象（如 500 条），达到阈值后 `saveAll` + `flush` + `clear`：

```java
if (batchWallets.size() >= BATCH_SIZE) {
    persistBatch(batchWallets, batchErrors);
    batchWallets.clear();
    batchErrors.clear();
}
```

### 3. 进度追踪

在数据库中维护进度字段（totalLines、processedLines、successCount、errorCount），每处理一个 batch 更新一次，前端轮询 progress 接口获取实时百分比。

### 4. 错误收集

逐行校验失败时，将行号、原始内容、失败原因写入错误记录表，不阻断后续行的处理。最终提供 JSON 接口和 CSV 下载两种访问方式。

## 关键陷阱：Spring 代理问题

### 陷阱 1：@Async 自调用

Spring AOP 通过代理拦截 `@Async`，同类方法间调用会绕过代理，导致异步不生效。

**错误写法**（自调用，@Async 失效）：
```java
@Service
public class MyService {
    @Async
    public void asyncMethod() { ... }

    public void syncMethod() {
        asyncMethod(); // 绕过代理，异步不生效！
    }
}
```

**正确写法**（跨 Bean 调用）：
```java
@Service
public class MyService {
    private final MyProcessor processor;
    public void syncMethod() {
        processor.asyncMethod(); // 通过代理 Bean 调用，异步生效
    }
}

@Component
public class MyProcessor {
    @Async
    public void asyncMethod() { ... }
}
```

### 陷阱 2：@Transactional 自调用

同样的问题也出现在 `@Transactional` 上。如果 `@Async` 方法内部调用同类的 `@Transactional` 方法，事务注解也会失效。

**正确做法**：将事务方法放在 Service 层（非 Async 的 Bean），由 Processor 异步方法调用 Service 层的事务方法。

```java
// Processor（异步，无事务注解）
@Component
public class ImportProcessor {
    private final ImportService service; // 通过 Service 调用，保证事务代理生效
    
    @Async
    public void processFile(Long taskId, MultipartFile file) {
        // ...
        service.persistBatch(batch); // 跨 Bean 调用，事务生效
    }
}

// Service（事务方法）
@Service
public class ImportService {
    @Transactional
    public void persistBatch(List<Wallet> batch) { ... }
}
```

### 陷阱 3：同一 @Transactional 方法内部分批

不要在同一个 `@Transactional` 方法中处理整个文件的所有批次，否则：
- 长事务锁定数据库
- 任何一行失败导致整个文件回滚

应该每个 batch 使用独立的 `@Transactional` 方法。

## 回滚策略实现

回滚不能只标记状态，必须实际删除已导入的数据：

```java
@Transactional
public void rollbackImport(Long taskId) {
    IbanImportTask task = taskRepository.findById(taskId).orElseThrow();
    if (ImportStatus.COMPLETED.name().equals(task.getStatus())) {
        // 关键：删除已导入的数据
        walletRepository.deleteByTaskId(taskId); // 或通过 userId 过滤
        errorRepository.deleteByTaskId(taskId);
        task.setStatus(ImportStatus.ROLLED_BACK.name());
        task.setFinishedAt(LocalDateTime.now());
        taskRepository.save(task);
    }
}
```

## 项目规范适配要点

实现批量导入时，必须遵循项目已有的编码规范：

1. **i18n 消息**：所有用户可见的文本和异常消息必须通过 `MessageSourceConfig.getMessage(MessageKeys.XXX)` 获取，不得硬编码字符串
2. **实体规范**：使用 `@EqualsAndHashCode`、统一的 `@SequenceGenerator` 命名、枚举类型（非 String）存状态
3. **异常处理**：使用项目自定义异常类（如 `NoSuchElementFoundException`），不使用 `IllegalArgumentException`
4. **Service 规范**：`@Slf4j` + `@RequiredArgsConstructor`，只读方法标 `@Transactional(readOnly = true)`
5. **文件大小校验**：在业务代码中显式检查（不只依赖 Spring 的 `max-file-size`），因为 Spring 的异常是 HTTP 级别的，不是业务友好的错误响应

## API 设计模式

| 方法 | 路径 | 说明 | 状态码 |
|------|------|------|--------|
| POST | `/{resource}/upload` | 上传文件启动导入 | 202 Accepted |
| GET | `/{resource}/{taskId}/progress` | 查询进度 | 200 |
| GET | `/{resource}/{taskId}/errors` | JSON 格式错误列表 | 200 |
| GET | `/{resource}/{taskId}/errors/download` | 下载 CSV 报告 | 200 |
| POST | `/{resource}/{taskId}/rollback` | 回滚任务 | 200 |
