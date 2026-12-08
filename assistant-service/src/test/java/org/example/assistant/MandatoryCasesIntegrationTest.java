package org.example.assistant;

import com.alibaba.fastjson2.JSON;
import org.example.assistant.ai.PlanValidator;
import org.example.assistant.ai.tools.LocalScheduleTool;
import org.example.assistant.dto.AuthDtos;
import org.example.assistant.dto.FeatureDtos;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.entity.PlanDraft;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.io.CourseMaterialLoader;
import org.example.assistant.io.LocalScheduleFileManager;
import org.example.assistant.mapper.PlanDraftMapper;
import org.example.assistant.mapper.StudyTaskMapper;
import org.example.assistant.runner.OverdueStartupRunner;
import org.example.assistant.service.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 三大必测案例 + 确认门禁反向防御 + 三大特色功能集成测试（直连本机 MySQL 9.4 与阿里云百炼 qwen3.7-plus）
 */
@SpringBootTest
class MandatoryCasesIntegrationTest {

    @BeforeAll
    static void loadDotEnvForTests() {
        Path[] candidates = new Path[]{Paths.get(".env"), Paths.get("..", ".env")};
        for (Path path : candidates) {
            if (Files.isRegularFile(path)) {
                try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                        int idx = trimmed.indexOf('=');
                        if (idx > 0) {
                            String k = trimmed.substring(0, idx).trim();
                            String v = trimmed.substring(idx + 1).trim();
                            if (System.getenv(k) == null && System.getProperty(k) == null) {
                                System.setProperty(k, v);
                            }
                        }
                    }
                } catch (IOException ignored) {
                }
                break;
            }
        }
    }

    @Autowired private AuthService authService;
    @Autowired private ChatOrchestratorService chatOrchestratorService;
    @Autowired private LocalScheduleTool localScheduleTool;
    @Autowired private PlanValidator planValidator;
    @Autowired private CourseMaterialLoader courseMaterialLoader;
    @Autowired private LocalScheduleFileManager scheduleFileManager;
    @Autowired private AuditLogService auditLogService;
    @Autowired private PlanService planService;
    @Autowired private TaskService taskService;
    @Autowired private RescheduleService rescheduleService;
    @Autowired private DashboardAndFocusService dashboardAndFocusService;
    @Autowired private OverdueStartupRunner overdueStartupRunner;
    @Autowired private PlanDraftMapper planDraftMapper;
    @Autowired private StudyTaskMapper studyTaskMapper;

    @Test
    @DisplayName("必测案例 1 + 2 + 3 全链路端到端验证（含未确认拦截门禁、智能重排与日志脱敏）")
    void shouldPassAllThreeMandatoryTestCasesEndToEnd() {
        // 0. 使用演示账号登录
        AuthDtos.AuthResponse auth = authService.demoLogin();
        Long userId = auth.getUser().getId();
        assertNotNull(auth.getToken());

        // ============================================================
        // 必测案例 1：生成计划（输入：下周考Java，工作日每天只有45分钟）
        // ============================================================
        PlanDtos.ChatSessionVO session = chatOrchestratorService.createSession(userId, "自动化验收测试会话");
        PlanDtos.ChatMessageResponse case1Resp = chatOrchestratorService.handleUserMessage(
                userId, session.getId(), "下周考Java，工作日每天只有45分钟");

        assertNotNull(case1Resp.getDraft(), "案例 1 应成功生成待确认计划草稿");
        assertEquals("DRAFT", case1Resp.getDraft().getConfirmationStatus(), "生成后草稿必须处于 DRAFT 状态");
        assertTrue(case1Resp.getDraft().getValidationPassed(), "生成的计划必须通过 Java PlanValidator 校验");

        CourseMaterialLoader.CourseDocument materialDoc = courseMaterialLoader.loadCurrentMaterial();
        PlanValidator.ValidationResult check1 = planValidator.validate(case1Resp.getDraft().getPayload(), materialDoc);
        assertTrue(check1.isPassed(), "案例 1 每日时长与课程资料出处必须逐条合法: " + check1.getErrors());
        for (Map.Entry<String, Integer> entry : check1.getDailyTotals().entrySet()) {
            LocalDate d = LocalDate.parse(entry.getKey());
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) {
                assertTrue(entry.getValue() <= 45, "工作日 " + d + " 总用时 " + entry.getValue() + " 不得超过 45 分钟");
            }
        }

        // ============================================================
        // 必测案例 2：修改与确认（周五有事，把练习移到周六 + 确认门禁校验）
        // ============================================================
        // 准备一份明确包含“周五练习”的待确认草稿，确保精准测试周五->周六迁移
        LocalDate nextFriday = LocalDate.now();
        while (nextFriday.getDayOfWeek() != DayOfWeek.FRIDAY) {
            nextFriday = nextFriday.plusDays(1);
        }
        LocalDate nextSaturday = nextFriday.plusDays(1);

        PlanDtos.PlanDraftPayload case2Seed = PlanDtos.PlanDraftPayload.builder()
                .title("Java 期末考试冲刺计划（测例2）")
                .goalSummary("下周考Java，工作日每天45分钟")
                .examDate(nextSaturday.plusDays(2).toString())
                .weekdayLimitMin(45)
                .weekendLimitMin(90)
                .materialName("java-review-outline.txt")
                .tasks(List.of(
                        PlanDtos.TaskDraftItem.builder()
                                .taskName("复习 Java 集合框架核心概念")
                                .taskDate(nextFriday.minusDays(1).toString())
                                .estimatedMinutes(40)
                                .sourceChapter("第九章 数据结构")
                                .sourceDetail("List、Set、Map 的特点、遍历与泛型应用")
                                .build(),
                        PlanDtos.TaskDraftItem.builder()
                                .taskName("Java I/O 与异常关闭综合练习")
                                .taskDate(nextFriday.toString())
                                .estimatedMinutes(45)
                                .sourceChapter("第十章 I/O")
                                .sourceDetail("字节流与字符流、缓冲流及 try-with-resources 文本读写")
                                .build(),
                        PlanDtos.TaskDraftItem.builder()
                                .taskName("多线程与同步机制复习")
                                .taskDate(nextSaturday.toString())
                                .estimatedMinutes(45)
                                .sourceChapter("第十一章 线程")
                                .sourceDetail("Thread、Runnable、synchronized、wait 与 notify")
                                .build()
                ))
                .build();
        assertTrue(planValidator.validate(case2Seed, materialDoc).isPassed());

        PlanDraft seededDraft = planDraftMapper.selectById(case1Resp.getDraft().getId());
        seededDraft.setDraftPayloadJson(JSON.toJSONString(case2Seed));
        seededDraft.setValidationPassed(1);
        seededDraft.setConfirmationStatus("DRAFT");
        planDraftMapper.updateById(seededDraft);

        // 2a. 发送自然语言修改指令
        PlanDtos.ChatMessageResponse case2ModResp = chatOrchestratorService.handleUserMessage(
                userId, session.getId(), "周五有事，把练习移到周六");
        assertNotNull(case2ModResp.getDraft());
        assertEquals("DRAFT", case2ModResp.getDraft().getConfirmationStatus(), "修改后仍应为 DRAFT，未写入日程");

        boolean movedToSaturday = case2ModResp.getDraft().getPayload().getTasks().stream()
                .anyMatch(t -> t.getTaskName().contains("练习") && nextSaturday.toString().equals(t.getTaskDate()));
        assertTrue(movedToSaturday, "案例 2：周五的练习任务必须成功移动到周六 " + nextSaturday);

        // 2b. 安全门禁反向测试：未确认直接调用 LocalScheduleTool 必须被拒绝
        assertThrows(IllegalStateException.class,
                () -> localScheduleTool.writeScheduleToLocalFile(seededDraft.getId(), "fake-token"),
                "未确认的草稿调用 LocalScheduleTool 必须被安全门禁拒绝！");

        // 2c. 明确确认后通过 LangChain4j LocalScheduleTool 落库并写 schedule.txt
        PlanDtos.ChatMessageResponse confirmResp = chatOrchestratorService.confirmDraft(userId, seededDraft.getId());
        assertTrue(confirmResp.isPlanUpdated());

        String scheduleText = scheduleFileManager.readScheduleText();
        assertTrue(scheduleText.contains(nextSaturday.toString()), "确认后本地 schedule.txt 必须包含周六日期");
        assertTrue(scheduleText.contains("练习"), "确认后本地 schedule.txt 必须包含迁移后的练习任务");

        // ============================================================
        // 必测案例 3：进度管理、逾期提醒（仅提醒逾期未完成）+ 特色功能验证
        // ============================================================
        PlanDtos.PlanWithTasksVO activePlan = planService.getActivePlanWithTasks(userId);
        assertNotNull(activePlan.getPlan());
        assertEquals(3, activePlan.getTasks().size());

        StudyTask taskDone = activePlan.getTasks().get(0);
        StudyTask taskOverdue = activePlan.getTasks().get(1);
        StudyTask taskFuture = activePlan.getTasks().get(2);

        // 构造：1 项已完成（即使日期在过去）、1 项逾期未完成、1 项未来未完成
        taskDone.setTaskDate(LocalDate.now().minusDays(3));
        studyTaskMapper.updateById(taskDone);
        taskService.updateTaskStatus(userId, taskDone.getId(), "DONE");

        taskOverdue.setTaskDate(LocalDate.now().minusDays(2));
        studyTaskMapper.updateById(taskOverdue);

        taskFuture.setTaskDate(LocalDate.now().plusDays(3));
        studyTaskMapper.updateById(taskFuture);

        // 模拟启动巡检与接口逾期查询
        List<StudyTask> overdueFromService = taskService.getOverdueTasks(userId);
        assertEquals(1, overdueFromService.size(), "逾期列表应仅包含 1 项逾期未完成任务");
        assertEquals(taskOverdue.getId(), overdueFromService.get(0).getId());

        List<StudyTask> overdueFromRunner = overdueStartupRunner.checkAndPrintOverdueTasks();
        assertTrue(overdueFromRunner.stream().anyMatch(t -> t.getId().equals(taskOverdue.getId())));
        assertFalse(overdueFromRunner.stream().anyMatch(t -> t.getId().equals(taskDone.getId())), "已完成任务不得出现在逾期提醒中");
        assertFalse(overdueFromRunner.stream().anyMatch(t -> t.getId().equals(taskFuture.getId())), "未到期任务不得出现在逾期提醒中");

        // 特色功能 3：专注计时 + 仪表盘统计
        FeatureDtos.FocusRecordRequest focusReq = new FeatureDtos.FocusRecordRequest();
        focusReq.setDurationMinutes(25);
        focusReq.setNote("完成集合框架重点复习");
        focusReq.setMarkTaskDone(false);
        StudyTask updatedFocus = dashboardAndFocusService.recordFocusSession(userId, taskFuture.getId(), focusReq);
        assertEquals(25, updatedFocus.getActualMinutes());

        FeatureDtos.DashboardSummaryVO summary = dashboardAndFocusService.getDashboardSummary(userId);
        assertTrue(summary.isHasActivePlan());
        assertEquals(1, summary.getDoneTasks());
        assertEquals(1, summary.getOverdueTasks());
        assertEquals(25, summary.getTotalActualMinutes());

        // 特色功能 1：智能逾期重排预览（确认前不改原计划）-> 确认应用
        PlanDtos.PlanDraftVO rescheduleDraft = rescheduleService.previewReschedule(userId, activePlan.getPlan().getId(), session.getId());
        assertEquals("RESCHEDULE", rescheduleDraft.getDraftType());
        assertEquals("DRAFT", rescheduleDraft.getConfirmationStatus());
        assertEquals(LocalDate.now().minusDays(2), studyTaskMapper.selectById(taskOverdue.getId()).getTaskDate(),
                "重排确认前不得修改原任务日期！");

        chatOrchestratorService.confirmDraft(userId, rescheduleDraft.getId());
        StudyTask rescheduledTask = studyTaskMapper.selectById(taskOverdue.getId());
        assertFalse(rescheduledTask.getTaskDate().isBefore(LocalDate.now()), "确认重排后原逾期任务日期应 >= 今天");

        // 最终审计日志安全检查：包含核心操作且 0 密钥泄露
        List<String> auditLogs = auditLogService.readRecentLogs(200);
        String allLogs = String.join("\n", auditLogs);
        assertTrue(allLogs.contains("PLAN_GENERATE"));
        assertTrue(allLogs.contains("PLAN_MODIFY"));
        assertTrue(allLogs.contains("PLAN_CONFIRM"));
        assertTrue(allLogs.contains("SCHEDULE_WRITE"));
        assertTrue(allLogs.contains("TASK_STATUS_UPDATE"));
        assertTrue(allLogs.contains("OVERDUE_REMINDER"));
        assertFalse(allLogs.contains("sk-"), "安全红线：审计日志严禁包含任何 API Key！");
    }
}
