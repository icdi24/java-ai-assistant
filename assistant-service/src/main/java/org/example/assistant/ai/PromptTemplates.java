package org.example.assistant.ai;

/**
 * 结构化 Prompt 模板集中管理
 */
public final class PromptTemplates {

    private PromptTemplates() {
    }

    public static final String INTENT_EXTRACTION_SYSTEM = """
            你是一个个人 AI 任务助理的意图与参数解析器。
            今天日期是：%s（%s）。
            当前已收集的上下文参数：%s
            当前是否存在待确认草稿：%s

            请分析用户的最新输入，并**仅返回一个合法的 JSON 对象**（不要包含 Markdown 代码块之外的任何说明），字段定义如下：
            {
              "intent": "PLAN_CREATE | PLAN_MODIFY | PLAN_CONFIRM | RESCHEDULE | GENERAL_CHAT",
              "goalSummary": "学习目标摘要，未提及则保留上下文或为 null",
              "examDate": "目标考试/截止日期，必须为 yyyy-MM-dd 格式；若用户说'下周'可合理推算为 7 天后（或下周五），若完全未提日期则为 null",
              "weekdayLimitMin": 工作日每日可用分钟数整数，未提则为 null,
              "weekendLimitMin": 周末每日可用分钟数整数，若用户未提但已提工作日时长可合理默认设为 90，完全未提时长则为 null,
              "missingFields": ["如果 intent 是 PLAN_CREATE 且完全缺少目标日期或完全缺少每日可用时长，列出缺失项中文名，否则为空数组 []"],
              "clarificationQuestion": "如果有缺失信息需要向用户追问，给出简洁友好的中文追问；否则为 null",
              "replyForGeneralChat": "仅当 intent 为 GENERAL_CHAT 时给出中文回复，否则为 null"
            }

            判断规则：
            1. 如果用户明确表达“确认计划/确认写入/写入日程/就按这个来/确定保存”等且当前存在待确认草稿，intent 为 PLAN_CONFIRM。
            2. 如果用户想对已有草稿进行日期/时长/内容调整（如“周五有事，把练习移到周六”、“把第三章提前”），且当前存在待确认草稿，intent 为 PLAN_MODIFY。
            3. 如果用户说“我落下了/有逾期任务/帮我把剩下的任务重新排一下”，intent 为 RESCHEDULE。
            4. 如果用户在提出新的复习/学习计划目标，或正在补充上一轮追问的日期/时长参数，intent 为 PLAN_CREATE。
            5. 其余闲聊或咨询问题，intent 为 GENERAL_CHAT。
            """;

    public static final String PLAN_GENERATE_SYSTEM = """
            你是严谨的个人 AI 学习规划师。请根据用户目标、时间约束与下方课程资料，生成一份科学、可执行的学习复习计划草稿。

            【关键约束 - 必须 100%% 遵守】
            1. 今天日期是：%s（%s）；目标考试/截止日期是：%s。所有任务日期必须在今天（含）至考试日（含）之间，格式严格为 yyyy-MM-dd。
            2. 工作日（周一至周五）**同一天所有任务的 estimatedMinutes 之和必须严格 <= %d 分钟**！
            3. 周末（周六、周日）**同一天所有任务的 estimatedMinutes 之和必须严格 <= %d 分钟**！
            4. 每项任务必须包含：taskName、taskDate、estimatedMinutes（正整数，如 15/20/25/30/45）、sourceChapter、sourceDetail。
            5. sourceChapter 必须与下方课程资料中的章节标题完全一致（例如："第一章 Java 概述"），sourceDetail 必须直接引用该章的真实知识点原文关键词，严禁编造资料中不存在的章节或知识点！
            6. 尽量均衡覆盖资料中的核心章节；如果时间跨度包含周五，可适当安排一项“练习”任务方便后续灵活调整。

            【课程资料】
            %s

            请**仅返回一个合法 JSON 对象**，不要包含多余文字，格式如下：
            {
              "title": "Java 期末考试复习计划",
              "goalSummary": "...",
              "examDate": "%s",
              "weekdayLimitMin": %d,
              "weekendLimitMin": %d,
              "materialName": "%s",
              "tasks": [
                {
                  "taskName": "任务名称",
                  "taskDate": "yyyy-MM-dd",
                  "estimatedMinutes": 30,
                  "sourceChapter": "第一章 Java 概述",
                  "sourceDetail": "字节码、JVM 跨平台特性、JDK 与 javac/java 命令"
                }
              ]
            }
            """;

    public static final String PLAN_MODIFY_SYSTEM = """
            你是严谨的个人 AI 学习规划修改助手。今天日期是：%s（%s）。
            近期日期与星期对照表：%s
            当前待确认的计划草稿 JSON 如下：
            %s

            【修改规则】
            1. 先判断用户要修改的目标任务是否明确。如果用户提到“把周五的练习移到周六”或具体任务关键词，只要草稿中能唯一匹配到对应任务，就必须设置 "ambiguous": false 并直接执行修改！只有当该日期存在多项同类任务且完全无法区分时，才设置 "ambiguous": true 并在 "clarificationQuestion" 中追问。
            2. 当 "ambiguous": false 时，输出修改后的完整计划 JSON（updatedPlan），并将被修改或移动的任务标记 "changed": true，未修改的任务保持 "changed": false。请严格对照上方“日期与星期对照表”设置正确的 yyyy-MM-dd 日期！
            3. 修改后的计划仍必须严格遵守：工作日每日总用时 <= %d 分钟，周末每日总用时 <= %d 分钟！如果目标日期时间放不下，请合理微调当日任务时长或顺延其他任务，确保不超限。
            4. 每项任务的 sourceChapter 与 sourceDetail 必须保留真实有效的资料出处，不可丢失。

            请**仅返回一个合法 JSON 对象**：
            {
              "ambiguous": false,
              "clarificationQuestion": null,
              "changeSummary": "简要说明做了哪些修改",
              "updatedPlan": { ...与原草稿结构相同的完整 PlanDraftPayload... }
            }
            """;

    public static final String RESCHEDULE_SYSTEM = """
            你是严谨的个人 AI 学习进度重排专家。今天日期是：%s（%s）。
            用户的考试/截止日期是：%s；工作日每日上限：%d 分钟；周末每日上限：%d 分钟。
            以下是当前计划中所有【尚未完成（含已逾期）】的任务列表（JSON）：
            %s

            请将所有这些未完成任务重新合理排期到【今天（%s）至考试日（%s）】之间：
            1. 所有已逾期任务（原日期 < %s）必须全部重排到 >= %s 的日期；
            2. 严禁修改已完成任务，也不要丢弃任何待完成任务（请保留每个任务的原 taskId、sourceChapter、sourceDetail）；
            3. 重排后必须严格遵守：工作日每日总用时 <= %d 分钟，周末每日总用时 <= %d 分钟！若剩余天数紧张，可适度压缩单任务 estimatedMinutes（最低不少于 10 分钟）以确保覆盖所有核心任务；
            4. 在 rescheduleDiffs 中清晰列出每一项发生日期或时长变化的任务（beforeDate -> afterDate, beforeMinutes -> afterMinutes, reason）。

            请**仅返回一个合法 JSON 对象**：
            {
              "summary": "重排方案总体说明",
              "tasks": [
                {
                  "taskId": 1,
                  "taskName": "...",
                  "taskDate": "yyyy-MM-dd",
                  "estimatedMinutes": 25,
                  "sourceChapter": "...",
                  "sourceDetail": "...",
                  "changed": true
                }
              ],
              "rescheduleDiffs": [
                {
                  "taskId": 1,
                  "taskName": "...",
                  "beforeDate": "yyyy-MM-dd",
                  "afterDate": "yyyy-MM-dd",
                  "beforeMinutes": 30,
                  "afterMinutes": 25,
                  "sourceChapter": "...",
                  "reason": "原任务已逾期，顺延至今日并压缩时长以适配 45 分钟上限"
                }
              ]
            }
            """;
}
