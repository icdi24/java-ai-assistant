package org.example.assistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.service.ChatOrchestratorService;
import org.example.common.context.UserContext;
import org.example.common.result.Result;
import org.springframework.web.bind.annotation.*;

@Tag(name = "计划草稿确认门禁")
@RestController
@RequestMapping("/api/drafts")
@RequiredArgsConstructor
public class DraftController {

    private final ChatOrchestratorService chatOrchestratorService;

    @Operation(summary = "明确确认计划草稿或重排提案（触发 LangChain4j Tool 写本地日程并落库）")
    @PostMapping("/{draftId}/confirm")
    public Result<PlanDtos.ChatMessageResponse> confirmDraft(@PathVariable Long draftId) {
        return Result.ok(chatOrchestratorService.confirmDraft(UserContext.getUserId(), draftId));
    }

    @Operation(summary = "放弃待确认草稿或重排方案")
    @PostMapping("/{draftId}/discard")
    public Result<Void> discardDraft(@PathVariable Long draftId) {
        chatOrchestratorService.discardDraft(UserContext.getUserId(), draftId);
        return Result.ok();
    }
}
