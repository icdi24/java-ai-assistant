package org.example.assistant.service;

import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.FeatureDtos;
import org.example.assistant.entity.FocusSession;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.io.CourseMaterialLoader;
import org.example.assistant.mapper.FocusSessionMapper;
import org.example.assistant.mapper.StudyPlanMapper;
import org.example.assistant.mapper.StudyTaskMapper;
import org.example.common.result.BizException;
import org.example.common.result.ResultCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 特色功能三：学习进度可视化仪表盘统计 + 单任务专注计时记录服务
 */
@Service
@RequiredArgsConstructor
public class DashboardAndFocusService {

    private final PlanService planService;
    private final StudyTaskMapper studyTaskMapper;
    private final StudyPlanMapper studyPlanMapper;
    private final FocusSessionMapper focusSessionMapper;
    private final CourseMaterialLoader courseMaterialLoader;
    private final AuditLogService auditLogService;

    @Transactional(rollbackFor = Exception.class)
    public StudyTask recordFocusSession(Long userId, Long taskId, FeatureDtos.FocusRecordRequest req) {
        StudyTask task = studyTaskMapper.selectById(taskId);
        if (task == null || !task.getUserId().equals(userId)) {
            throw new BizException(ResultCode.NOT_FOUND.getCode(), "任务不存在或无权操作");
        }

        LocalDateTime now = LocalDateTime.now();
        FocusSession session = new FocusSession();
        session.setTaskId(taskId);
        session.setUserId(userId);
        session.setDurationMinutes(req.getDurationMinutes());
        session.setEndedAt(now);
        session.setStartedAt(now.minusMinutes(req.getDurationMinutes()));
        session.setNote(req.getNote());
        focusSessionMapper.insert(session);

        int currentActual = task.getActualMinutes() != null ? task.getActualMinutes() : 0;
        task.setActualMinutes(currentActual + req.getDurationMinutes());
        if (Boolean.TRUE.equals(req.getMarkTaskDone())) {
            task.setStatus("DONE");
            task.setCompletedAt(now);
        }
        studyTaskMapper.updateById(task);

        StudyPlan plan = studyPlanMapper.selectById(task.getPlanId());
        if (plan != null && "ACTIVE".equalsIgnoreCase(plan.getStatus())) {
            planService.syncPlanToScheduleFile(plan);
        }

        auditLogService.record("FOCUS_RECORD", userId, "SUCCESS",
                String.format("taskId=%d, name=%s, +%d min (累计 %d min), markDone=%s",
                        taskId, task.getTaskName(), req.getDurationMinutes(),
                        task.getActualMinutes(), Boolean.TRUE.equals(req.getMarkTaskDone())));
        return task;
    }

    public FeatureDtos.DashboardSummaryVO getDashboardSummary(Long userId) {
        StudyPlan plan = planService.getActivePlanEntity(userId);
        if (plan == null) {
            return FeatureDtos.DashboardSummaryVO.builder()
                    .hasActivePlan(false)
                    .chapterProgress(Collections.emptyList())
                    .dailyMinutes(Collections.emptyList())
                    .build();
        }

        List<StudyTask> tasks = planService.getTasksByPlanId(plan.getId());
        CourseMaterialLoader.CourseDocument materialDoc = courseMaterialLoader.loadCurrentMaterial();
        LocalDate today = LocalDate.now();

        int total = tasks.size();
        int done = 0;
        int overdue = 0;
        int totalEst = 0;
        int totalAct = 0;

        Map<LocalDate, int[]> dailyMap = new TreeMap<>();
        for (StudyTask t : tasks) {
            boolean isDone = "DONE".equalsIgnoreCase(t.getStatus());
            if (isDone) {
                done++;
            } else if (t.getTaskDate().isBefore(today)) {
                overdue++;
            }
            int est = t.getEstimatedMinutes() != null ? t.getEstimatedMinutes() : 0;
            int act = t.getActualMinutes() != null ? t.getActualMinutes() : 0;
            totalEst += est;
            totalAct += act;

            int[] pair = dailyMap.computeIfAbsent(t.getTaskDate(), k -> new int[2]);
            pair[0] += est;
            pair[1] += act;
        }

        List<FeatureDtos.ChapterProgressVO> chapterProgressList = new ArrayList<>();
        for (CourseMaterialLoader.CourseChapter ch : materialDoc.getChapters()) {
            int chTotal = 0;
            int chDone = 0;
            int chEst = 0;
            int chAct = 0;
            for (StudyTask t : tasks) {
                if (t.getSourceChapter() != null && (t.getSourceChapter().equals(ch.getFullTitle())
                        || t.getSourceChapter().contains(ch.getChapterLabel()))) {
                    chTotal++;
                    if ("DONE".equalsIgnoreCase(t.getStatus())) {
                        chDone++;
                    }
                    chEst += t.getEstimatedMinutes() != null ? t.getEstimatedMinutes() : 0;
                    chAct += t.getActualMinutes() != null ? t.getActualMinutes() : 0;
                }
            }
            int rate = chTotal > 0 ? (int) Math.round(chDone * 100.0 / chTotal) : 0;
            chapterProgressList.add(FeatureDtos.ChapterProgressVO.builder()
                    .chapterNumber(ch.getChapterNumber())
                    .chapterTitle(ch.getFullTitle())
                    .totalTasks(chTotal)
                    .doneTasks(chDone)
                    .estimatedMinutes(chEst)
                    .actualMinutes(chAct)
                    .completionRate(rate)
                    .build());
        }

        List<FeatureDtos.DailyMinutesVO> dailyMinutes = dailyMap.entrySet().stream()
                .map(e -> FeatureDtos.DailyMinutesVO.builder()
                        .date(e.getKey().toString())
                        .estimatedMinutes(e.getValue()[0])
                        .actualMinutes(e.getValue()[1])
                        .build())
                .toList();

        return FeatureDtos.DashboardSummaryVO.builder()
                .hasActivePlan(true)
                .planTitle(plan.getTitle())
                .examDate(plan.getExamDate().toString())
                .totalTasks(total)
                .doneTasks(done)
                .pendingTasks(total - done)
                .overdueTasks(overdue)
                .completionRate(total > 0 ? (int) Math.round(done * 100.0 / total) : 0)
                .totalEstimatedMinutes(totalEst)
                .totalActualMinutes(totalAct)
                .chapterProgress(chapterProgressList)
                .dailyMinutes(dailyMinutes)
                .build();
    }
}
