package org.example.assistant.service;

import lombok.RequiredArgsConstructor;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.mapper.StudyPlanMapper;
import org.example.common.result.BizException;
import org.example.common.result.ResultCode;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 特色功能二：纯 Java 标准 iCalendar (RFC 5545) .ics 日历导出服务
 * - 自动按工作日（20:00 起）与周末（10:00 起）错峰排布同日多任务的 DTSTART / DTEND；
 * - 完整写入 UID / DTSTAMP / DTSTART / DTEND / SUMMARY / DESCRIPTION / STATUS，可直接导入系统日历、手机或飞书。
 */
@Service
@RequiredArgsConstructor
public class IcsExportService {

    private static final DateTimeFormatter ICS_LOCAL_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter ICS_UTC_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    private final StudyPlanMapper studyPlanMapper;
    private final PlanService planService;
    private final AuditLogService auditLogService;

    public String exportPlanToIcs(Long userId, Long planId) {
        StudyPlan plan = studyPlanMapper.selectById(planId);
        if (plan == null || !plan.getUserId().equals(userId)) {
            throw new BizException(ResultCode.NOT_FOUND.getCode(), "学习计划不存在或无权导出");
        }
        List<StudyTask> tasks = planService.getTasksByPlanId(plan.getId());
        String ics = buildIcsContent(plan, tasks);
        auditLogService.record("ICS_EXPORT", userId, "SUCCESS",
                String.format("导出标准 .ics 日历文件 planId=%d, title=%s, events=%d",
                        plan.getId(), plan.getTitle(), tasks.size()));
        return ics;
    }

    public String buildIcsContent(StudyPlan plan, List<StudyTask> tasks) {
        StringBuilder sb = new StringBuilder();
        String dtStamp = ZonedDateTime.now(ZoneOffset.UTC).format(ICS_UTC_FMT);

        sb.append("BEGIN:VCALENDAR\r\n");
        sb.append("VERSION:2.0\r\n");
        sb.append("PRODID:-//JavaAIAssistant//StudyPlanCalendar 1.0//CN\r\n");
        sb.append("CALSCALE:GREGORIAN\r\n");
        sb.append("METHOD:PUBLISH\r\n");
        sb.append("X-WR-CALNAME:").append(escapeIcsText(plan.getTitle())).append("\r\n");
        sb.append("X-WR-TIMEZONE:Asia/Shanghai\r\n");

        Map<LocalDate, LocalTime> nextStartByDate = new HashMap<>();

        for (StudyTask task : tasks) {
            LocalDate date = task.getTaskDate();
            boolean isWeekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
            LocalTime startTime = nextStartByDate.getOrDefault(date,
                    isWeekend ? LocalTime.of(10, 0) : LocalTime.of(20, 0));
            int duration = task.getEstimatedMinutes() != null && task.getEstimatedMinutes() > 0
                    ? task.getEstimatedMinutes() : 30;

            LocalDateTime dtStart = LocalDateTime.of(date, startTime);
            LocalDateTime dtEnd = dtStart.plusMinutes(duration);
            nextStartByDate.put(date, startTime.plusMinutes(duration + 5));

            String statusLabel = "DONE".equalsIgnoreCase(task.getStatus()) ? "已完成" : "待完成";
            String desc = String.format("计划：%s\\n出处章节：%s\\n知识点：%s\\n预计用时：%d 分钟\\n当前状态：%s",
                    plan.getTitle(), task.getSourceChapter(), task.getSourceDetail(), duration, statusLabel);

            sb.append("BEGIN:VEVENT\r\n");
            sb.append("UID:task-").append(task.getId() != null ? task.getId() : System.nanoTime())
                    .append("@java-ai-assistant.local\r\n");
            sb.append("DTSTAMP:").append(dtStamp).append("\r\n");
            sb.append("DTSTART;TZID=Asia/Shanghai:").append(dtStart.format(ICS_LOCAL_FMT)).append("\r\n");
            sb.append("DTEND;TZID=Asia/Shanghai:").append(dtEnd.format(ICS_LOCAL_FMT)).append("\r\n");
            sb.append("SUMMARY:").append(escapeIcsText(task.getTaskName())).append("\r\n");
            sb.append("DESCRIPTION:").append(escapeIcsText(desc)).append("\r\n");
            sb.append("STATUS:").append("DONE".equalsIgnoreCase(task.getStatus()) ? "COMPLETED" : "CONFIRMED").append("\r\n");
            sb.append("END:VEVENT\r\n");
        }

        sb.append("END:VCALENDAR\r\n");
        return sb.toString();
    }

    private String escapeIcsText(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace("\\\\n", "\\n");
    }
}
