package org.example.assistant.ai;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * LangChain4j AiServices 声明式智能体接口：
 * 用于挂载 LocalScheduleTool 与 CourseMaterialSearchTool 执行受控 Tool Calling。
 */
public interface StudyAssistantAgent {

    @SystemMessage("""
            你是严谨的个人 AI 学习任务助理执行器。
            当收到已确认草稿的写入指令时，你必须调用 writeScheduleToLocalFile 工具，严格传入指令中给出的 draftId 和 confirmToken。
            不要编造任何参数，调用工具完成后用简洁友好的中文总结执行结果。
            """)
    String executeConfirmedWrite(@UserMessage String instruction);

    @SystemMessage("""
            你是专业严谨的 Java 学习规划专家。
            当前课程资料较大，请先调用 searchCourseMaterial 工具检索与学习目标最相关的章节与知识点原文，
            然后严格按照用户要求的 JSON Schema 输出复习计划，确保每项任务都有真实可查的资料出处与合理的时长。
            """)
    String generatePlanWithSearchTool(@UserMessage String prompt);
}
