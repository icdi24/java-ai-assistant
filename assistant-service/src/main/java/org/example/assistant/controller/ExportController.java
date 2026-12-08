package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.assistant.io.LocalScheduleFileManager;
import org.example.assistant.service.IcsExportService;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@Tag(name = "日历与本地日程导出")
@RestController
@RequestMapping("/api/export")
@RequiredArgsConstructor
public class ExportController {

    private final IcsExportService icsExportService;
    private final LocalScheduleFileManager scheduleFileManager;

    @Operation(summary = "导出标准 RFC 5545 .ics 日历文件")
    @GetMapping("/plans/{planId}/ics")
    public ResponseEntity<byte[]> exportIcs(@PathVariable Long planId) {
        String ics = icsExportService.exportPlanToIcs(UserContext.getUserId(), planId);
        byte[] bytes = ics.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"study-plan-" + planId + ".ics\"")
                .contentType(MediaType.parseMediaType("text/calendar; charset=UTF-8"))
                .body(bytes);
    }

    @Operation(summary = "预览本地 schedule.txt 日程文本")
    @GetMapping("/schedule-text")
    public Result<Map<String, String>> previewScheduleText() {
        return Result.ok(Map.of("content", scheduleFileManager.readScheduleText()));
    }
}
