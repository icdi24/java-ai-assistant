package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.FeatureDtos;
import org.example.assistant.service.DashboardAndFocusService;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "学习进度可视化仪表盘")
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardAndFocusService dashboardAndFocusService;

    @Operation(summary = "获取仪表盘汇总统计（完成率、按章进度、每日预计 vs 实际用时）")
    @GetMapping("/summary")
    public Result<FeatureDtos.DashboardSummaryVO> summary() {
        return Result.ok(dashboardAndFocusService.getDashboardSummary(UserContext.getUserId()));
    }
}
