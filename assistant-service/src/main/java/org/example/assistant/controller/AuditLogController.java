package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.assistant.io.AuditLogService;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "本地审计日志查看")
@RestController
@RequestMapping("/api/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditLogService auditLogService;

    @Operation(summary = "读取本地 assistant-audit.txt 最近审计记录")
    @GetMapping
    public Result<List<String>> recentLogs(@RequestParam(defaultValue = "100") int limit) {
        return Result.ok(auditLogService.readRecentLogs(Math.min(limit, 500)));
    }
}
