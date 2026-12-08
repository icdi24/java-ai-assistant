package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.service.ChatOrchestratorService;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "AI 多轮对话与计划生成")
@RestController
@RequestMapping("/api/chat/sessions")
@RequiredArgsConstructor
public class ChatController {

    private final ChatOrchestratorService chatOrchestratorService;

    @Operation(summary = "获取当前用户的全部对话会话")
    @GetMapping
    public Result<List<PlanDtos.ChatSessionVO>> listSessions() {
        return Result.ok(chatOrchestratorService.listSessions(UserContext.getUserId()));
    }

    @Operation(summary = "新建多轮对话会话")
    @PostMapping
    public Result<PlanDtos.ChatSessionVO> createSession(@RequestBody(required = false) Map<String, String> body) {
        String title = body != null ? body.get("title") : null;
        return Result.ok(chatOrchestratorService.createSession(UserContext.getUserId(), title));
    }

    @Operation(summary = "获取单个会话详情与历史消息")
    @GetMapping("/{sessionId}")
    public Result<PlanDtos.ChatSessionVO> getSession(@PathVariable Long sessionId) {
        return Result.ok(chatOrchestratorService.getSession(UserContext.getUserId(), sessionId));
    }

    @Operation(summary = "发送自然语言消息（意图解析 / 缺参追问 / 生成草稿 / 多轮修改 / 确认写入）")
    @PostMapping("/{sessionId}/messages")
    public Result<PlanDtos.ChatMessageResponse> sendMessage(
            @PathVariable Long sessionId,
            @Valid @RequestBody PlanDtos.ChatMessageRequest request) {
        return Result.ok(chatOrchestratorService.handleUserMessage(
                UserContext.getUserId(), sessionId, request.getMessage().trim()));
    }
}
