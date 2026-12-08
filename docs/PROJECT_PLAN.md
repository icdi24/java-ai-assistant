# 基于 LangChain4j 的个人 AI 任务助理 —— 完整规划与执行文档

> **课程名称**：Java 程序设计（202601-JavaPD 期末大作业）
> **截止时间**：2026 年 12 月 31 日（周四）21:59
> **模板基线**：`D:\MyDairy`（`develop` 分支 `31cc5d8`，已核对与 Gitee 远端 `origin/develop` 完全一致）
> **文档状态**：需求对齐与总体规划版（待确认后分阶段执行）

---

## 一、项目定位与核心目标

本项目以「Java 期末考试复习」为演示场景，受 Muse 启发，基于 **Java 21 + Spring Boot 3.2.5 + LangChain4j + MySQL + React 18** 构建一套 **个人 AI 任务助理**。

### 1.1 评分维度与对应落地策略

| 评分项 | 分值/占比 | 作业核心要求 | 本项目落地策略 |
|---|---|---|---|
| **大模型与网络通信** | 代码 20% | LangChain4j 接入大模型 API；结构化提取目标与可用时间；Java 校验；缺失信息追问 | `langchain4j-open-ai` 统一对接 **阿里云百炼专属节点**（默认 `qwen3.7-plus`，备选 `qwen4-max`/`qwen-max`）与 **DeepSeek** 回退；结构化 JSON 输出 + `PlanInputValidator` 字段/时间校验 + 缺参引导追问 |
| **多轮对话与数据库** | 代码 20% | 自然语言修改当前计划（如“把周五的任务改到周六”）；对象不明确时追问；数据库持久保存已确认计划与状态，重启可恢复 | MySQL 9.4 + **MyBatis-Plus 3.5.5**（沿用 `MyDairy`）；`JSON` 字段持久化多轮对话记忆与计划草稿；任务确认后事务落库，重启后自动加载恢复 |
| **资料读取与任务执行** | 代码 20% | 读取本地章节化课程资料生成计划（含名称/日期/预计用时/可查出处）；Java 校验字段与时长上限；通过 LangChain4j Tool Calling 写入本地 `.txt` 日程；写入前必须展示并取得明确确认，工具内部校验确认状态 | Java I/O（`BufferedReader` + `try-with-resources`）自适应解析课程资料；**小文档全量结构化注入 + 大文档本地 BM25/关键词检索 `@Tool`**；`PlanValidator` 严格校验时长与出处；`@Tool` 写入本地 `schedule.txt` 并强制断言 `confirmed == true` |
| **任务进度与提醒** | 代码 10% | 查询已确认计划、标记任务完成；程序启动时检查一次任务状态并在控制台提示逾期未完成任务 | `ApplicationRunner` 启动自动扫描 `task_date < today && status != DONE`，在后端控制台打印格式化逾期提醒并写审计日志；前端同步弹窗/横幅提示，支持勾选完成 |
| **测试案例** | 代码 10% | 完整覆盖 3 个必测场景，记录输入、准备步骤、测试日期、预期与实际结果 | 提供 JUnit 5 自动化测试 + 前端端到端手工验收清单，精准覆盖 3 大必测案例 |
| **日志记录** | 代码 10% | 本地 `.txt` 记录计划生成、修改、确认、状态更新、逾期提醒（时间、操作、结果）；严禁记录 API Key | 线程安全 `AuditLogService` 写入 `./data/logs/assistant-audit.txt`，内置密钥脱敏正则过滤器（屏蔽 `sk-*`、`Bearer *`） |
| **特色功能** | 代码 10% | 自选加分功能；若涉及修改已确认计划必须先展示调整方案并获确认 | ① **智能进度/逾期重排（Diff 对比 + 二次确认门禁）**；② **标准 `.ics`（RFC 5545）日历导出**；③ **可视化学习仪表盘 + 任务专注计时器** |
| **报告写作 & 答辩演示** | 10 分 + 40 分 | 思路清晰、重点代码详细注释、答辩熟练讲解技术细节 | 文档配套报告结构映射、JDBC/MyBatis-Plus 底层说明与高频答辩 Q&A 准备 |

---

## 二、总体架构与模板移植方案

### 2.1 系统架构拓扑

采用 **精简双模块后端（`common-api` + `assistant-service`）+ 全新独立前端（`frontend`）** 架构，剥离 `MyDairy` 中与本作业无关的重型分布式中间件（Nacos / Gateway / OpenFeign / Elasticsearch / MinIO / Python），实现「仅需本机 MySQL 即可一键启动」。

```mermaid
flowchart TB
    FE["全新前端 SPA<br/>React 18 + TypeScript + Vite + Tailwind CSS<br/>localhost:3000 (Muse 双栏工作台)"]

    subgraph BE["Java 后端 (JDK 21 / Spring Boot 3.2.5 / localhost:8080)"]
        direction TB
        API["Controller 层 + Knife4j OpenAPI3<br/>Auth / Chat / Plan / Task / Material / Export / Audit"]
        SEC["common-api 基础设施<br/>JwtInterceptor / UserContext / Result / GlobalExceptionHandler"]
        AI["LangChain4j 编排层<br/>AssistantAiService / ChatMemory / PlanValidator / @Tool"]
        CORE["业务 Service 层<br/>PlanService / TaskService / RescheduleService / IcsExportService"]
        IO["本地文件 I/O 层<br/>MaterialLoader / LocalScheduleFileWriter / AuditLogService"]
        RUN["启动巡检<br/>OverdueStartupRunner (控制台逾期提醒)"]
    end

    DB[("MySQL 9.4<br/>库名: java_ai_assistant<br/>MyBatis-Plus 3.5.5")]
    LLM["大模型 API (OpenAI 兼容协议)<br/>主: 阿里云百炼专属节点 (qwen3.7-plus)<br/>备: qwen4-max / DeepSeek"]
    FS["本地文件系统 (./data/)<br/>1. 课程资料 .txt<br/>2. 本地日程 schedule.txt<br/>3. 审计日志 assistant-audit.txt"]

    FE -->|"/api/* (Vite 代理)"| API
    API --> SEC
    API --> AI
    API --> CORE
    AI --> LLM
    AI --> CORE
    AI --> IO
    CORE --> DB
    CORE --> IO
    RUN --> DB
    RUN --> IO
    IO --> FS
```

### 2.2 依赖版本锁定（与 `D:\MyDairy` 保持一致 + 引入 LangChain4j）

| 组件 | 版本 | 来源/备注 |
|---|---|---|
| JDK | **21**（`C:\Users\24587\.jdks\jdk-21.0.12.1+1`） | 沿用 `MyDairy`（含 `jdk21-env.bat` 解决本机默认 JDK 24 与 Lombok 兼容问题） |
| Spring Boot | **3.2.5** | 与 `MyDairy` 父 POM 完全一致 |
| MyBatis-Plus | **3.5.5**（`mybatis-plus-spring-boot3-starter`） | 与 `MyDairy` 一致 |
| MySQL Driver | BOM 管理（`com.mysql:mysql-connector-j`） | 与 `MyDairy` 一致 |
| Knife4j | **4.5.0**（`knife4j-openapi3-jakarta-spring-boot-starter`） | 与 `MyDairy` 一致（单服务 Swagger 文档：`http://localhost:8080/doc.html`） |
| JJWT | **0.11.5**（api / impl / jackson） | 与 `MyDairy` 一致 |
| FastJSON2 | **2.0.49** | 与 `MyDairy` 一致 |
| Lombok | **1.18.30** | 与 `MyDairy` 一致 |
| Spring Security Crypto | **6.2.3**（仅 `BCryptPasswordEncoder`） | 与 `MyDairy` 一致 |
| **LangChain4j** | **1.0.0-beta3**（或 Maven Central 最新稳定 `0.36.2` / `1.0.x` 与 SB 3.2.5 兼容版本，阶段 0 首步锁死） | 新增：`langchain4j` + `langchain4j-open-ai` |
| **Bean Validation** | `spring-boot-starter-validation` | 新增：配合 DTO 请求参数校验 |

### 2.3 从 `D:\MyDairy` 移植与修复清单

| `MyDairy` 原模块/文件 | 处理方式 | 修复/改进点 |
|---|---|---|
| `pom.xml`（父工程） | **精简移植** | 改为双模块 `common-api` + `assistant-service`；删除 Spring Cloud / Nacos / Gateway / OpenFeign / ES / MinIO 依赖 |
| `common-api/.../result/` (`Result`, `ResultCode`, `BizException`, `GlobalExceptionHandler`) | **移植并加固** | 修复 `GlobalExceptionHandler` 直接透出 `e.getMessage()` 的隐患：区分处理 `BizException`、`MethodArgumentNotValidException`（400）、`Exception`（500 友好提示，堆栈只进服务日志） |
| `common-api/.../config/` (`JwtUtil`, `JwtInterceptor`, `WebConfig`) | **移植并加固** | ① `JwtInterceptor` 显式放行 `OPTIONS` 预检请求（无网关后必需）；② 鉴权失败统一写 JSON 格式 `Result.fail(401, ...)`；③ `WebConfig` 补全 CORS 配置与新白名单（`/auth/login`、`/auth/register`、`/auth/demo-login`、Knife4j、健康检查）；④ 保持 `JwtUtil` 从 `JWT_SECRET` 环境变量读取且过期时间为 24 小时 |
| `common-api/.../entity/` (`User`, `UserVO`, `UserContext`, `UserUpdateRequest`) | **精简移植** | 去除所有 `Diary*` / `EsDiary` / `Embedding*` / `ResultVO`；修正 `User` 表列名与实体字段严格一致（统一 `username`） |
| `userService/.../controller/UserController` + `UserServiceImpl` + `PasswordConfig` | **精简移植至 `assistant-service`** | 去掉 MinIO 头像上传与 `DiaryClient`；删除 `System.out.println` 调试代码；新增 `POST /auth/demo-login`（默认演示账号一键登录，便于答辩） |
| `common-api/.../feign/`、`gateway/`、`diaryService/`、`agent/` | **弃用不移植** | 原 Python LangChain/LangGraph 逻辑全部使用 Java + LangChain4j 重写 |
| `jdk21-env.bat` | **移植** | 保留 JDK 21 环境切换脚本，补充一键启停脚本 `start-backend.bat` / `start-frontend.bat` |

---

## 三、工程目录结构规划

```text
D:\code\java\期末大作业\
├── pom.xml                                    # 父 POM（JDK 21 / Spring Boot 3.2.5 / 依赖版本管理）
├── .gitignore                                 # 严格忽略 .env、target/、node_modules/、.idea/、运行期密钥
├── .env.example                               # 环境变量模板（含百炼/DeepSeek/MySQL/JWT 占位符，绝不含真实密钥）
├── jdk21-env.bat                              # 切换当前终端为 JDK 21
├── README.md                                  # 运行说明（大模型配置方法、建库命令、启动与演示步骤）
├── docs/
│   ├── PROJECT_PLAN.md                        # 本规划执行文档
│   ├── TEST_CASES_RECORD.md                   # 3 个必测案例输入/日期/预期/实际结果记录模板
│   └── REPORT_AND_DEFENSE_GUIDE.md            # 实验报告大纲映射 + 答辩高频技术问答速查
├── sql/
│   └── init.sql                               # MySQL 建库、建表与默认演示账号初始化脚本
├── data/
│   ├── materials/
│   │   └── java-review-outline.txt            # 拷贝自《202601-JavaPD-课程作业-参考文件.txt》（默认课程资料）
│   ├── schedules/
│   │   └── schedule.txt                       # 本地普通文本日程文件（由 LangChain4j Tool 写入）
│   └── logs/
│       └── assistant-audit.txt                # 本地 .txt 审计日志（含时间、操作、结果，严禁 API Key）
├── common-api/                                # 模块 1：公共基础库
│   ├── pom.xml
│   └── src/main/java/org/example/common/
│       ├── config/                            # JwtUtil, JwtInterceptor, WebConfig (含 CORS)
│       ├── context/                           # UserContext (ThreadLocal)
│       └── result/                            # Result, ResultCode, BizException, GlobalExceptionHandler
├── assistant-service/                         # 模块 2：AI 任务助理核心后端（端口 8080）
│   ├── pom.xml
│   └── src/main/
│       ├── java/org/example/assistant/
│       │   ├── AssistantApplication.java
│       │   ├── config/                        # LlmConfig (百炼主 + DeepSeek 备), MyBatisPlusConfig, PasswordConfig, StorageProperties
│       │   ├── runner/                        # OverdueStartupRunner (启动控制台逾期检查与提醒)
│       │   ├── controller/                    # AuthController, ChatController, PlanController, TaskController, MaterialController, ExportController, AuditLogController
│       │   ├── entity/                        # User, StudyPlan, StudyTask, ChatSession, PlanDraft, FocusRecord
│       │   ├── dto/                           # 请求/响应 DTO、AI 结构化输出模型（ParsedIntent, PlanDraftPayload, TaskDraftItem, RescheduleDiff）
│       │   ├── mapper/                        # MyBatis-Plus BaseMapper 接口
│       │   ├── service/                       # AuthService, ChatOrchestratorService, PlanService, TaskService, RescheduleService, IcsExportService
│       │   ├── ai/
│       │   │   ├── LlmClientFactory.java      # 百炼主模型 + 自动回退 DeepSeek 封装
│       │   │   ├── StudyAssistantAgent.java   # LangChain4j AiServices 接口定义
│       │   │   ├── PersistentChatMemoryStore.java # 基于 MySQL JSON 的 LangChain4j ChatMemoryStore
│       │   │   ├── PromptTemplates.java       # 意图解析、计划生成、多轮修改、智能重排提示词
│       │   │   ├── PlanValidator.java         # Java 严格校验器（必填字段、时长上限、日期合法性、出处可查性）
│       │   │   └── tools/
│       │   │       ├── LocalScheduleTool.java # @Tool 写入本地 schedule.txt（强制检查确认门禁）
│       │   │       └── CourseMaterialSearchTool.java # @Tool 大文档 BM25/关键词检索工具
│       │   └── io/
│       │       ├── CourseMaterialLoader.java  # Java I/O 解析章节与知识点树（自适应双模式）
│       │       ├── LocalScheduleFileManager.java # 本地 schedule.txt 读写与同步
│       │       └── AuditLogService.java       # 线程安全 .txt 审计日志 + API Key 脱敏过滤器
│       └── resources/
│           └── application.yml                # 全部敏感项使用 ${ENV_VAR:default}
└── frontend/                                  # 模块 3：全新重写前端（React 18 + TS + Vite + Tailwind，端口 3000）
    ├── package.json
    ├── vite.config.ts
    └── src/
        ├── api/                               # Axios 封装 + 各域接口
        ├── store/                             # 鉴权状态、会话/任务全局状态
        ├── types/                             # TypeScript 强类型定义
        ├── pages/
        │   ├── LoginPage.tsx                  # 登录/注册 + 一键体验演示账号
        │   └── WorkspacePage.tsx              # 类 Muse 双栏主工作台
        └── components/
            ├── ChatPanel.tsx                  # 左侧多轮 AI 对话 + 追问引导 + 草稿/重排 Diff 确认卡片
            ├── DraftConfirmCard.tsx           # 计划草稿展示（含每日时长校验标签、资料出处徽章、确认按钮）
            ├── RescheduleDiffModal.tsx        # 逾期重排「调整前 vs 调整后」Diff 对比与确认门禁
            ├── ScheduleBoard.tsx              # 右侧日程视图（列表/日历双切换 + 勾选完成 + 逾期高亮 + .ics 导出）
            ├── DashboardPanel.tsx             # 可视化学习仪表盘（按章完成率、预计 vs 实际用时统计）
            ├── FocusTimerWidget.tsx           # 单任务专注计时器（番茄钟/正计时，结束自动上报实际用时）
            ├── MaterialViewerDrawer.tsx       # 课程资料章节大纲侧边栏（点击任务出处直接定位章节原文）
            └── AuditLogDrawer.tsx             # 实时查看 .txt 审计日志与本地 schedule.txt 预览抽屉
```

---

## 四、MySQL 数据库设计（库名：`java_ai_assistant`）

遵循纯 **MyBatis-Plus 3.5.5 + `@Transactional`** 策略，不使用 MongoDB，充分利用 MySQL 9 的 `JSON` 字段保存多轮对话记忆与计划草稿快照。

### 4.1 核心数据表

| 表名 | 用途 | 核心字段 |
|---|---|---|
| `sys_user` | 用户表（移植自 `MyDairy` 并规范命名） | `id` (BIGINT PK), `username` (UNIQUE), `password_hash` (BCrypt), `nickname`, `created_at`, `updated_at` |
| `study_plan` | 已确认学习计划主表 | `id` (BIGINT PK), `user_id` (FK), `title`, `goal_summary`, `exam_date` (DATE), `weekday_limit_min` (INT), `weekend_limit_min` (INT), `material_name`, `status` (`ACTIVE`/`COMPLETED`/`ARCHIVED`), `confirmed_at`, `created_at`, `updated_at` |
| `study_task` | 已确认学习任务明细表 | `id` (BIGINT PK), `plan_id` (FK), `user_id` (FK), `task_name`, `task_date` (DATE), `estimated_minutes` (INT), `actual_minutes` (INT DEFAULT 0), `source_chapter` (VARCHAR), `source_detail` (VARCHAR), `status` (`PENDING`/`DONE`), `completed_at`, `sort_order`, `created_at`, `updated_at` |
| `chat_session` | 多轮对话会话与状态表 | `id` (BIGINT PK), `user_id` (FK), `title`, `memory_json` (JSON，供 LangChain4j `ChatMemoryStore` 持久化), `parsed_context_json` (JSON，存当前已收集的目标/考试日/每日时长偏好), `active_draft_id` (BIGINT NULL), `created_at`, `updated_at` |
| `plan_draft` | 待确认草稿 / 重排提案表（确认门禁核心） | `id` (BIGINT PK), `session_id`, `user_id`, `draft_type` (`NEW_PLAN` / `RESCHEDULE`), `target_plan_id` (BIGINT NULL，重排时指向原计划), `draft_payload_json` (JSON，任务列表/Diff 快照), `validation_passed` (TINYINT), `confirmation_status` (`DRAFT` / `CONFIRMED` / `DISCARDED`), `confirm_token` (VARCHAR UUID), `confirmed_at`, `created_at`, `updated_at` |
| `focus_session` | 专注计时记录表（支撑特色功能 3） | `id` (BIGINT PK), `task_id` (FK), `user_id` (FK), `started_at`, `ended_at`, `duration_minutes` (INT), `note` |

> **关键不变量（保证测例 2 与安全门禁 100% 通过）**：
> - 未经用户明确确认的计划 **只存在于 `plan_draft` 表（`confirmation_status = 'DRAFT'`）**，绝不写入 `study_plan` / `study_task`，也绝不写入本地 `schedule.txt`。
> - 只有用户明确确认后，服务端才将 `plan_draft.confirmation_status` 置为 `CONFIRMED` 并签发一次性 `confirm_token`，再交由 LangChain4j `@Tool` 校验该状态并执行本地 `schedule.txt` 写入与 MySQL 事务落库。

---

## 五、大模型（LangChain4j）与核心业务流程设计

### 5.1 大模型接入与密钥安全配置

采用 **`langchain4j-open-ai`** 统一对接 OpenAI 兼容接口（已从 `MyDairy` 经验验证：阿里云百炼走 `/compatible-mode/v1` 最稳定，且与 DeepSeek 协议 100% 通用）：

| 角色 | Provider | Base URL | 推荐模型（基于你账户已开通 1M 额度） | 说明 |
|---|---|---|---|---|
| **主模型（默认）** | 阿里云百炼专属节点 | `https://ws-fc0kv4ztly8ubeuv.cn-beijing.maas.aliyuncs.com/compatible-mode/v1` | `qwen3.7-plus` | 额度 1M（至 2027/01/18），兼顾速度、中文理解、结构化 JSON 与 Tool Calling 稳定性 |
| **同平台高阶备选** | 阿里云百炼专属节点 | 同上 | `qwen4-max` / `qwen-max` / `qwen3.5-plus-2026-02-15` | 额度各 1M，通过 `LLM_MODEL` 环境变量一键切换 |
| **跨平台兜底回退** | DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` | 当百炼请求超时或连续失败时，`LlmClientFactory` 自动回退至 DeepSeek（若配置了 `DEEPSEEK_API_KEY`） |

**安全铁律（对应作业扣分红线）**：
1. **API Key 绝不写入** `application.yml`、Java 源码、`PROJECT_PLAN.md`、实验报告或任何 Git 提交中。
2. 本地开发通过根目录 `.env`（加入 `.gitignore`）或系统环境变量注入：`LLM_API_KEY`、`LLM_BASE_URL`、`LLM_MODEL`、`DEEPSEEK_API_KEY`、`DB_PASSWORD`、`JWT_SECRET`。
3. `AuditLogService` 落盘前执行正则脱敏，防止异常堆栈意外带出 Key。

### 5.2 课程资料自适应读取与出处校验（自适应双模式）

1. **Java I/O 结构化解析（`CourseMaterialLoader`）**：
   - 使用 `Files.newBufferedReader(path, StandardCharsets.UTF_8)` + `try-with-resources` 读取本地资料（默认 `data/materials/java-review-outline.txt`）。
   - 解析为 `CourseDocument`：`List<CourseChapter>`（包含 `chapterNumber`、`chapterTitle`、`List<String> points`、`startLine`、`endLine`）。
2. **自适应双模式策略**：
   - **小文档模式（字符数 ≤ 12,000，默认复习大纲约 1,800 字直接命中）**：将完整结构化章节与知识点清单注入系统提示词，确保 13 章无遗漏、覆盖均衡。
   - **大文档模式（字符数 > 12,000，面向扩展资料）**：自动按章节切片建立内存倒排索引（本地 Java BM25/关键词打分，零外部向量库依赖），注入全书目录（TOC）并注册 LangChain4j `@Tool("searchCourseMaterial")` 供大模型按需拉取章节详情。
3. **Java 严格校验器（`PlanValidator`）**：
   - **字段完整性**：每条任务必须非空：`taskName`、`taskDate`（ISO 日期 `yyyy-MM-dd`）、`estimatedMinutes`（正整数）、`sourceChapter`、`sourceDetail`。
   - **时间上限校验**：按日期聚合计算每日总用时；工作日（周一至周五）每日总用时 `<= weekdayLimitMin`（例如 45 分钟），周末 `<= weekendLimitMin`；若超限，自动触发一次带具体违规明细的 LLM 修正重试（最多 2 次）或向用户报告冲突。
   - **资料出处可查性校验**：校验每条任务的 `sourceChapter` 必须匹配已加载资料的真实章节标题，且 `sourceDetail` 中的核心关键词能在对应章节原文中命中；未通过校验的“幻觉出处”直接拦截修正。

### 5.3 核心交互状态机与确认门禁流程

```mermaid
sequenceDiagram
    actor U as 用户 (前端工作台)
    participant C as ChatOrchestratorService
    participant LLM as LangChain4j (百炼 / DeepSeek)
    participant V as PlanValidator (Java校验)
    participant T as LocalScheduleTool (@Tool)
    participant DB as MySQL (MyBatis-Plus)
    participant FS as 本地文件 (schedule.txt + audit.txt)

    U->>C: 1. 自然语言输入目标（如“下周考Java，工作日每天只有45分钟”）
    C->>LLM: 结构化解析目标/日期/时长限制
    alt 关键信息缺失（如未给考试日期或每日时长）
        C-->>U: 提示缺失字段，引导用户补充
    else 信息完整
        C->>LLM: 注入课程资料大纲，生成结构化复习计划草稿
        LLM-->>C: 返回 JSON 计划列表
        C->>V: 校验必填字段 + 工作日<=45min + 资料出处真实可查
        V-->>C: 校验通过（不通过则带错误原因自动修复重试）
        C->>DB: 保存至 plan_draft (status=DRAFT，不写 study_task)
        C->>FS: AuditLog 记录 [PLAN_GENERATE]
        C-->>U: 展示待确认计划卡片（标注每日总时长与资料出处）
    end

    U->>C: 2. 多轮修改（如“周五有事，把练习移到周六”）
    C->>LLM: 结合当前草稿解析修改意图
    alt 修改对象不明确（如周五有多项任务且未指明）
        C-->>U: 列出候选任务，追问用户明确目标
    else 目标明确
        C->>V: 重新校验修改后草稿的时长限制与日期
        C->>DB: 更新 plan_draft（仍为 DRAFT，未写日程文件）
        C->>FS: AuditLog 记录 [PLAN_MODIFY]
        C-->>U: 展示修改后的新草稿（高亮变更项）
    end

    U->>C: 3. 明确点击「确认写入日程」或在对话中确认
    C->>DB: 标记 plan_draft 为 CONFIRMED 并生成 confirmToken
    C->>LLM: 触发确认执行指令（挂载 LocalScheduleTool）
    LLM->>T: Tool Calling: writeScheduleToLocalFile(draftId, confirmToken)
    T->>DB: 工具内部强校验：confirmation_status == CONFIRMED && token 匹配
    T->>FS: 写入本地 ./data/schedules/schedule.txt
    T->>DB: 事务写入 study_plan + study_task
    T->>FS: AuditLog 记录 [PLAN_CONFIRM] & [SCHEDULE_WRITE]
    T-->>LLM: 返回写入成功摘要
    LLM-->>C: 生成最终确认回复
    C-->>U: 刷新右侧日程列表与仪表盘
```

> **答辩高光设计**：在 `LocalScheduleTool` 内部明确编写“未确认拒绝执行”的防御逻辑（若绕过确认直接调用工具，工具返回错误并拒绝触碰本地文件），既严格满足题目「工具应检查确认状态」，也在 JUnit 测试中可直接写反向测试用例验证！

### 5.4 三大特色功能详细设计

1. **特色功能一：智能逾期 / 进度重排（Diff 对比 + 二次确认门禁）**
   - **触发入口**：① 检测到逾期未完成任务时的提醒条「一键智能重排」按钮；② 用户主动对话说“我这几天落下了，帮我把剩下的任务重新排一下”。
   - **核心逻辑**：读取当前 `ACTIVE` 计划下所有 `status = PENDING`（含逾期与未来未完成）的任务、剩余天数（截至考试日）及用户时长偏好，调用 LangChain4j 生成重排方案，并经 `PlanValidator` 校验时长与出处。
   - **安全门禁**：重排结果先存入 `plan_draft`（`draft_type = RESCHEDULE`），前端弹出 **Before vs After Diff 对比卡片**（清晰标注每项任务的原日期 -> 新日期、新增/压缩的时长），**用户点击「确认应用调整」后**才通过 LangChain4j `@Tool` 事务更新 MySQL 中的 `study_task` 并同步刷新本地 `schedule.txt`，同时写入 `RESCHEDULE_PREVIEW` / `RESCHEDULE_CONFIRM` 审计日志。

2. **特色功能二：一键导出标准 `.ics` 日历文件（iCalendar RFC 5545）**
   - **实现方式**：纯 Java 实现 `IcsExportService`（无额外重依赖），将已确认计划的任务转化为标准 `VCALENDAR` / `VEVENT` 格式：
     - `UID`、`DTSTAMP`、`DTSTART` / `DTEND`（按任务日期与预计用时生成推荐复习时段，如工作日 20:00 起、周末 10:00 起）
     - `SUMMARY`：任务名称
     - `DESCRIPTION`：资料出处章节 + 知识点摘要 + 完成状态
   - **交付体验**：前端「导出日历 (.ics)」按钮触发浏览器下载，同时记入 `ICS_EXPORT` 审计日志；答辩现场可直接双击用 Windows 日历 / 手机 / 飞书导入展示。

3. **特色功能三：可视化学习仪表盘 + 任务专注计时器**
   - **右侧多视图工作台**：
     - **日程视图**：支持「时间轴列表」与「周/月日历」双视图切换，逾期任务醒目标红，支持一键勾选完成（实时写库 + 同步 `schedule.txt` + 记审计日志）以及点击资料出处徽章直接滑出原文抽屉定位该章知识点。
     - **仪表盘视图**：展示总体完成率、逾期任务数、按 Java 13 章节维度的复习覆盖进度条、每日预计用时 vs 实际用时对比图。
     - **专注计时器**：针对任一待完成任务开启番茄钟/正计时，结束后自动累加至 `study_task.actual_minutes` 并写入 `focus_session` 表，可选顺手标记该任务已完成。

---

## 六、API 接口总览（RESTful，统一返回 `Result<T>`）

| 模块 | 方法与路径 | 说明 |
|---|---|---|
| **鉴权** | `POST /api/auth/register` / `POST /api/auth/login` | 注册（BCrypt）/ 登录（签发 JWT） |
| **鉴权** | `POST /api/auth/demo-login` | 默认演示账号一键登录 |
| **鉴权** | `GET /api/auth/me` | 获取当前登录用户信息 |
| **AI 对话** | `GET /api/chat/sessions` / `POST /api/chat/sessions` | 获取/新建多轮对话会话 |
| **AI 对话** | `POST /api/chat/sessions/{id}/messages` | 发送自然语言消息（意图解析 / 缺参追问 / 生成草稿 / 多轮修改 / 明确确认） |
| **草稿确认** | `POST /api/drafts/{draftId}/confirm` | 显式确认计划草稿或重排提案（触发 LangChain4j Tool 写本地日程并落库） |
| **草稿确认** | `POST /api/drafts/{draftId}/discard` | 放弃当前草稿/重排方案 |
| **计划与重排** | `GET /api/plans/active` | 获取当前已确认计划及全部任务 |
| **计划与重排** | `POST /api/plans/{planId}/reschedule/preview` | 触发智能进度/逾期重排，返回 Diff 提案（不修改原计划） |
| **任务与计时** | `PATCH /api/tasks/{taskId}/status` | 标记任务完成/未完成（写库 + 同步 `schedule.txt` + 写审计日志） |
| **任务与计时** | `GET /api/tasks/overdue` | 查询当前逾期未完成任务列表 |
| **任务与计时** | `POST /api/tasks/{taskId}/focus-records` | 提交专注计时记录并累加 `actual_minutes` |
| **仪表盘** | `GET /api/dashboard/summary` | 返回完成率、按章进度、预计 vs 实际用时统计 |
| **课程资料** | `GET /api/materials/current` | 获取已加载课程资料的章节结构与原文（用于出处定位） |
| **导出与日志** | `GET /api/export/plans/{planId}/ics` | 下载标准 `.ics` 日历文件 |
| **导出与日志** | `GET /api/export/schedule-text` | 预览本地 `schedule.txt` 内容 |
| **导出与日志** | `GET /api/audit-logs` | 读取本地 `assistant-audit.txt` 审计日志记录 |

---

## 七、三大必测案例与验收设计（对应代码 10% 分值）

开发完成后，需同时以 **JUnit 5 自动化测试** 与 **前端端到端实测** 验证以下三个作业指定案例，并将完整输入、准备步骤、测试日期、预期结果与实际结果（含截图与日志片段）填入 `docs/TEST_CASES_RECORD.md` 及最终 Word 报告：

| 案例编号 | 场景 | 准备步骤与测试日期记录 | 核心输入 | 验收断言（必检项） |
|---|---|---|---|---|
| **案例 1** | **生成计划** | 加载默认《Java 课程复习大纲.txt》，记录测试当日日期（如 `2026-12-XX`） | `下周考Java，工作日每天只有45分钟` | ① 缺失信息若未给具体考试日或周末安排时处理合理（或补充后生成）；② 所有工作日任务总用时严格 `<= 45` 分钟；③ 每条任务的 `sourceChapter` 与知识点在《Java 课程复习大纲.txt》中逐条可查；④ 审计日志记录 `PLAN_GENERATE` |
| **案例 2** | **修改与确认** | 准备一份包含“周五练习”任务的待确认草稿；检查此时本地 `schedule.txt` 与 MySQL `study_task` | 输入：`周五有事，把练习移到周六` → 检查后再点击确认 | ① 修改后草稿中该练习日期变为周六；② **确认前**本地 `schedule.txt` 和 `study_task` 均**无该计划记录**；③ 尝试未确认调用 Tool 会被拒绝；④ **确认后**通过 LangChain4j Tool 写入本地 `schedule.txt`，且日期为正确的周六；⑤ 审计日志依次记录 `PLAN_MODIFY`、`PLAN_CONFIRM`、`SCHEDULE_WRITE` |
| **案例 3** | **进度与提醒** | 在已确认计划中设置至少 1 项已完成任务、1 项日期早于今天的逾期未完成任务、1 项未来未完成任务；**重启 Spring Boot 后端服务** | 重启程序 + 重新打开前端 | ① 重启后从 MySQL 准确恢复全部任务及完成状态；② 后端控制台启动提醒与前端逾期提示**仅包含逾期且未完成**的任务（不含已完成和未到期任务）；③ 审计日志记录 `TASK_STATUS_UPDATE` 与 `OVERDUE_REMINDER`，且全程日志**不含任何 API Key** |

---

## 八、分阶段执行路线图（实施计划）

> 本计划当前处于**待审批**状态。确认无误后，按以下 6 个阶段顺序推进，每阶段均有明确验收标准：

### 阶段 0：工程脚手架与基础设施初始化（预计 0.5 天）
- [ ] 在 `D:\code\java\期末大作业` 初始化 Maven 双模块父子 POM（`common-api` + `assistant-service`），锁定与 `MyDairy` 一致的版本并引入 LangChain4j。
- [ ] 配置 `.gitignore`、`.env.example`、`jdk21-env.bat`，复制 `202601-JavaPD-课程作业-参考文件.txt` 到 `data/materials/java-review-outline.txt`。
- [ ] 编写 `sql/init.sql` 并在本机 MySQL 9.4 创建 `java_ai_assistant` 库与 6 张表，预置演示账号。
- [ ] 编写并运行一次 **LLM 连通性冒烟测试**（验证百炼专属节点 `qwen3.7-plus` 对 OpenAI 兼容协议 + JSON 输出 + Tool Calling 的支持情况，并验证 DeepSeek 回退配置）。
- **阶段验收**：`mvn -DskipTests compile` 在 JDK 21 下通过；数据库建表成功；百炼 API 连通性验证通过。

### 阶段 1：移植 `MyDairy` 基础骨架与安全加固（预计 0.5 天）
- [ ] 移植并重构 `common-api`（`Result` / `ResultCode` / `BizException` / 分级 `GlobalExceptionHandler` / `JwtUtil` / 加固版 `JwtInterceptor` / `UserContext` / 含 CORS 的 `WebConfig`）。
- [ ] 移植用户认证模块（`AuthController` / `AuthService` / `UserMapper` / `PasswordConfig`），新增 `POST /api/auth/demo-login`。
- [ ] 编写本地文件 I/O 基础设施：`CourseMaterialLoader`（结构化章节解析 + 自适应索引）、`LocalScheduleFileManager`、`AuditLogService`（含 API Key 脱敏）。
- **阶段验收**：服务启动至 `:8080`，Knife4j（`/doc.html`）可访问；注册/登录/一键演示登录/JWT 拦截均正常工作；课程资料 13 章解析单测通过。

### 阶段 2：LangChain4j 核心能力与任务管理闭环（预计 1.5 天）
- [ ] 实现 `LlmClientFactory`（百炼主 + DeepSeek 备）与 `PersistentChatMemoryStore`（基于 MySQL `chat_session.memory_json`）。
- [ ] 实现 `PlanValidator`（必填字段、工作日/周末时长限制、资料出处可查性校验）。
- [ ] 实现 LangChain4j `@Tool`：`LocalScheduleTool`（内置 `CONFIRMED` + `confirmToken` 强校验门禁）与 `CourseMaterialSearchTool`（大文档检索）。
- [ ] 实现 `ChatOrchestratorService`（意图提取与缺参追问、生成草稿、多轮自然语言修改与歧义追问、确认触发 Tool 写入与事务落库）。
- [ ] 实现 `PlanController` / `TaskController`（查询计划、勾选完成、逾期查询）与 `OverdueStartupRunner`（启动控制台逾期打印 + 写审计日志）。
- **阶段验收**：通过 Knife4j / JUnit 完整跑通三大必测案例的后端链路，确认 `schedule.txt` 与 `assistant-audit.txt` 格式合规且无任何密钥泄露。

### 阶段 3：三大特色功能后端落地（预计 1 天）
- [ ] 实现 `RescheduleService`：智能进度/逾期重排预览（生成 `RESCHEDULE` 草稿与 Diff 对象）+ 明确确认后经 Tool 更新库与 `schedule.txt`。
- [ ] 实现 `IcsExportService`：纯 Java 生成标准 RFC 5545 `.ics` 日历文件下载接口。
- [ ] 实现仪表盘统计接口（`/api/dashboard/summary`）与专注计时入库接口（`POST /api/tasks/{taskId}/focus-records`）。
- **阶段验收**：重排未确认不改原计划、确认后同步更新库与日程；导出的 `.ics` 可被系统日历正常解析；仪表盘统计与专注计时数据准确。

### 阶段 4：全新前端工作台开发（预计 1.5 天）
- [ ] 搭建 `frontend/`（React 18 + TypeScript strict + Vite + Tailwind CSS + Lucide Icons），配置 `/api` 代理至 `http://localhost:8080`。
- [ ] 实现 `LoginPage`（登录/注册 + 一键体验演示账号）。
- [ ] 实现 Muse 风格双栏 `WorkspacePage`：
  - 左侧：多轮 AI 对话流、缺失信息快捷补充提示、待确认计划卡片（每日时长校验状态 + 可点击资料出处标签 + 明确确认按钮）、智能重排 Diff 对比确认弹窗。
  - 右侧：逾期提醒顶部横幅（含一键重排入口）、日程「列表 / 日历」双视图、任务完成勾选、单任务专注计时器、学习进度可视化仪表盘、`.ics` 一键导出按钮。
  - 侧滑抽屉：课程资料章节原文对照抽屉（点击出处定位）、实时 `schedule.txt` & `assistant-audit.txt` 查看抽屉。
- **阶段验收**：前后端全流程联调零报错，页面美观流畅，刷新与后端重启后数据与登录态恢复正常。

### 阶段 5：测试验收、提交材料与报告/答辩准备（预计 0.5~1 天）
- [ ] 编写并运行完整 JUnit 5 测试套件（覆盖校验器、确认门禁、脱敏日志及三大必测案例）。
- [ ] 执行端到端手工验收，将 3 个必测案例的测试日期、输入、预期/实际结果及日志样例归档至 `docs/TEST_CASES_RECORD.md`。
- [ ] 编写 `README.md`（大模型环境变量配置说明、MySQL 建库步骤、一键启动与完整演示脚本）。
- [ ] 整理 `docs/REPORT_AND_DEFENSE_GUIDE.md`（协助你快速撰写最终 Word 报告 `202601-JavaPD-课程作业-学号-姓名.docx` 与准备 40 分现场答辩）。
- [ ] 最终安全自检：全文扫描源码、配置文件、日志样例与文档，**100% 确认不含任何真实 API Key 或敏感密码**。

---

## 九、提交材料核对清单（对照作业 Word 说明第 9 条）

- [ ] Java 源代码（`common-api/` + `assistant-service/` + `frontend/`）
- [ ] 依赖配置（根/子 `pom.xml`、`frontend/package.json`、`sql/init.sql`）
- [ ] 运行说明（`README.md`，含阿里云百炼/DeepSeek 配置方法与演示步骤）
- [ ] 课程资料样例（`data/materials/java-review-outline.txt`）
- [ ] 测试记录（三大必测案例的输入、测试日期、准备步骤、预期与实际结果）
- [ ] 日志样例（脱敏干净的 `assistant-audit.txt` 样例 + `schedule.txt` 样例）
- [ ] 课程作业报告 Word（重命名为 `202601-JavaPD-课程作业-学号-姓名.docx` 并填全封面个人信息）
- [ ] **红线复核**：源码与所有提交材料中均**无真实 API Key**
