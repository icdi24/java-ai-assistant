package org.example.assistant.ai.tools;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.entity.PlanDraft;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.io.LocalScheduleFileManager;
import org.example.assistant.mapper.PlanDraftMapper;
import org.example.assistant.mapper.StudyPlanMapper;
import org.example.assistant.mapper.StudyTaskMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * LangChain4j @Tool：将已确认学习计划写入本地 schedule.txt 并事务落库至 MySQL。
 *
 * 【核心安全门禁】：
 * 工具内部强制检查 plan_draft.confirmation_status == "CONFIRMED" 且 confirmToken 完全匹配。
 * 若绕过用户确认直接调用本工具，将直接拒绝执行、记录安全拦截审计日志，绝不触碰数据库与本地文件！
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalScheduleTool {

    private final PlanDraftMapper planDraftMapper;
    private final StudyPlanMapper studyPlanMapper;
    private final StudyTaskMapper studyTaskMapper;
    private final LocalScheduleFileManager scheduleFileManager;
    private final AuditLogService auditLogService;
    private final Set<String> executedTokens = ConcurrentHashMap.newKeySet();

    public boolean wasTokenExecuted(String confirmToken) {
        return confirmToken != null && executedTokens.contains(confirmToken);
    }

    @Tool("将用户已明确确认的计划草稿或重排方案事务写入 MySQL 数据库并同步输出到本地 schedule.txt 文件。调用前草稿必须处于 CONFIRMED 状态并持有有效 confirmToken。")
    @Transactional(rollbackFor = Exception.class)
    public String writeScheduleToLocalFile(
            @P("待写入的计划草稿ID") Long draftId,
            @P("用户明确确认后签发的一次性确认令牌 confirmToken") String confirmToken) {

        if (draftId == null) {
            auditLogService.record("SCHEDULE_WRITE_DENIED", null, "REJECTED", "缺少 draftId");
            throw new IllegalStateException("拒绝写入：缺少有效的计划草稿 ID");
        }

        PlanDraft draft = planDraftMapper.selectById(draftId);
        if (draft == null) {
            auditLogService.record("SCHEDULE_WRITE_DENIED", null, "REJECTED", "草稿不存在 draftId=" + draftId);
            throw new IllegalStateException("拒绝写入：计划草稿不存在 (draftId=" + draftId + ")");
        }

        // 强制门禁检查 1：必须已通过用户明确确认
        if (!"CONFIRMED".equalsIgnoreCase(draft.getConfirmationStatus())) {
            auditLogService.record("SCHEDULE_WRITE_DENIED", draft.getUserId(), "REJECTED",
                    "未确认的草稿试图写入本地日程 draftId=" + draftId + ", status=" + draft.getConfirmationStatus());
            throw new IllegalStateException("拒绝写入：计划尚未取得用户明确确认（当前状态：" + draft.getConfirmationStatus() + "）");
        }

        // 强制门禁检查 2：一次性确认令牌必须匹配
        if (confirmToken == null || confirmToken.isBlank() || !confirmToken.equals(draft.getConfirmToken())) {
            auditLogService.record("SCHEDULE_WRITE_DENIED", draft.getUserId(), "REJECTED",
                    "确认令牌不匹配 draftId=" + draftId);
            throw new IllegalStateException("拒绝写入：确认令牌无效或已过期");
        }

        // 强制门禁检查 3：必须已通过 Java PlanValidator 校验
        if (draft.getValidationPassed() == null || draft.getValidationPassed() != 1) {
            auditLogService.record("SCHEDULE_WRITE_DENIED", draft.getUserId(), "REJECTED",
                    "未通过校验的草稿试图写入 draftId=" + draftId);
            throw new IllegalStateException("拒绝写入：计划草稿未通过时长与资料出处校验");
        }

        PlanDtos.PlanDraftPayload payload = JSON.parseObject(draft.getDraftPayloadJson(), PlanDtos.PlanDraftPayload.class);
        if (payload == null || payload.getTasks() == null || payload.getTasks().isEmpty()) {
            throw new IllegalStateException("拒绝写入：草稿任务列表为空");
        }

        StudyPlan targetPlan;
        List<StudyTask> persistedTasks;

        if ("RESCHEDULE".equalsIgnoreCase(draft.getDraftType()) && draft.getTargetPlanId() != null) {
            targetPlan = studyPlanMapper.selectById(draft.getTargetPlanId());
            if (targetPlan == null) {
                throw new IllegalStateException("原计划不存在，无法应用重排");
            }
            persistedTasks = applyReschedule(targetPlan, payload);
            auditLogService.record("RESCHEDULE_CONFIRM", draft.getUserId(), "SUCCESS",
                    String.format("确认并应用智能重排 planId=%d, draftId=%d, tasks=%d",
                            targetPlan.getId(), draftId, persistedTasks.size()));
        } else {
            targetPlan = persistNewPlan(draft.getUserId(), payload);
            persistedTasks = persistNewTasks(targetPlan, payload);
            auditLogService.record("PLAN_CONFIRM", draft.getUserId(), "SUCCESS",
                    String.format("确认新学习计划 planId=%d, draftId=%d, title=%s, tasks=%d",
                            targetPlan.getId(), draftId, targetPlan.getTitle(), persistedTasks.size()));
        }

        Path writtenPath = scheduleFileManager.writeSchedule(targetPlan, persistedTasks);
        executedTokens.add(confirmToken);
        auditLogService.record("SCHEDULE_WRITE", draft.getUserId(), "SUCCESS",
                String.format("通过 LocalScheduleTool 写入本地日程 file=%s, planId=%d, taskCount=%d",
                        writtenPath.getFileName(), targetPlan.getId(), persistedTasks.size()));

        return String.format("已成功将《%s》（共 %d 项任务）落库并写入本地日程文件 %s。",
                targetPlan.getTitle(), persistedTasks.size(), writtenPath.getFileName());
    }

    private StudyPlan persistNewPlan(Long userId, PlanDtos.PlanDraftPayload payload) {
        // 将用户原有 ACTIVE 计划归档，确保当前仅有一个活跃计划
        List<StudyPlan> existingActive = studyPlanMapper.selectList(new LambdaQueryWrapper<StudyPlan>()
                .eq(StudyPlan::getUserId, userId)
                .eq(StudyPlan::getStatus, "ACTIVE"));
        for (StudyPlan old : existingActive) {
            old.setStatus("ARCHIVED");
            studyPlanMapper.updateById(old);
        }

        StudyPlan plan = new StudyPlan();
        plan.setUserId(userId);
        plan.setTitle(payload.getTitle() != null && !payload.getTitle().isBlank() ? payload.getTitle() : "Java 期末复习计划");
        plan.setGoalSummary(payload.getGoalSummary() != null ? payload.getGoalSummary() : "Java 期末考试系统复习");
        plan.setExamDate(LocalDate.parse(payload.getExamDate()));
        plan.setWeekdayLimitMin(payload.getWeekdayLimitMin() != null ? payload.getWeekdayLimitMin() : 45);
        plan.setWeekendLimitMin(payload.getWeekendLimitMin() != null ? payload.getWeekendLimitMin() : 90);
        plan.setMaterialName(payload.getMaterialName() != null ? payload.getMaterialName() : "java-review-outline.txt");
        plan.setStatus("ACTIVE");
        plan.setConfirmedAt(LocalDateTime.now());
        studyPlanMapper.insert(plan);
        return plan;
    }

    private List<StudyTask> persistNewTasks(StudyPlan plan, PlanDtos.PlanDraftPayload payload) {
        List<StudyTask> tasks = new ArrayList<>();
        int order = 1;
        for (PlanDtos.TaskDraftItem item : payload.getTasks()) {
            StudyTask task = new StudyTask();
            task.setPlanId(plan.getId());
            task.setUserId(plan.getUserId());
            task.setTaskName(item.getTaskName());
            task.setTaskDate(LocalDate.parse(item.getTaskDate()));
            task.setEstimatedMinutes(item.getEstimatedMinutes());
            task.setActualMinutes(0);
            task.setSourceChapter(item.getSourceChapter());
            task.setSourceDetail(item.getSourceDetail());
            task.setStatus("PENDING");
            task.setSortOrder(order++);
            studyTaskMapper.insert(task);
            tasks.add(task);
        }
        return tasks;
    }

    private List<StudyTask> applyReschedule(StudyPlan plan, PlanDtos.PlanDraftPayload payload) {
        List<StudyTask> allTasks = studyTaskMapper.selectList(new LambdaQueryWrapper<StudyTask>()
                .eq(StudyTask::getPlanId, plan.getId())
                .orderByAsc(StudyTask::getTaskDate)
                .orderByAsc(StudyTask::getSortOrder));

        Map<Long, StudyTask> existingById = allTasks.stream()
                .collect(Collectors.toMap(StudyTask::getId, Function.identity()));

        int order = 1;
        for (PlanDtos.TaskDraftItem item : payload.getTasks()) {
            if (item.getTaskId() != null && existingById.containsKey(item.getTaskId())) {
                StudyTask existing = existingById.get(item.getTaskId());
                if (!"DONE".equalsIgnoreCase(existing.getStatus())) {
                    existing.setTaskName(item.getTaskName());
                    existing.setTaskDate(LocalDate.parse(item.getTaskDate()));
                    existing.setEstimatedMinutes(item.getEstimatedMinutes());
                    existing.setSourceChapter(item.getSourceChapter());
                    existing.setSourceDetail(item.getSourceDetail());
                    existing.setSortOrder(order++);
                    studyTaskMapper.updateById(existing);
                }
            } else {
                StudyTask newTask = new StudyTask();
                newTask.setPlanId(plan.getId());
                newTask.setUserId(plan.getUserId());
                newTask.setTaskName(item.getTaskName());
                newTask.setTaskDate(LocalDate.parse(item.getTaskDate()));
                newTask.setEstimatedMinutes(item.getEstimatedMinutes());
                newTask.setActualMinutes(0);
                newTask.setSourceChapter(item.getSourceChapter());
                newTask.setSourceDetail(item.getSourceDetail());
                newTask.setStatus("PENDING");
                newTask.setSortOrder(order++);
                studyTaskMapper.insert(newTask);
            }
        }

        return studyTaskMapper.selectList(new LambdaQueryWrapper<StudyTask>()
                .eq(StudyTask::getPlanId, plan.getId())
                .orderByAsc(StudyTask::getTaskDate)
                .orderByAsc(StudyTask::getSortOrder));
    }
}
