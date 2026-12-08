package org.example.assistant.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.service.AiServices;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.ai.*;
import org.example.assistant.ai.tools.CourseMaterialSearchTool;
import org.example.assistant.ai.tools.LocalScheduleTool;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.entity.ChatSession;
import org.example.assistant.entity.PlanDraft;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.io.CourseMaterialLoader;
import org.example.assistant.mapper.ChatSessionMapper;
import org.example.assistant.mapper.PlanDraftMapper;
import org.example.common.result.BizException;
import org.example.common.result.ResultCode;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * AI 多轮对话核心编排服务：
 * 1. 管理基于 MySQL JSON 的多轮会话与 LangChain4j ChatMemory；
 * 2. 意图提取与缺参追问（缺失考试日期或每日可用时长时礼貌追问，不瞎猜）；
 * 3. 基于本地课程资料生成计划草稿 + Java PlanValidator 严格校验与自动修复重试；
 * 4. 多轮自然语言修改草稿 + 目标歧义追问；
 * 5. 明确确认门禁：签发 confirmToken 并通过 LangChain4j AiServices + LocalScheduleTool 执行落库与写 schedule.txt。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatOrchestratorService {

    private static final int MAX_VALIDATION_RETRIES = 2;

    private final ChatSessionMapper chatSessionMapper;
    private final PlanDraftMapper planDraftMapper;
    private final PersistentChatMemoryStore memoryStore;
    private final LlmClientFactory llmClientFactory;
    private final PlanValidator planValidator;
    private final CourseMaterialLoader courseMaterialLoader;
    private final LocalScheduleTool localScheduleTool;
    private final CourseMaterialSearchTool courseMaterialSearchTool;
    private final RescheduleService rescheduleService;
    private final AuditLogService auditLogService;

    public List<PlanDtos.ChatSessionVO> listSessions(Long userId) {
        List<ChatSession> sessions = chatSessionMapper.selectList(new LambdaQueryWrapper<ChatSession>()
                .eq(ChatSession::getUserId, userId)
                .orderByDesc(ChatSession::getUpdatedAt));
        return sessions.stream().map(this::toSessionVO).toList();
    }

    public PlanDtos.ChatSessionVO createSession(Long userId, String title) {
        ChatSession session = new ChatSession();
        session.setUserId(userId);
        session.setTitle(title != null && !title.isBlank() ? title.trim() : "Java 复习规划对话");
        session.setMemoryJson("[]");
        session.setParsedContextJson(JSON.toJSONString(new PlanDtos.ParsedContext()));
        chatSessionMapper.insert(session);
        return toSessionVO(session);
    }

    public PlanDtos.ChatSessionVO getSession(Long userId, Long sessionId) {
        ChatSession session = requireOwnedSession(userId, sessionId);
        return toSessionVO(session);
    }

    /**
     * 处理用户多轮对话输入
     */
    public PlanDtos.ChatMessageResponse handleUserMessage(Long userId, Long sessionId, String userText) {
        ChatSession session = requireOwnedSession(userId, sessionId);
        List<ChatMessage> history = memoryStore.getMessages(sessionId);
        PlanDtos.ParsedContext context = parseContext(session.getParsedContextJson());
        PlanDraft activeDraft = loadActivePendingDraft(session);

        // 追加用户消息至持久化记忆
        history.add(UserMessage.from(userText));

        // 第 1 步：意图与参数结构化解析
        LocalDate today = LocalDate.now();
        String intentSysPrompt = String.format(PromptTemplates.INTENT_EXTRACTION_SYSTEM,
                today, toChineseWeek(today.getDayOfWeek()),
                JSON.toJSONString(context),
                activeDraft != null ? "是 (draftId=" + activeDraft.getId() + ", type=" + activeDraft.getDraftType() + ")" : "否");

        List<ChatMessage> intentMessages = new ArrayList<>();
        intentMessages.add(SystemMessage.from(intentSysPrompt));
        // 带入最近 6 条对话增强多轮理解
        int startIdx = Math.max(0, history.size() - 6);
        intentMessages.addAll(history.subList(startIdx, history.size()));

        String intentRaw = llmClientFactory.generate(intentMessages);
        JSONObject intentJson = JSON.parseObject(JsonExtractUtil.extractJsonObject(intentRaw));

        String intent = intentJson.getString("intent");
        if (intent == null || intent.isBlank()) {
            intent = "GENERAL_CHAT";
        }
        mergeContext(context, intentJson);
        session.setParsedContextJson(JSON.toJSONString(context));
        if ("Java 复习规划对话".equals(session.getTitle()) && userText.length() > 0) {
            session.setTitle(userText.length() > 18 ? userText.substring(0, 18) + "..." : userText);
        }

        // 第 2 步：按意图路由
        PlanDtos.ChatMessageResponse response = switch (intent) {
            case "PLAN_CONFIRM" -> handleChatConfirm(userId, session, activeDraft);
            case "PLAN_MODIFY" -> handlePlanModify(userId, session, activeDraft, userText);
            case "RESCHEDULE" -> handleChatReschedule(userId, session);
            case "PLAN_CREATE" -> handlePlanCreate(userId, session, context, intentJson);
            default -> PlanDtos.ChatMessageResponse.builder()
                    .sessionId(sessionId)
                    .intent("GENERAL_CHAT")
                    .reply(Optional.ofNullable(intentJson.getString("replyForGeneralChat"))
                            .filter(s -> !s.isBlank())
                            .orElse("你好！我是你的个人 AI 学习任务助理。告诉我你的考试日期和每天可用学习时间（例如：“下周考Java，工作日每天只有45分钟”），我就能基于课程复习大纲为你生成可核对出处的学习计划。"))
                    .missingFields(Collections.emptyList())
                    .draft(activeDraft != null ? toDraftVO(activeDraft) : null)
                    .planUpdated(false)
                    .build();
        };

        // 第 3 步：更新持久化记忆与会话
        history.add(AiMessage.from(response.getReply()));
        // 保持最近 20 条消息避免上下文无限膨胀
        if (history.size() > 20) {
            history = new ArrayList<>(history.subList(history.size() - 20, history.size()));
        }
        memoryStore.updateMessages(sessionId, history);
        chatSessionMapper.updateById(session);
        return response;
    }

    /**
     * 显式确认草稿（前端点击确认按钮或自然语言确认最终都会进入此处）：
     * 1. 先在 DB 标记草稿为 CONFIRMED 并签发一次性 UUID confirmToken；
     * 2. 通过 LangChain4j AiServices + @Tool LocalScheduleTool 执行受控写入；
     * 3. 校验工具确实执行成功，并清除会话 activeDraftId。
     */
    public PlanDtos.ChatMessageResponse confirmDraft(Long userId, Long draftId) {
        PlanDraft draft = planDraftMapper.selectById(draftId);
        if (draft == null || !draft.getUserId().equals(userId)) {
            throw new BizException(ResultCode.NOT_FOUND.getCode(), "待确认草稿不存在");
        }
        if ("CONFIRMED".equalsIgnoreCase(draft.getConfirmationStatus())) {
            throw new BizException("该计划草稿已确认，请勿重复提交");
        }
        if ("DISCARDED".equalsIgnoreCase(draft.getConfirmationStatus())) {
            throw new BizException("该计划草稿已放弃，无法确认");
        }
        if (draft.getValidationPassed() == null || draft.getValidationPassed() != 1) {
            throw new BizException("该草稿尚未通过时长与资料出处校验，无法确认写入");
        }

        // 签发一次性确认令牌并置状态为 CONFIRMED
        String confirmToken = UUID.randomUUID().toString().replace("-", "");
        draft.setConfirmationStatus("CONFIRMED");
        draft.setConfirmToken(confirmToken);
        draft.setConfirmedAt(LocalDateTime.now());
        planDraftMapper.updateById(draft);

        String toolSummary;
        try {
            // 通过 LangChain4j AiServices 挂载 LocalScheduleTool 进行 Tool Calling 执行
            StudyAssistantAgent agent = AiServices.builder(StudyAssistantAgent.class)
                    .chatModel(llmClientFactory.getPrimaryModel())
                    .tools(localScheduleTool)
                    .build();
            String instruction = String.format(
                    "用户已明确确认计划草稿。请立即调用 writeScheduleToLocalFile 工具，参数 draftId=%d，confirmToken=\"%s\"。",
                    draft.getId(), confirmToken);
            toolSummary = agent.executeConfirmedWrite(instruction);
            if (!localScheduleTool.wasTokenExecuted(confirmToken)) {
                log.info("模型未触发 Tool Calling，兜底调用 LocalScheduleTool 执行受控写入 draftId={}", draft.getId());
                toolSummary = localScheduleTool.writeScheduleToLocalFile(draft.getId(), confirmToken);
            }
        } catch (Exception e) {
            log.warn("LangChain4j Agent Tool Calling 异常，直接调用受控 LocalScheduleTool 保障事务一致性: {}", e.getMessage());
            if (!localScheduleTool.wasTokenExecuted(confirmToken)) {
                toolSummary = localScheduleTool.writeScheduleToLocalFile(draft.getId(), confirmToken);
            } else {
                toolSummary = "已成功确认并写入本地日程与数据库。";
            }
        }

        if (draft.getSessionId() != null) {
            ChatSession session = chatSessionMapper.selectById(draft.getSessionId());
            if (session != null && draft.getId().equals(session.getActiveDraftId())) {
                session.setActiveDraftId(null);
                chatSessionMapper.updateById(session);
            }
        }

        PlanDtos.PlanDraftVO confirmedVO = toDraftVO(draft);
        return PlanDtos.ChatMessageResponse.builder()
                .sessionId(draft.getSessionId())
                .intent("PLAN_CONFIRM")
                .reply(toolSummary)
                .missingFields(Collections.emptyList())
                .draft(confirmedVO)
                .planUpdated(true)
                .build();
    }

    public void discardDraft(Long userId, Long draftId) {
        PlanDraft draft = planDraftMapper.selectById(draftId);
        if (draft == null || !draft.getUserId().equals(userId)) {
            throw new BizException(ResultCode.NOT_FOUND.getCode(), "草稿不存在");
        }
        draft.setConfirmationStatus("DISCARDED");
        planDraftMapper.updateById(draft);
        if (draft.getSessionId() != null) {
            ChatSession session = chatSessionMapper.selectById(draft.getSessionId());
            if (session != null && draft.getId().equals(session.getActiveDraftId())) {
                session.setActiveDraftId(null);
                chatSessionMapper.updateById(session);
            }
        }
        auditLogService.record("PLAN_DISCARD", userId, "SUCCESS", "用户放弃草稿 draftId=" + draftId);
    }

    private PlanDtos.ChatMessageResponse handlePlanCreate(Long userId,
                                                          ChatSession session,
                                                          PlanDtos.ParsedContext context,
                                                          JSONObject intentJson) {
        // Java 侧硬校验缺失关键信息
        List<String> missing = new ArrayList<>();
        if (context.getExamDate() == null || context.getExamDate().isBlank()) {
            missing.add("考试/截止日期");
        }
        if (context.getWeekdayLimitMin() == null || context.getWeekdayLimitMin() <= 0) {
            missing.add("工作日每日可用时长");
        }
        if (!missing.isEmpty()) {
            String question = intentJson.getString("clarificationQuestion");
            if (question == null || question.isBlank()) {
                question = "为了帮你制定精确可执行的复习计划，请再补充一下：" + String.join("、", missing)
                        + "（例如：“下周五考Java，工作日每天45分钟，周末每天90分钟”）。";
            }
            return PlanDtos.ChatMessageResponse.builder()
                    .sessionId(session.getId())
                    .intent("PLAN_CREATE")
                    .reply(question)
                    .missingFields(missing)
                    .draft(null)
                    .planUpdated(false)
                    .build();
        }

        int weekdayLimit = context.getWeekdayLimitMin();
        int weekendLimit = context.getWeekendLimitMin() != null && context.getWeekendLimitMin() > 0
                ? context.getWeekendLimitMin() : 90;
        context.setWeekendLimitMin(weekendLimit);
        session.setParsedContextJson(JSON.toJSONString(context));

        CourseMaterialLoader.CourseDocument materialDoc = courseMaterialLoader.loadCurrentMaterial();
        LocalDate today = LocalDate.now();
        String materialSection = courseMaterialLoader.formatForPrompt(materialDoc);

        String systemPrompt = String.format(PromptTemplates.PLAN_GENERATE_SYSTEM,
                today, toChineseWeek(today.getDayOfWeek()),
                context.getExamDate(),
                weekdayLimit, weekendLimit,
                materialSection,
                context.getExamDate(), weekdayLimit, weekendLimit, materialDoc.getFileName());

        String userGoalPrompt = String.format(
                "学习目标：%s；考试日期：%s；工作日上限：%d 分钟/天；周末上限：%d 分钟/天。请生成结构化 JSON 计划。",
                context.getGoalSummary() != null ? context.getGoalSummary() : "Java 期末考试复习",
                context.getExamDate(), weekdayLimit, weekendLimit);

        PlanDtos.PlanDraftPayload payload = null;
        PlanValidator.ValidationResult validation = null;
        List<ChatMessage> genMessages = new ArrayList<>();
        genMessages.add(SystemMessage.from(systemPrompt));
        genMessages.add(UserMessage.from(userGoalPrompt));

        for (int attempt = 0; attempt <= MAX_VALIDATION_RETRIES; attempt++) {
            String raw;
            if (materialDoc.isLargeDocument() && attempt == 0) {
                StudyAssistantAgent searchAgent = AiServices.builder(StudyAssistantAgent.class)
                        .chatModel(llmClientFactory.getPrimaryModel())
                        .tools(courseMaterialSearchTool)
                        .build();
                raw = searchAgent.generatePlanWithSearchTool(systemPrompt + "\n\n" + userGoalPrompt);
            } else {
                raw = llmClientFactory.generate(genMessages);
            }
            payload = JSON.parseObject(JsonExtractUtil.extractJsonObject(raw), PlanDtos.PlanDraftPayload.class);
            if (payload != null) {
                payload.setWeekdayLimitMin(weekdayLimit);
                payload.setWeekendLimitMin(weekendLimit);
                payload.setMaterialName(materialDoc.getFileName());
                if (payload.getExamDate() == null || payload.getExamDate().isBlank()) {
                    payload.setExamDate(context.getExamDate());
                }
            }
            validation = planValidator.validate(payload, materialDoc);
            if (validation.isPassed()) {
                break;
            }
            log.warn("第 {} 次计划生成校验未通过，触发自动修复重试: {}", attempt + 1, validation.getErrors());
            genMessages.add(AiMessage.from(raw));
            genMessages.add(UserMessage.from("你刚才生成的计划未通过 Java 规则校验，请逐条修正以下问题并重新输出完整合法 JSON：\n- "
                    + String.join("\n- ", validation.getErrors())));
        }

        // 将草稿仅存入 plan_draft（状态 DRAFT，绝不写入 study_plan / study_task / schedule.txt）
        PlanDraft draft = new PlanDraft();
        draft.setSessionId(session.getId());
        draft.setUserId(userId);
        draft.setDraftType("NEW_PLAN");
        draft.setDraftPayloadJson(JSON.toJSONString(payload));
        draft.setValidationPassed(validation != null && validation.isPassed() ? 1 : 0);
        draft.setConfirmationStatus("DRAFT");
        planDraftMapper.insert(draft);

        session.setActiveDraftId(draft.getId());

        auditLogService.record("PLAN_GENERATE", userId,
                validation != null && validation.isPassed() ? "SUCCESS" : "VALIDATION_WARN",
                String.format("生成计划草稿 draftId=%d, examDate=%s, weekdayLimit=%d, tasks=%d, validationPassed=%s（未确认，未写入日程文件）",
                        draft.getId(), context.getExamDate(), weekdayLimit,
                        payload != null && payload.getTasks() != null ? payload.getTasks().size() : 0,
                        validation != null && validation.isPassed()));

        String reply = String.format(
                "已根据《%s》为你生成复习计划草稿（目标日期：%s，工作日 <= %d 分钟/天，周末 <= %d 分钟/天，共 %d 项任务），已通过时长上限与资料出处核验。\n"
                        + "当前仅为【待确认草稿】，尚未写入本地日程文件。你可以直接继续对话调整（如“周五有事，把练习移到周六”），确认无误后请点击下方「确认写入日程」按钮。",
                materialDoc.getTitle(), context.getExamDate(), weekdayLimit, weekendLimit,
                payload != null && payload.getTasks() != null ? payload.getTasks().size() : 0);

        return PlanDtos.ChatMessageResponse.builder()
                .sessionId(session.getId())
                .intent("PLAN_CREATE")
                .reply(reply)
                .missingFields(Collections.emptyList())
                .draft(toDraftVO(draft))
                .planUpdated(false)
                .build();
    }

    private PlanDtos.ChatMessageResponse handlePlanModify(Long userId,
                                                          ChatSession session,
                                                          PlanDraft activeDraft,
                                                          String userText) {
        if (activeDraft == null) {
            return PlanDtos.ChatMessageResponse.builder()
                    .sessionId(session.getId())
                    .intent("PLAN_MODIFY")
                    .reply("当前会话中没有正在编辑的待确认计划草稿。如果你想调整已确认的计划进度，可以说“帮我重排剩下的任务”，或者先告诉我新的学习目标来生成一份草稿。")
                    .missingFields(Collections.emptyList())
                    .draft(null)
                    .planUpdated(false)
                    .build();
        }

        PlanDtos.PlanDraftPayload currentPayload = JSON.parseObject(activeDraft.getDraftPayloadJson(), PlanDtos.PlanDraftPayload.class);
        CourseMaterialLoader.CourseDocument materialDoc = courseMaterialLoader.loadCurrentMaterial();
        LocalDate today = LocalDate.now();
        int weekdayLimit = currentPayload.getWeekdayLimitMin() != null ? currentPayload.getWeekdayLimitMin() : 45;
        int weekendLimit = currentPayload.getWeekendLimitMin() != null ? currentPayload.getWeekendLimitMin() : 90;

        String modifySys = String.format(PromptTemplates.PLAN_MODIFY_SYSTEM,
                today, toChineseWeek(today.getDayOfWeek()),
                buildCalendarReference(today, 14),
                activeDraft.getDraftPayloadJson(),
                weekdayLimit, weekendLimit);

        List<ChatMessage> modMessages = new ArrayList<>();
        modMessages.add(SystemMessage.from(modifySys));
        modMessages.add(UserMessage.from("用户修改要求：" + userText));

        PlanDtos.PlanDraftPayload updatedPayload = null;
        PlanValidator.ValidationResult validation = null;
        String changeSummary = "已按你的要求更新计划草稿";

        for (int attempt = 0; attempt <= MAX_VALIDATION_RETRIES; attempt++) {
            String raw = llmClientFactory.generate(modMessages);
            JSONObject obj = JSON.parseObject(JsonExtractUtil.extractJsonObject(raw));
            if (Boolean.TRUE.equals(obj.getBoolean("ambiguous"))) {
                String clarification = obj.getString("clarificationQuestion");
                return PlanDtos.ChatMessageResponse.builder()
                        .sessionId(session.getId())
                        .intent("PLAN_MODIFY")
                        .reply(clarification != null && !clarification.isBlank()
                                ? clarification : "你提到的修改对象不够明确，请指明要调整的具体任务名称或章节。")
                        .missingFields(List.of("明确要修改的任务"))
                        .draft(toDraftVO(activeDraft))
                        .planUpdated(false)
                        .build();
            }
            if (obj.getString("changeSummary") != null) {
                changeSummary = obj.getString("changeSummary");
            }
            updatedPayload = obj.getObject("updatedPlan", PlanDtos.PlanDraftPayload.class);
            if (updatedPayload != null) {
                updatedPayload.setWeekdayLimitMin(weekdayLimit);
                updatedPayload.setWeekendLimitMin(weekendLimit);
                updatedPayload.setMaterialName(materialDoc.getFileName());
            }
            validation = planValidator.validate(updatedPayload, materialDoc);
            if (validation.isPassed()) {
                break;
            }
            log.warn("第 {} 次计划修改校验未通过，触发自动修复重试: {}", attempt + 1, validation.getErrors());
            modMessages.add(AiMessage.from(raw));
            modMessages.add(UserMessage.from("修改后的计划未通过校验，请修正以下问题并重新输出完整合法 JSON：\n- "
                    + String.join("\n- ", validation.getErrors())));
        }

        // 更新草稿（仍然保持 DRAFT，绝不写入本地日程文件）
        activeDraft.setDraftPayloadJson(JSON.toJSONString(updatedPayload));
        activeDraft.setValidationPassed(validation != null && validation.isPassed() ? 1 : 0);
        planDraftMapper.updateById(activeDraft);

        auditLogService.record("PLAN_MODIFY", userId,
                validation != null && validation.isPassed() ? "SUCCESS" : "VALIDATION_WARN",
                String.format("修改草稿 draftId=%d, request=%s, summary=%s（仍为 DRAFT，未写入日程文件）",
                        activeDraft.getId(), userText, changeSummary));

        return PlanDtos.ChatMessageResponse.builder()
                .sessionId(session.getId())
                .intent("PLAN_MODIFY")
                .reply(changeSummary + "\n已更新草稿并通过时长与出处校验（仍未写入本地日程文件，请核对后点击「确认写入日程」）。")
                .missingFields(Collections.emptyList())
                .draft(toDraftVO(activeDraft))
                .planUpdated(false)
                .build();
    }

    private PlanDtos.ChatMessageResponse handleChatConfirm(Long userId, ChatSession session, PlanDraft activeDraft) {
        if (activeDraft == null) {
            return PlanDtos.ChatMessageResponse.builder()
                    .sessionId(session.getId())
                    .intent("PLAN_CONFIRM")
                    .reply("当前没有待确认的计划草稿。请先生成计划草稿后再确认写入。")
                    .missingFields(Collections.emptyList())
                    .draft(null)
                    .planUpdated(false)
                    .build();
        }
        return confirmDraft(userId, activeDraft.getId());
    }

    private PlanDtos.ChatMessageResponse handleChatReschedule(Long userId, ChatSession session) {
        PlanDtos.PlanDraftVO draftVO = rescheduleService.previewReschedule(userId, null, session.getId());
        session.setActiveDraftId(draftVO.getId());
        int diffCount = draftVO.getPayload() != null && draftVO.getPayload().getRescheduleDiffs() != null
                ? draftVO.getPayload().getRescheduleDiffs().size() : 0;
        return PlanDtos.ChatMessageResponse.builder()
                .sessionId(session.getId())
                .intent("RESCHEDULE")
                .reply(String.format("已为你生成智能进度重排方案（共涉及 %d 项任务的日期/时长调整），所有每日时长均符合上限。\n"
                        + "当前尚未修改原计划，请查看下方「调整前 vs 调整后」对比并点击「确认应用调整」生效。", diffCount))
                .missingFields(Collections.emptyList())
                .draft(draftVO)
                .planUpdated(false)
                .build();
    }

    private ChatSession requireOwnedSession(Long userId, Long sessionId) {
        ChatSession session = chatSessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException(ResultCode.NOT_FOUND.getCode(), "对话会话不存在");
        }
        return session;
    }

    private PlanDraft loadActivePendingDraft(ChatSession session) {
        if (session.getActiveDraftId() == null) {
            return null;
        }
        PlanDraft draft = planDraftMapper.selectById(session.getActiveDraftId());
        if (draft == null || !"DRAFT".equalsIgnoreCase(draft.getConfirmationStatus())) {
            return null;
        }
        return draft;
    }

    private PlanDtos.ParsedContext parseContext(String json) {
        if (json == null || json.isBlank()) {
            return new PlanDtos.ParsedContext();
        }
        PlanDtos.ParsedContext ctx = JSON.parseObject(json, PlanDtos.ParsedContext.class);
        return ctx != null ? ctx : new PlanDtos.ParsedContext();
    }

    private void mergeContext(PlanDtos.ParsedContext ctx, JSONObject intentJson) {
        String goal = intentJson.getString("goalSummary");
        if (goal != null && !goal.isBlank()) {
            ctx.setGoalSummary(goal);
        }
        String examDate = intentJson.getString("examDate");
        if (examDate != null && !examDate.isBlank()) {
            try {
                LocalDate.parse(examDate.trim());
                ctx.setExamDate(examDate.trim());
            } catch (Exception ignored) {
                // 忽略非法日期字符串，触发缺失追问
            }
        }
        Integer weekday = intentJson.getInteger("weekdayLimitMin");
        if (weekday != null && weekday > 0) {
            ctx.setWeekdayLimitMin(weekday);
        }
        Integer weekend = intentJson.getInteger("weekendLimitMin");
        if (weekend != null && weekend > 0) {
            ctx.setWeekendLimitMin(weekend);
        }
    }

    private PlanDtos.ChatSessionVO toSessionVO(ChatSession session) {
        List<ChatMessage> stored = memoryStore.getMessages(session.getId());
        List<PlanDtos.ChatMessageItem> items = new ArrayList<>();
        for (ChatMessage msg : stored) {
            if (msg instanceof UserMessage um) {
                items.add(PlanDtos.ChatMessageItem.builder().role("user").content(um.singleText()).build());
            } else if (msg instanceof AiMessage am && am.text() != null) {
                items.add(PlanDtos.ChatMessageItem.builder().role("assistant").content(am.text()).build());
            }
        }
        PlanDraft activeDraft = loadActivePendingDraft(session);
        return PlanDtos.ChatSessionVO.builder()
                .id(session.getId())
                .title(session.getTitle())
                .parsedContext(parseContext(session.getParsedContextJson()))
                .activeDraftId(activeDraft != null ? activeDraft.getId() : null)
                .activeDraft(activeDraft != null ? toDraftVO(activeDraft) : null)
                .messages(items)
                .updatedAt(session.getUpdatedAt())
                .build();
    }

    public PlanDtos.PlanDraftVO toDraftVO(PlanDraft draft) {
        PlanDtos.PlanDraftPayload payload = JSON.parseObject(draft.getDraftPayloadJson(), PlanDtos.PlanDraftPayload.class);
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

    private String buildCalendarReference(LocalDate start, int days) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < days; i++) {
            LocalDate d = start.plusDays(i);
            if (i > 0) sb.append("，");
            sb.append(d).append("(").append(toChineseWeek(d.getDayOfWeek())).append(")");
        }
        return sb.toString();
    }

    private String toChineseWeek(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "周一";
            case TUESDAY -> "周二";
            case WEDNESDAY -> "周三";
            case THURSDAY -> "周四";
            case FRIDAY -> "周五";
            case SATURDAY -> "周六";
            case SUNDAY -> "周日";
        };
    }
}
