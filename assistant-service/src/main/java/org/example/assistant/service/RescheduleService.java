package org.example.assistant.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.ai.JsonExtractUtil;
import org.example.assistant.ai.LlmClientFactory;
import org.example.assistant.ai.PlanValidator;
import org.example.assistant.ai.PromptTemplates;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.entity.PlanDraft;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.io.CourseMaterialLoader;
import org.example.assistant.mapper.PlanDraftMapper;
import org.example.assistant.mapper.StudyPlanMapper;
import org.example.assistant.mapper.StudyTaskMapper;
import org.example.common.result.BizException;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

/**
 * 特色功能一：智能逾期 / 进度重排服务（Diff 对比 + 二次确认门禁）
 * - 预览阶段仅生成 RESCHEDULE 类型草稿存入 plan_draft，绝不直接修改原计划；
 * - 只有用户明确确认后，才经由 LocalScheduleTool 事务更新 study_task 并同步刷新 schedule.txt。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RescheduleService {

    private final StudyPlanMapper studyPlanMapper;
    private final StudyTaskMapper studyTaskMapper;
    private final PlanDraftMapper planDraftMapper;
    private final LlmClientFactory llmClientFactory;
    private final PlanValidator planValidator;
    private final CourseMaterialLoader courseMaterialLoader;
    private final AuditLogService auditLogService;

    public PlanDtos.PlanDraftVO previewReschedule(Long userId, Long planId, Long sessionId) {
        StudyPlan plan = planId != null
                ? studyPlanMapper.selectById(planId)
                : studyPlanMapper.selectOne(new LambdaQueryWrapper<StudyPlan>()
                .eq(StudyPlan::getUserId, userId)
                .eq(StudyPlan::getStatus, "ACTIVE")
                .orderByDesc(StudyPlan::getConfirmedAt)
                .last("LIMIT 1"));

        if (plan == null || !plan.getUserId().equals(userId)) {
            throw new BizException("当前没有可重排的已确认学习计划");
        }

        List<StudyTask> pendingTasks = studyTaskMapper.selectList(new LambdaQueryWrapper<StudyTask>()
                .eq(StudyTask::getPlanId, plan.getId())
                .ne(StudyTask::getStatus, "DONE")
                .orderByAsc(StudyTask::getTaskDate)
                .orderByAsc(StudyTask::getSortOrder));

        if (pendingTasks.isEmpty()) {
            throw new BizException("当前计划下的任务已全部完成，无需重排");
        }

        LocalDate today = LocalDate.now();
        LocalDate effectiveExamDate = plan.getExamDate().isBefore(today) ? today.plusDays(5) : plan.getExamDate();
        int weekdayLimit = plan.getWeekdayLimitMin() != null ? plan.getWeekdayLimitMin() : 45;
        int weekendLimit = plan.getWeekendLimitMin() != null ? plan.getWeekendLimitMin() : 90;

        CourseMaterialLoader.CourseDocument materialDoc = courseMaterialLoader.loadCurrentMaterial();

        PlanDtos.PlanDraftPayload payload = generateRescheduleWithLlmOrFallback(
                plan, pendingTasks, today, effectiveExamDate, weekdayLimit, weekendLimit, materialDoc);

        PlanValidator.ValidationResult validation = planValidator.validate(payload, materialDoc);
        if (!validation.isPassed()) {
            // 若大模型重排仍超限，使用确定性贪心重排兜底确保 100% 满足每日时长上限
            log.warn("AI 重排校验未通过（{}），启用确定性时长感知重排引擎兜底", validation.getErrors());
            payload = buildDeterministicReschedule(plan, pendingTasks, today, effectiveExamDate, weekdayLimit, weekendLimit);
            validation = planValidator.validate(payload, materialDoc);
        }

        PlanDraft draft = new PlanDraft();
        draft.setSessionId(sessionId);
        draft.setUserId(userId);
        draft.setDraftType("RESCHEDULE");
        draft.setTargetPlanId(plan.getId());
        draft.setDraftPayloadJson(JSON.toJSONString(payload));
        draft.setValidationPassed(validation.isPassed() ? 1 : 0);
        draft.setConfirmationStatus("DRAFT");
        planDraftMapper.insert(draft);

        auditLogService.record("RESCHEDULE_PREVIEW", userId, "SUCCESS",
                String.format("生成重排提案 draftId=%d, planId=%d, pendingTasks=%d, diffs=%d（待用户确认，原计划未改动）",
                        draft.getId(), plan.getId(), pendingTasks.size(),
                        payload.getRescheduleDiffs() != null ? payload.getRescheduleDiffs().size() : 0));

        return toDraftVO(draft, payload);
    }

    private PlanDtos.PlanDraftPayload generateRescheduleWithLlmOrFallback(
            StudyPlan plan,
            List<StudyTask> pendingTasks,
            LocalDate today,
            LocalDate examDate,
            int weekdayLimit,
            int weekendLimit,
            CourseMaterialLoader.CourseDocument materialDoc) {

        List<Map<String, Object>> taskSnapshots = new ArrayList<>();
        for (StudyTask t : pendingTasks) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("taskId", t.getId());
            m.put("taskName", t.getTaskName());
            m.put("taskDate", t.getTaskDate().toString());
            m.put("overdue", t.getTaskDate().isBefore(today));
            m.put("estimatedMinutes", t.getEstimatedMinutes());
            m.put("sourceChapter", t.getSourceChapter());
            m.put("sourceDetail", t.getSourceDetail());
            taskSnapshots.add(m);
        }

        String sysPrompt = String.format(PromptTemplates.RESCHEDULE_SYSTEM,
                today, today.getDayOfWeek(), examDate, weekdayLimit, weekendLimit,
                JSON.toJSONString(taskSnapshots), today, examDate, today, today, weekdayLimit, weekendLimit);

        try {
            String raw = llmClientFactory.generate(List.of(
                    SystemMessage.from(sysPrompt),
                    UserMessage.from("请根据上述未完成与逾期任务，生成合理的新排期与 Diff 对比 JSON。")
            ));
            JSONObject obj = JSON.parseObject(JsonExtractUtil.extractJsonObject(raw));
            List<PlanDtos.TaskDraftItem> tasks = obj.getList("tasks", PlanDtos.TaskDraftItem.class);
            List<PlanDtos.RescheduleDiffItem> diffs = obj.getList("rescheduleDiffs", PlanDtos.RescheduleDiffItem.class);

            if (tasks == null || tasks.isEmpty()) {
                return buildDeterministicReschedule(plan, pendingTasks, today, examDate, weekdayLimit, weekendLimit);
            }
            // 补齐 Diff（以防模型漏填）
            if (diffs == null || diffs.isEmpty()) {
                diffs = computeDiffs(pendingTasks, tasks, today);
            }
            return PlanDtos.PlanDraftPayload.builder()
                    .title(plan.getTitle() + "（智能重排提案）")
                    .goalSummary(plan.getGoalSummary())
                    .examDate(examDate.toString())
                    .weekdayLimitMin(weekdayLimit)
                    .weekendLimitMin(weekendLimit)
                    .materialName(plan.getMaterialName())
                    .tasks(tasks)
                    .rescheduleDiffs(diffs)
                    .build();
        } catch (Exception e) {
            log.warn("调用大模型生成重排方案失败，降级为确定性排期算法: {}", e.getMessage());
            return buildDeterministicReschedule(plan, pendingTasks, today, examDate, weekdayLimit, weekendLimit);
        }
    }

    private PlanDtos.PlanDraftPayload buildDeterministicReschedule(
            StudyPlan plan,
            List<StudyTask> pendingTasks,
            LocalDate today,
            LocalDate examDate,
            int weekdayLimit,
            int weekendLimit) {

        List<LocalDate> availableDays = new ArrayList<>();
        LocalDate cursor = today;
        while (!cursor.isAfter(examDate)) {
            availableDays.add(cursor);
            cursor = cursor.plusDays(1);
        }
        if (availableDays.isEmpty()) {
            availableDays.add(today);
        }

        int[] usedMinutes = new int[availableDays.size()];
        int[] limits = new int[availableDays.size()];
        for (int i = 0; i < availableDays.size(); i++) {
            DayOfWeek dow = availableDays.get(i).getDayOfWeek();
            limits[i] = (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) ? weekendLimit : weekdayLimit;
        }

        List<PlanDtos.TaskDraftItem> newItems = new ArrayList<>();
        List<PlanDtos.RescheduleDiffItem> diffs = new ArrayList<>();

        for (StudyTask t : pendingTasks) {
            int desiredMin = Math.min(t.getEstimatedMinutes(), Math.max(weekdayLimit, 15));
            int chosenIdx = -1;
            for (int i = 0; i < availableDays.size(); i++) {
                if (usedMinutes[i] + desiredMin <= limits[i]) {
                    chosenIdx = i;
                    break;
                }
            }
            if (chosenIdx == -1) {
                // 找剩余空间最大的一天并压缩时长
                int bestIdx = 0;
                int maxRem = limits[0] - usedMinutes[0];
                for (int i = 1; i < availableDays.size(); i++) {
                    int rem = limits[i] - usedMinutes[i];
                    if (rem > maxRem) {
                        maxRem = rem;
                        bestIdx = i;
                    }
                }
                chosenIdx = bestIdx;
                desiredMin = Math.max(10, Math.min(desiredMin, Math.max(10, maxRem)));
                if (usedMinutes[chosenIdx] + desiredMin > limits[chosenIdx]) {
                    // 顺延到考试日后一天以保证不突破每日上限
                    LocalDate extraDay = availableDays.get(availableDays.size() - 1).plusDays(1);
                    availableDays.add(extraDay);
                    usedMinutes = Arrays.copyOf(usedMinutes, availableDays.size());
                    limits = Arrays.copyOf(limits, availableDays.size());
                    DayOfWeek dow = extraDay.getDayOfWeek();
                    limits[availableDays.size() - 1] = (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) ? weekendLimit : weekdayLimit;
                    chosenIdx = availableDays.size() - 1;
                    desiredMin = Math.min(t.getEstimatedMinutes(), limits[chosenIdx]);
                }
            }

            LocalDate newDate = availableDays.get(chosenIdx);
            usedMinutes[chosenIdx] += desiredMin;
            boolean changed = !newDate.equals(t.getTaskDate()) || desiredMin != t.getEstimatedMinutes();

            newItems.add(PlanDtos.TaskDraftItem.builder()
                    .taskId(t.getId())
                    .taskName(t.getTaskName())
                    .taskDate(newDate.toString())
                    .estimatedMinutes(desiredMin)
                    .sourceChapter(t.getSourceChapter())
                    .sourceDetail(t.getSourceDetail())
                    .changed(changed)
                    .build());

            if (changed) {
                String reason = t.getTaskDate().isBefore(today)
                        ? "原任务已逾期，自动重排至可用复习时段"
                        : "配合整体进度平滑分配每日学习时长";
                diffs.add(PlanDtos.RescheduleDiffItem.builder()
                        .taskId(t.getId())
                        .taskName(t.getTaskName())
                        .beforeDate(t.getTaskDate().toString())
                        .afterDate(newDate.toString())
                        .beforeMinutes(t.getEstimatedMinutes())
                        .afterMinutes(desiredMin)
                        .sourceChapter(t.getSourceChapter())
                        .reason(reason)
                        .build());
            }
        }

        return PlanDtos.PlanDraftPayload.builder()
                .title(plan.getTitle() + "（智能重排提案）")
                .goalSummary(plan.getGoalSummary())
                .examDate(availableDays.get(availableDays.size() - 1).toString())
                .weekdayLimitMin(weekdayLimit)
                .weekendLimitMin(weekendLimit)
                .materialName(plan.getMaterialName())
                .tasks(newItems)
                .rescheduleDiffs(diffs)
                .build();
    }

    private List<PlanDtos.RescheduleDiffItem> computeDiffs(List<StudyTask> beforeList,
                                                           List<PlanDtos.TaskDraftItem> afterList,
                                                           LocalDate today) {
        Map<Long, StudyTask> beforeMap = new HashMap<>();
        for (StudyTask t : beforeList) {
            beforeMap.put(t.getId(), t);
        }
        List<PlanDtos.RescheduleDiffItem> diffs = new ArrayList<>();
        for (PlanDtos.TaskDraftItem after : afterList) {
            StudyTask before = after.getTaskId() != null ? beforeMap.get(after.getTaskId()) : null;
            if (before != null && (!before.getTaskDate().toString().equals(after.getTaskDate())
                    || !before.getEstimatedMinutes().equals(after.getEstimatedMinutes()))) {
                diffs.add(PlanDtos.RescheduleDiffItem.builder()
                        .taskId(before.getId())
                        .taskName(after.getTaskName())
                        .beforeDate(before.getTaskDate().toString())
                        .afterDate(after.getTaskDate())
                        .beforeMinutes(before.getEstimatedMinutes())
                        .afterMinutes(after.getEstimatedMinutes())
                        .sourceChapter(after.getSourceChapter())
                        .reason(before.getTaskDate().isBefore(today) ? "逾期任务顺延重排" : "均衡每日学习负荷")
                        .build());
            }
        }
        return diffs;
    }

    public PlanDtos.PlanDraftVO toDraftVO(PlanDraft draft, PlanDtos.PlanDraftPayload payload) {
        return PlanDtos.PlanDraftVO.builder()
                .id(draft.getId())
                .sessionId(draft.getSessionId())
                .draftType(draft.getDraftType())
                .targetPlanId(draft.getTargetPlanId())
                .payload(payload)
                .validationPassed(draft.getValidationPassed() != null && draft.getValidationPassed() == 1)
                .confirmationStatus(draft.getConfirmationStatus())
                .confirmedAt(draft.getConfirmedAt())
                .build();
    }
}
