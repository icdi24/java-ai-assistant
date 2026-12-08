package org.example.assistant.runner;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.mapper.StudyPlanMapper;
import org.example.assistant.mapper.StudyTaskMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 程序启动巡检器：
 * Spring Boot 启动完成后自动扫描数据库中 ACTIVE 计划下的逾期未完成任务（task_date < today && status != DONE），
 * 在后端控制台输出醒目的格式化逾期提醒，并写入 OVERDUE_REMINDER 审计日志。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OverdueStartupRunner implements ApplicationRunner {

    private final StudyPlanMapper studyPlanMapper;
    private final StudyTaskMapper studyTaskMapper;
    private final AuditLogService auditLogService;

    @Override
    public void run(ApplicationArguments args) {
        checkAndPrintOverdueTasks();
    }

    public List<StudyTask> checkAndPrintOverdueTasks() {
        List<StudyPlan> activePlans = studyPlanMapper.selectList(new LambdaQueryWrapper<StudyPlan>()
                .eq(StudyPlan::getStatus, "ACTIVE"));
        if (activePlans.isEmpty()) {
            log.info("[启动巡检] 当前暂无已确认的活跃学习计划。");
            return List.of();
        }

        List<Long> activePlanIds = activePlans.stream().map(StudyPlan::getId).toList();
        LocalDate today = LocalDate.now();

        List<StudyTask> overdueTasks = studyTaskMapper.selectList(new LambdaQueryWrapper<StudyTask>()
                .in(StudyTask::getPlanId, activePlanIds)
                .ne(StudyTask::getStatus, "DONE")
                .lt(StudyTask::getTaskDate, today)
                .orderByAsc(StudyTask::getTaskDate)
                .orderByAsc(StudyTask::getSortOrder));

        if (overdueTasks.isEmpty()) {
            log.info("[启动巡检] 检查完成（今日 {}）：所有已确认学习任务均无逾期未完成项。", today);
            auditLogService.record("OVERDUE_REMINDER", null, "OK",
                    "启动巡检完成（" + today + "）：无逾期未完成任务");
            return overdueTasks;
        }

        StringBuilder banner = new StringBuilder();
        banner.append("\n============================================================\n");
        banner.append("  [AI 任务助理 · 启动逾期提醒] 检测日期：").append(today).append("\n");
        banner.append("  发现 ").append(overdueTasks.size()).append(" 项逾期未完成任务（已完成与未到期任务不提醒）：\n");
        banner.append("------------------------------------------------------------\n");
        for (StudyTask t : overdueTasks) {
            banner.append(String.format("  - [%s] %s（预计 %d 分钟 | 出处：%s | 用户ID=%d）\n",
                    t.getTaskDate(), t.getTaskName(), t.getEstimatedMinutes(), t.getSourceChapter(), t.getUserId()));
        }
        banner.append("  建议：打开工作台点击「一键智能重排」或在对话中输入“帮我重排逾期任务”。\n");
        banner.append("============================================================");
        log.warn("{}", banner);

        String summary = overdueTasks.stream()
                .map(t -> t.getTaskDate() + ":" + t.getTaskName())
                .collect(Collectors.joining("; "));
        auditLogService.record("OVERDUE_REMINDER", null, "ALERT",
                String.format("启动巡检发现 %d 项逾期未完成任务 -> %s", overdueTasks.size(), summary));

        return overdueTasks;
    }
}
