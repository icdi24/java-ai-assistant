# 基于 LangChain4j 的个人 AI 任务助理（Java 期末大作业）

> **课程名称**：Java 程序设计（202601-JavaPD 期末大作业）
> **演示场景**：Java 期末考试系统复习规划与进度追踪
> **技术栈**：JDK 21 · Spring Boot 3.2.5 · LangChain4j · MyBatis-Plus 3.5.5 · MySQL 9.4 · Knife4j 4.5.0 · React 18 · TypeScript · Vite · Tailwind CSS

---

## 一、核心功能一览

1. **大模型接入与结构化提取（LangChain4j）**
   - 统一通过 `langchain4j-open-ai` 对接 **OpenAI 兼容协议**：主模型默认使用 **阿里云百炼专属节点（`qwen3.7-plus`）**，支持通过 `LLM_MODEL` 一键切换 `qwen4-max` / `qwen-max` / `qwen3.5-plus-2026-02-15`，并在配置了 `DEEPSEEK_API_KEY` 时自动回退至 **DeepSeek（`deepseek-chat`）**。
   - 结构化提取学习目标、考试日期、工作日/周末每日可用时长；关键信息缺失时主动礼貌追问，避免瞎猜。
2. **多轮对话与 MySQL 持久化**
   - 基于 MySQL 9.4 + MyBatis-Plus 3.5.5，利用 `chat_session.memory_json` 实现 LangChain4j `ChatMemoryStore` 持久化，支持多轮自然语言修改草稿（如“周五有事，把练习移到周六”）与目标歧义追问。
   - 已确认计划与任务状态事务落库，**重启后端服务后自动完整恢复**。
3. **课程资料自适应读取与 Java 严格校验**
   - Java I/O（`Files.newBufferedReader` + `try-with-resources`）解析 `data/materials/java-review-outline.txt`（默认拷贝自《202601-JavaPD-课程作业-参考文件.txt》，共 13 章）。
   - **自适应双模式**：小文档（≤ 12,000 字符）全量结构化注入提示词；大文档（> 12,000 字符）自动启用本地 Java BM25/关键词检索 `@Tool("searchCourseMaterial")`（零外部向量库依赖）。
   - `PlanValidator` 强制校验必填字段、工作日/周末每日时长上限、资料出处章节与知识点原文可查性，未通过时自动带错误明细触发大模型修正重试。
4. **LangChain4j Tool Calling 确认门禁**
   - 未确认计划仅保存于 `plan_draft`（`confirmation_status = 'DRAFT'`），绝不写入 `study_plan` / `study_task` 或本地 `schedule.txt`。
   - 明确确认后签发一次性 UUID `confirmToken`，通过 LangChain4j `@Tool`（`LocalScheduleTool.writeScheduleToLocalFile`）在工具内部强校验确认状态与令牌后，执行 MySQL 事务落库并写入 `./data/schedules/schedule.txt`。
5. **进度管理、启动控制台逾期提醒与脱敏审计日志**
   - 支持勾选标记任务完成（实时同步 MySQL 与 `schedule.txt`）。
   - `OverdueStartupRunner`（`ApplicationRunner`）在程序启动时自动扫描 `task_date < today && status != 'DONE'`，在控制台打印格式化逾期提醒（已完成与未到期任务不提醒），并写入审计日志。
   - `AuditLogService` 线程安全写入 `./data/logs/assistant-audit.txt`，内置密钥脱敏正则过滤器（自动屏蔽 `sk-*`、`Bearer *`、`api_key=`、`password=`），**严禁记录任何 API Key**。
6. **三大特色加分功能**
   - **① 智能进度 / 逾期重排（Diff 对比 + 二次确认门禁）**：一键预览「调整前 vs 调整后」Diff 方案，确认前绝不修改原计划，确认后经 Tool 同步更新数据库与 `schedule.txt`。
   - **② 标准 `.ics`（RFC 5545）日历导出**：纯 Java 生成标准 iCalendar 文件，一键下载并可导入 Windows/macOS/手机/飞书日历。
   - **③ 可视化学习仪表盘 + 单任务专注计时器**：按 13 章维度展示复习覆盖率、每日预计 vs 实际专注用时柱状对比、单任务番茄钟/计时上报。

---

## 二、环境准备与大模型配置

### 2.1 运行环境要求
- **JDK 21**（本项目依赖 Lombok 1.18.30，若本机默认 JDK 为 JDK 24，请先运行根目录 `jdk21-env.bat` 或使用 `start-backend.bat`）
- **Maven 3.9+**
- **MySQL 8.0+ / MySQL 9.4**（本机服务名 `MySQL94`）
- **Node.js 20+**（用于前端 Vite 开发服务器）

### 2.2 数据库初始化
在 MySQL 中执行建库与建表脚本：
```bash
mysql -u root -p --default-character-set=utf8mb4 < sql/init.sql
```
脚本将创建数据库 `java_ai_assistant` 及 6 张核心表（`sys_user`、`study_plan`、`study_task`、`chat_session`、`plan_draft`、`focus_session`），并预置演示账号 `demo / 123456`。

### 2.3 配置大模型与数据库环境变量（安全规范）
> **安全红线**：请勿将任何真实 API Key 或数据库密码写入 `application.yml`、源码或 Git 提交中！

复制根目录 `.env.example` 为 `.env`（`.env` 已在 `.gitignore` 中忽略）：
```env
# 主模型：阿里云百炼 OpenAI 兼容协议
LLM_API_KEY=你的百炼API_Key
LLM_BASE_URL=https://ws-fc0kv4ztly8ubeuv.cn-beijing.maas.aliyuncs.com/compatible-mode/v1
LLM_MODEL=qwen3.7-plus

# 可选跨平台兜底回退：DeepSeek
DEEPSEEK_API_KEY=
DEEPSEEK_BASE_URL=https://api.deepseek.com/v1
DEEPSEEK_MODEL=deepseek-chat

# MySQL 9.4 配置
DB_HOST=localhost
DB_PORT=3306
DB_NAME=java_ai_assistant
DB_USERNAME=root
DB_PASSWORD=你的MySQL密码

# JWT 签名密钥（长度 >= 32 字节）
JWT_SECRET=java-ai-assistant-local-dev-jwt-secret-key-2026
```

---

## 三、启动与演示步骤

### 3.1 启动后端（端口 8080）
双击运行 `start-backend.bat`（自动安装 `common-api` 并启动 `assistant-service`），或在已切换 JDK 21 的终端中运行：
```bash
mvn -pl common-api -am -DskipTests install
mvn -pl assistant-service spring-boot:run
```
- 后端健康检查：`http://localhost:8080/api/health`
- Knife4j OpenAPI3 接口文档：`http://localhost:8080/doc.html`

### 3.2 启动前端（端口 3000）
双击运行 `start-frontend.bat`，或在终端中运行：
```bash
cd frontend
npm install
npm run dev
```
打开浏览器访问：`http://localhost:3000`

### 3.3 完整演示脚本（对应三大必测案例 + 特色功能）
1. **登录**：点击「一键体验演示账号（demo / 123456）」进入类 Muse 双栏工作台。
2. **案例 1（生成计划）**：在左侧输入 `下周考Java，工作日每天只有45分钟`，观察 AI 基于《Java 课程复习大纲》生成草稿卡片、每日用时校验标签（工作日 ≤ 45 分钟），点击任意任务上的「资料出处章节」徽章弹出右侧原文对照抽屉。
3. **案例 2（修改与确认）**：在确认前打开右上角「审计日志 / schedule.txt」抽屉，确认 `schedule.txt` 尚未写入该计划；接着在左侧输入 `周五有事，把练习移到周六`，核对草稿变更后点击「确认写入日程 (schedule.txt)」，再打开抽屉查看 `schedule.txt` 与 `assistant-audit.txt`。
4. **案例 3（进度、逾期提醒与重启恢复）**：在右侧勾选完成某项任务，开启单任务「专注计时器」并保存记录；验证逾期任务高亮、重启后端后控制台自动打印逾期提醒并完整恢复数据库状态。
5. **特色功能展示**：点击「一键智能重排」查看 Before/After Diff 对比并确认应用；点击「导出日历 (.ics)」下载标准日历文件；切换至「可视化学习仪表盘」查看 13 章复习覆盖率与每日用时统计。

---

## 四、运行自动化测试

在 JDK 21 环境下执行全量 JUnit 5 单元与集成测试：
```bash
mvn test
```

---

## 五、相关文档

- 总体架构与分阶段规划：[docs/PROJECT_PLAN.md](docs/PROJECT_PLAN.md)
- 三大必测案例测试记录：[docs/TEST_CASES_RECORD.md](docs/TEST_CASES_RECORD.md)
- 实验报告写作大纲与答辩 Q&A：[docs/REPORT_AND_DEFENSE_GUIDE.md](docs/REPORT_AND_DEFENSE_GUIDE.md)
