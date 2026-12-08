# 实验报告写作映射与答辩高频问答速查指南

> 本文档用于协助快速完善课程作业 Word 报告（`202601-JavaPD-课程作业-学号-姓名.docx`）并高效准备 **40 分现场答辩演示**。

---

## 一、实验报告核心章节写作映射

| 报告建议章节 | 对应本项目核心模块与源码路径 | 重点可写内容与亮点 |
|---|---|---|
| **1. 需求分析与系统设计** | `docs/PROJECT_PLAN.md` | 类 Muse 双栏交互架构；精简双模块后端（`common-api` + `assistant-service`）；6 张 MySQL 关系表 + JSON 字段设计 |
| **2. 大模型通信与 LangChain4j 集成** | `LlmClientFactory.java`、`PromptTemplates.java`、`ChatOrchestratorService.java` | 通过 `langchain4j-open-ai`（1.0.0 GA）统一对接阿里云百炼专属节点（`qwen3.7-plus`）与 DeepSeek 自动回退；针对 Qwen3 混合推理模型实现自定义 `HttpClientBuilder` 注入 `enable_thinking: false`，将 JSON 响应从 90s+ 优化至 2~5s |
| **3. 课程资料 I/O 与 Java 规则校验** | `CourseMaterialLoader.java`、`PlanValidator.java`、`CourseMaterialSearchTool.java` | Java 字符缓冲流（`Files.newBufferedReader` + `try-with-resources`）解析 13 章大纲；自适应双模式（小文档全量注入 + 大文档纯 Java BM25 检索 `@Tool`）；`PlanValidator` 严控每日时长上限与资料出处防幻觉，失败自动带错误明细触发大模型修正重试 |
| **4. 多轮对话与数据库持久化** | `PersistentChatMemoryStore.java`、`sql/init.sql`、`StudyPlanMapper`、`StudyTaskMapper` | 实现 LangChain4j `ChatMemoryStore` 接口将对话记忆持久化至 MySQL `chat_session.memory_json`；通过 MyBatis-Plus 3.5.5（底层基于标准 JDBC `Connection`/`PreparedStatement`/`ResultSet` 与 Spring `@Transactional` 事务管理）实现计划与任务重启恢复 |
| **5. 确认门禁与本地日程 Tool Calling** | `LocalScheduleTool.java`、`LocalScheduleFileManager.java` | 未确认计划仅存 `plan_draft(DRAFT)`；确认后签发一次性 UUID `confirmToken` 交由 `@Tool` 内部三次门禁强校验（状态 + 令牌 + 校验标记），再事务落库并写入 `schedule.txt` |
| **6. 逾期巡检与脱敏审计日志** | `OverdueStartupRunner.java`、`AuditLogService.java` | `ApplicationRunner` 启动扫描 `task_date < today && status != DONE` 打印控制台提醒；线程安全 `synchronized` 写入 `.txt` 日志并内置正则脱敏过滤器屏蔽 `sk-*`、`Bearer *` |
| **7. 三大特色功能** | `RescheduleService.java`、`IcsExportService.java`、`DashboardAndFocusService.java` | ① 智能逾期重排（Diff 对比 + 二次确认门禁）；② 纯 Java RFC 5545 `.ics` 日历导出；③ 13 章覆盖率仪表盘 + 单任务专注计时器 |
| **8. 测试与验收** | `docs/TEST_CASES_RECORD.md`、`MandatoryCasesIntegrationTest.java` | JUnit 5 全量 5/5 测试通过记录、三大必测案例实测结果、重启恢复与审计日志样例 |

---

## 二、答辩高频技术 Q&A（40 分现场演示速查）

### Q1：你们使用了 MyBatis-Plus，它和课堂上学的 JDBC 是什么关系？
- **回答要点**：MyBatis-Plus 底层完全基于 **JDBC**（`DataSource` -> `Connection` -> `PreparedStatement` -> `ResultSet`）。它帮我们封装了连接池管理（HikariCP）、防 SQL 注入的参数预编译（`PreparedStatement`）以及结果集到 Java 实体的自动驼峰映射；在涉及多表写入（如确认计划时同时归档旧计划、插入 `study_plan` 与批量插入 `study_task`）时，我们通过 Spring `@Transactional(rollbackFor = Exception.class)` 控制 JDBC 事务的原子提交与异常回滚，保证数据库与本地日程状态一致。

### Q2：如何保证大模型生成的计划不会“胡编知识点”或“超过每日 45 分钟上限”？
- **回答要点**：我们不盲信大模型输出，而是在 Java 侧编写了严格的 **`PlanValidator`**：
  1. 解析并汇总每一天的 `estimatedMinutes`，工作日严格校验 `<= weekdayLimitMin`（45 分钟），周末校验 `<= weekendLimitMin`；
  2. 将每条任务的 `sourceChapter` 与 `CourseMaterialLoader` 解析出的真实 13 章标题比对，并对 `sourceDetail` 做关键词原文命中核验；
  3. 实测中大模型首次生成曾将某工作日排了 90 分钟，`PlanValidator` 自动拦截并将具体错误原因回传大模型触发自修复重试（最多 2 次），最终 100% 通过校验。

### Q3：如何保证“用户未确认前绝不写入本地 `schedule.txt`”？如果大模型擅自调用 Tool 怎么办？
- **回答要点**：我们采用 **数据库状态隔离 + 工具内部三重门禁**：
  1. 未确认的计划只存在于 `plan_draft` 表（`confirmation_status = 'DRAFT'`），与正式表 `study_plan`/`study_task` 物理隔离；
  2. 只有用户显式点击确认后，服务端才将草稿置为 `CONFIRMED` 并签发一次性 UUID `confirmToken`；
  3. `LocalScheduleTool.writeScheduleToLocalFile(draftId, confirmToken)` 内部第一件事就是查库断言 `confirmation_status == CONFIRMED` 且 `confirmToken` 匹配且 `validation_passed == 1`，否则直接抛出 `IllegalStateException` 拒绝执行并记录 `SCHEDULE_WRITE_DENIED` 审计日志（我们在 JUnit 5 中专门写了反向测试用例验证）。

### Q4：如果以后课程资料很大（比如几百页 PDF/TXT），全量放进 Prompt 超长了怎么办？
- **回答要点**：我们在 `CourseMaterialLoader` 中实现了 **自适应双模式**：
  - 当文档字符数 `<= 12,000`（如默认 1,800 字复习大纲）时，采用小文档全量结构化注入，确保 13 章无遗漏；
  - 当文档字符数 `> 12,000` 时，自动切换为大文档模式：仅向提示词注入章节目录（TOC），并挂载纯 Java 实现的 **`CourseMaterialSearchTool`（BM25 中英文混合分词倒排检索 `@Tool`）**，由大模型按需检索章节原文，零外部向量数据库依赖。

### Q5：你们如何防止 API Key 泄露到代码、日志或 Git 仓库中？
- **回答要点**：三道防线：
  1. `application.yml` 中全部敏感项均通过 `${LLM_API_KEY:}` 等环境变量占位符注入，本地仅存放在 `.gitignore` 严格忽略的 `.env` 文件中；
  2. `AuditLogService` 在落盘前通过正则过滤 `sk-[A-Za-z0-9._-]+`、`Bearer ...`、`api_key=`、`password=`，自动替换为 `[REDACTED]`；
  3. `GlobalExceptionHandler` 对未知异常统一返回脱敏友好提示，绝不将底层异常信息直接透出给前端。

### Q6：接入阿里云百炼 `qwen3.7-plus` 时遇到了什么工程难题？如何解决的？
- **回答要点**：`qwen3.7-plus` 是混合推理模型，默认开启隐式长思考链（`reasoning_content`），导致生成完整 13 章 JSON 计划时耗时超过 90 秒触发超时。我们升级至 **LangChain4j 1.0.0 GA** 并实现轻量自定义 `HttpClientBuilder`，在 `/chat/completions` 请求体中为 `qwen3*` 模型自动注入 `"enable_thinking": false`，将单次响应时间从 90 秒以上优化至 **2~5 秒**，同时保留了 DeepSeek 跨平台自动回退机制。
