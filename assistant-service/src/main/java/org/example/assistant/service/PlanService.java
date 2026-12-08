package org.example.assistant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.LocalScheduleFileManager;
import org.example.assistant.mapper.StudyPlanMapper;
import org.example.assistant.mapper.StudyTaskMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/**
 * 已确认学习计划查询与本地日程同步服务
 */
@Service
@RequiredArgsConstructor
public class PlanService {

    private final StudyPlanMapper studyPlanMapper;
    private final StudyTaskMapper studyTaskMapper;
    private final LocalScheduleFileManager scheduleFileManager;

    public StudyPlan getActivePlanEntity(Long userId) {
        return studyPlanMapper.selectOne(new LambdaQueryWrapper<StudyPlan>()
                .eq(StudyPlan::getUserId, userId)
                .eq(StudyPlan::getStatus, "ACTIVE")
                .orderByDesc(StudyPlan::getConfirmedAt)
                .last("LIMIT 1"));
    }

    public PlanDtos.PlanWithTasksVO getActivePlanWithTasks(Long userId) {
        StudyPlan plan = getActivePlanEntity(userId);
        if (plan == null) {
            return PlanDtos.PlanWithTasksVO.builder()
                    .plan(null)
                    .tasks(Collections.emptyList())
                    .overdueCount(0)
                    .build();
        }
        List<StudyTask> tasks = getTasksByPlanId(plan.getId());
        LocalDate today = LocalDate.now();
        int overdueCount = (int) tasks.stream()
                .filter(t -> !"DONE".equalsIgnoreCase(t.getStatus()) && t.getTaskDate().isBefore(today))
                .count();
        return PlanDtos.PlanWithTasksVO.builder()
                .plan(plan)
                .tasks(tasks)
                .overdueCount(overdueCount)
                .build();
    }

    public List<StudyTask> getTasksByPlanId(Long planId) {
        return studyTaskMapper.selectList(new LambdaQueryWrapper<StudyTask>()
                .eq(StudyTask::getPlanId, planId)
                .orderByAsc(StudyTask::getTaskDate)
                .orderByAsc(StudyTask::getSortOrder)
                .orderByAsc(StudyTask::getId));
    }

    public void syncPlanToScheduleFile(StudyPlan plan) {
        if (plan == null) {
            return;
        }
        List<StudyTask> tasks = getTasksByPlanId(plan.getId());
        scheduleFileManager.writeSchedule(plan, tasks);
    }
}
