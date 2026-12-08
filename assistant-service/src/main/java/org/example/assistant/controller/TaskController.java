package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.FeatureDtos;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.service.DashboardAndFocusService;
import org.example.assistant.service.TaskService;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "学习任务进度、逾期与专注计时")
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;
    private final DashboardAndFocusService dashboardAndFocusService;

    @Operation(summary = "更新任务完成状态（PENDING / DONE，并同步本地 schedule.txt）")
    @PatchMapping("/{taskId}/status")
    public Result<StudyTask> updateStatus(
            @PathVariable Long taskId,
            @Valid @RequestBody PlanDtos.TaskStatusUpdateRequest request) {
        return Result.ok(taskService.updateTaskStatus(UserContext.getUserId(), taskId, request.getStatus()));
    }

    @Operation(summary = "查询当前逾期未完成任务列表")
    @GetMapping("/overdue")
    public Result<List<StudyTask>> getOverdueTasks() {
        return Result.ok(taskService.getOverdueTasks(UserContext.getUserId()));
    }

    @Operation(summary = "提交单任务专注计时记录并累加实际用时")
    @PostMapping("/{taskId}/focus-records")
    public Result<StudyTask> recordFocus(
            @PathVariable Long taskId,
            @Valid @RequestBody FeatureDtos.FocusRecordRequest request) {
        return Result.ok(dashboardAndFocusService.recordFocusSession(UserContext.getUserId(), taskId, request));
    }
}
