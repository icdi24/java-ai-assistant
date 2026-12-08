package org.example.assistant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.mapper.StudyPlanMapper;
import org.example.assistant.mapper.StudyTaskMapper;
import org.example.common.result.BizException;
import org.example.common.result.ResultCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 学习任务状态管理与逾期查询服务
 */
@Service
@RequiredArgsConstructor
public class TaskService {

    private final StudyTaskMapper studyTaskMapper;
    private final StudyPlanMapper studyPlanMapper;
    private final PlanService planService;
    private final AuditLogService auditLogService;

    @Transactional(rollbackFor = Exception.class)
    public StudyTask updateTaskStatus(Long userId, Long taskId, String status) {
        String normalized = status != null ? status.trim().toUpperCase() : "";
        if (!"PENDING".equals(normalized) && !"DONE".equals(normalized)) {
            throw new BizException("无效的任务状态，仅支持 PENDING 或 DONE");
        }

        StudyTask task = studyTaskMapper.selectById(taskId);
        if (task == null || !task.getUserId().equals(userId)) {
            throw new BizException(ResultCode.NOT_FOUND.getCode(), "任务不存在或无权操作");
        }

        String oldStatus = task.getStatus();
        task.setStatus(normalized);
        task.setCompletedAt("DONE".equals(normalized) ? LocalDateTime.now() : null);
        studyTaskMapper.updateById(task);

        StudyPlan plan = studyPlanMapper.selectById(task.getPlanId());
        if (plan != null && "ACTIVE".equalsIgnoreCase(plan.getStatus())) {
            planService.syncPlanToScheduleFile(plan);
        }

        auditLogService.record("TASK_STATUS_UPDATE", userId, "SUCCESS",
                String.format("taskId=%d, name=%s, %s -> %s", task.getId(), task.getTaskName(), oldStatus, normalized));
        return task;
    }

    /**
     * 查询当前用户活跃计划中所有【已逾期且未完成】的任务（task_date < today && status != DONE）
     */
    public List<StudyTask> getOverdueTasks(Long userId) {
        StudyPlan activePlan = planService.getActivePlanEntity(userId);
        if (activePlan == null) {
            return Collections.emptyList();
        }
        return studyTaskMapper.selectList(new LambdaQueryWrapper<StudyTask>()
                .eq(StudyTask::getPlanId, activePlan.getId())
                .eq(StudyTask::getUserId, userId)
                .ne(StudyTask::getStatus, "DONE")
                .lt(StudyTask::getTaskDate, LocalDate.now())
                .orderByAsc(StudyTask::getTaskDate)
                .orderByAsc(StudyTask::getSortOrder));
    }
}
