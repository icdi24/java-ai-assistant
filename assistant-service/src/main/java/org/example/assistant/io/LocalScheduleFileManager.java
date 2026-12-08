package org.example.assistant.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.config.StorageProperties;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.springframework.stereotype.Service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 本地普通文本日程文件管理器（./data/schedules/schedule.txt）
 * - 仅在用户明确确认后由 LocalScheduleTool 或任务状态同步调用写入；
 * - 使用 UTF-8 字符缓冲流 + try-with-resources 安全落盘。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalScheduleFileManager {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final StorageProperties storageProperties;

    public synchronized Path writeSchedule(StudyPlan plan, List<StudyTask> tasks) {
        Path schedulePath = storageProperties.resolveSchedulePath();
        try {
            Files.createDirectories(schedulePath.getParent());
            String content = renderScheduleText(plan, tasks);
            try (BufferedWriter writer = Files.newBufferedWriter(schedulePath, StandardCharsets.UTF_8)) {
                writer.write(content);
            }
            log.info("已更新本地日程文件: {}（任务数: {}）", schedulePath, tasks.size());
            return schedulePath;
        } catch (IOException e) {
            throw new IllegalStateException("写入本地日程文件失败: " + schedulePath, e);
        }
    }

    public synchronized String readScheduleText() {
        Path schedulePath = storageProperties.resolveSchedulePath();
        if (!Files.exists(schedulePath)) {
            return "";
        }
        try {
            return Files.readString(schedulePath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取本地日程文件失败: " + schedulePath, e);
        }
    }

    public String renderScheduleText(StudyPlan plan, List<StudyTask> tasks) {
        StringBuilder sb = new StringBuilder();
        sb.append("============================================================\n");
        sb.append("个人 AI 任务助理 —— 已确认学习日程\n");
        sb.append("============================================================\n");
        sb.append("计划名称：").append(plan.getTitle()).append("\n");
        sb.append("学习目标：").append(plan.getGoalSummary()).append("\n");
        sb.append("目标日期：").append(plan.getExamDate()).append("\n");
        sb.append("时长限制：工作日 <= ").append(plan.getWeekdayLimitMin())
                .append(" 分钟/天，周末 <= ").append(plan.getWeekendLimitMin()).append(" 分钟/天\n");
        sb.append("参考资料：").append(plan.getMaterialName()).append("\n");
        sb.append("更新时间：").append(LocalDateTime.now().format(TS_FMT)).append("\n");
        sb.append("------------------------------------------------------------\n");

        Map<LocalDate, List<StudyTask>> grouped = tasks.stream()
                .sorted(Comparator.comparing(StudyTask::getTaskDate)
                        .thenComparing(t -> t.getSortOrder() != null ? t.getSortOrder() : 0)
                        .thenComparing(t -> t.getId() != null ? t.getId() : 0L))
                .collect(Collectors.groupingBy(StudyTask::getTaskDate, TreeMap::new, Collectors.toList()));

        for (Map.Entry<LocalDate, List<StudyTask>> entry : grouped.entrySet()) {
            LocalDate date = entry.getKey();
            List<StudyTask> dayTasks = entry.getValue();
            int dayTotal = dayTasks.stream().mapToInt(StudyTask::getEstimatedMinutes).sum();
            sb.append("\n[").append(date).append(" ").append(toChineseWeek(date.getDayOfWeek()))
                    .append("] 当日预计总用时：").append(dayTotal).append(" 分钟\n");
            for (StudyTask task : dayTasks) {
                String mark = "DONE".equalsIgnoreCase(task.getStatus()) ? "[已完成]" : "[待完成]";
                sb.append("  ").append(mark).append(" ")
                        .append(task.getTaskName())
                        .append("（预计 ").append(task.getEstimatedMinutes()).append(" 分钟");
                if (task.getActualMinutes() != null && task.getActualMinutes() > 0) {
                    sb.append("，实记 ").append(task.getActualMinutes()).append(" 分钟");
                }
                sb.append("）\n");
                sb.append("       出处：").append(task.getSourceChapter())
                        .append(" | ").append(task.getSourceDetail()).append("\n");
            }
        }
        sb.append("\n============================================================\n");
        return sb.toString();
    }

    private String toChineseWeek(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "周一";
            case TUESDAY -> "周二";
            case WEDNESDAY -> "周三";
            case THURSDAY -> "周四";
            case FRIDAY -> "周五";
            case SATURDAY -> "周六";
            case SUNDAY -> "周日";
        };
    }
}
