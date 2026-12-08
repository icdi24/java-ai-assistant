package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.service.PlanService;
import org.example.assistant.service.RescheduleService;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.*;

@Tag(name = "已确认学习计划与智能重排")
@RestController
@RequestMapping("/api/plans")
@RequiredArgsConstructor
public class PlanController {

    private final PlanService planService;
    private final RescheduleService rescheduleService;

    @Operation(summary = "获取当前已确认的活跃计划及全部任务")
    @GetMapping("/active")
    public Result<PlanDtos.PlanWithTasksVO> getActivePlan() {
        return Result.ok(planService.getActivePlanWithTasks(UserContext.getUserId()));
    }

    @Operation(summary = "预览智能进度/逾期重排方案（生成 Diff 提案，确认前不修改原计划）")
    @PostMapping("/{planId}/reschedule/preview")
    public Result<PlanDtos.PlanDraftVO> previewReschedule(
            @PathVariable Long planId,
            @RequestParam(required = false) Long sessionId) {
        return Result.ok(rescheduleService.previewReschedule(UserContext.getUserId(), planId, sessionId));
    }
}
