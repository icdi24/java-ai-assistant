# 三大必测案例与特色功能测试验收记录

> **测试日期**：2026-12-08
> **测试环境**：Windows 11 · JDK 21 (`21.0.12.1`) · Spring Boot 3.2.5 · LangChain4j 1.0.0 GA · MySQL 9.4 (`java_ai_assistant`) · 阿里云百炼 OpenAI 兼容节点 (`qwen3.7-plus`)
> **自动化测试套件**：`mvn test`（`CourseMaterialAndValidatorTest`、`AuditLogAndIcsExportTest`、`MandatoryCasesIntegrationTest`）共 5 项测试 **全部通过（5/5 PASS，0 Failures，0 Errors）**

---

## 一、必测案例 1：读取课程资料并生成计划

- **测试日期**：2026-12-08
- **准备步骤**：
  1. 确认 `data/materials/java-review-outline.txt`（拷贝自《202601-JavaPD-课程作业-参考文件.txt》）已加载，共解析 13 章（小文档全量结构化注入模式）。
  2. 使用演示账号 `demo` 登录并新建对话会话。
- **测试输入**：`下周考Java，工作日每天只有45分钟`
- **预期结果**：
  1. 模型结合课程资料生成包含任务名称、日期、预计用时、资料出处章节与知识点的结构化计划草稿；
  2. Java 侧 `PlanValidator` 校验所有工作日任务总用时严格 `<= 45` 分钟，且每项任务的 `sourceChapter` 与 `sourceDetail` 在大纲中逐条可查；
  3. 确认前草稿仅保存在 `plan_draft`（`confirmation_status = 'DRAFT'`），不写入 `study_task` 和本地 `schedule.txt`；
  4. 本地审计日志 `data/logs/assistant-audit.txt` 记录 `PLAN_GENERATE` 且不含任何 API Key。
- **实际结果（PASS）**：
  - 首次生成时模型将 `2026-12-14`（工作日）安排为 90 分钟，`PlanValidator` 精准拦截并自动触发修复重试；重试后生成 8 项任务，全部工作日总时长严格 `<= 45` 分钟、全部章节与知识点逐条可查，`validationPassed = true`，状态为 `DRAFT`。
  - 审计日志实录：
    ```text
    [2026-12-08 14:32:34] [OP=PLAN_GENERATE] [USER=1] [RESULT=SUCCESS] 生成计划草稿 draftId=4, examDate=2026-12-15, weekdayLimit=45, tasks=8, validationPassed=true（未确认，未写入日程文件）
    ```

---

## 二、必测案例 2：多轮自然语言修改与确认门禁

- **测试日期**：2026-12-08
- **准备步骤**：
  1. 准备包含「周五（2026-12-11）Java I/O 与异常关闭综合练习（45 分钟）」的待确认草稿（`DRAFT` 状态）。
  2. 核查此时 `data/schedules/schedule.txt` 与 MySQL `study_task` 表中均不存在该未确认计划。
- **测试输入**：
  1. 第一步输入自然语言修改指令：`周五有事，把练习移到周六`
  2. 第二步反向安全测试：在未确认状态下尝试直接调用 `LocalScheduleTool.writeScheduleToLocalFile(draftId, "fake-token")`
  3. 第三步显式确认计划草稿（`POST /api/drafts/{draftId}/confirm`）
- **预期结果**：
  1. 修改后草稿中“Java I/O 与异常关闭综合练习”日期变更为周六（`2026-12-12`），且周六总时长不超过周末上限（90 分钟）；
  2. 确认前本地 `schedule.txt` 与 `study_task` 均无该计划；未确认直接调用 Tool 被拒绝并抛出 `IllegalStateException`；
  3. 确认后签发一次性 UUID `confirmToken`，经 `LocalScheduleTool` 强校验确认状态后事务写入 MySQL 与本地 `data/schedules/schedule.txt`，且日期为正确的周六；
  4. 审计日志依次记录 `PLAN_MODIFY`、`SCHEDULE_WRITE_DENIED`、`PLAN_CONFIRM`、`SCHEDULE_WRITE`。
- **实际结果（PASS）**：
  - 修改后该练习准确移动至 `2026-12-12`（周六），草稿保持 `DRAFT`。
  - 未确认直接调用 `LocalScheduleTool` 被安全门禁拦截并记录 `SCHEDULE_WRITE_DENIED`。
  - 显式确认后事务落库 `study_plan` / `study_task` 并生成 `data/schedules/schedule.txt`，包含周六迁移后的任务与资料出处。
  - 审计日志实录：
    ```text
    [2026-12-08 14:32:47] [OP=PLAN_MODIFY] [USER=1] [RESULT=SUCCESS] 修改草稿 draftId=4, request=周五有事，把练习移到周六, summary=将原定于周五（2026-12-11）的 Java I/O 练习任务移动至周六（2026-12-12）。周六总时长调整为 90 分钟，未超过周末限额。（仍为 DRAFT，未写入日程文件）
    [2026-12-08 14:32:47] [OP=SCHEDULE_WRITE_DENIED] [USER=1] [RESULT=REJECTED] 未确认的草稿试图写入本地日程 draftId=4, status=DRAFT
    [2026-12-08 14:32:49] [OP=PLAN_CONFIRM] [USER=1] [RESULT=SUCCESS] 确认新学习计划 planId=1, draftId=4, title=Java 期末考试冲刺计划（测例2）, tasks=3
    [2026-12-08 14:32:49] [OP=SCHEDULE_WRITE] [USER=1] [RESULT=SUCCESS] 通过 LocalScheduleTool 写入本地日程 file=schedule.txt, planId=1, taskCount=3
    ```

---

## 三、必测案例 3：进度管理、重启恢复与逾期提醒

- **测试日期**：2026-12-08
- **准备步骤**：
  1. 在已确认计划（`planId=1`）中构造 3 项任务：
     - 任务 1（`2026-12-05`）：调用 `PATCH /api/tasks/{id}/status` 标记为 `DONE`（过去日期但已完成）；
     - 任务 2（`2026-12-06`）：保持 `PENDING`（逾期且未完成）；
     - 任务 3（`2026-12-11`）：保持 `PENDING`（未来未到期）。
  2. 触发 `OverdueStartupRunner` 巡检并启动独立 Spring Boot 进程验证重启恢复。
- **预期结果**：
  1. 重启后端后，通过 `/api/plans/active` 可从 MySQL 准确恢复全部 3 项任务及其完成状态；
  2. 启动控制台逾期提醒与 `/api/tasks/overdue` **仅提醒任务 2（2026-12-06 逾期未完成）**，不包含已完成的任务 1 和未到期的任务 3；
  3. 审计日志记录 `TASK_STATUS_UPDATE` 与 `OVERDUE_REMINDER`，且全程零 API Key 泄露。
- **实际结果（PASS）**：
  - `OverdueStartupRunner` 控制台准确输出 1 条逾期未完成提醒（仅任务 2），独立 JVM 重启后 `/api/plans/active` 完整恢复 3 项任务及专注记录。
  - 审计日志实录：
    ```text
    [2026-12-08 14:32:49] [OP=TASK_STATUS_UPDATE] [USER=1] [RESULT=SUCCESS] taskId=1, name=复习 Java 集合框架核心概念, PENDING -> DONE
    [2026-12-08 14:32:49] [OP=OVERDUE_REMINDER] [USER=SYSTEM] [RESULT=ALERT] 启动巡检发现 1 项逾期未完成任务 -> 2026-12-06:Java I/O 与异常关闭综合练习
    ```

---

## 四、三大特色功能与安全专项测试结果

| 测试项 | 校验内容 | 测试结果 |
|---|---|---|
| **特色功能 1：智能逾期重排** | 预览生成 `RESCHEDULE` Diff 提案前不改原计划；确认后将 `2026-12-06` 逾期任务顺延至 `2026-12-08` 并刷新 `schedule.txt` | **PASS** |
| **特色功能 2：标准 `.ics` 导出** | 校验 RFC 5545 格式（`BEGIN:VCALENDAR` / `VEVENT` / `DTSTART` / `DTEND` / `SUMMARY` / `END:VCALENDAR`）与 HTTP 200 下载 | **PASS** |
| **特色功能 3：仪表盘 + 专注计时** | 提交 25 分钟专注记录，累加 `actual_minutes = 25`，仪表盘返回准确完成率与 13 章覆盖统计 | **PASS** |
| **大文档 BM25 检索** | `CourseMaterialLoader.searchChaptersByBm25` 检索 `"JDBC PreparedStatement 事务"` 排第一命中第十三章 | **PASS** |
| **密钥脱敏与安全扫描** | `AuditLogService` 过滤 `sk-*`、`Bearer *`、`password=`；全仓与日志扫描 0 真实密钥泄露 | **PASS** |
