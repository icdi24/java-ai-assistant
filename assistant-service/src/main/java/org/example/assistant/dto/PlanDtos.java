package org.example.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class PlanDtos {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParsedContext {
        private String goalSummary;
        private String examDate;
        private Integer weekdayLimitMin;
        private Integer weekendLimitMin;
        private String notes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TaskDraftItem {
        private Long taskId;
        private String taskName;
        private String taskDate;
        private Integer estimatedMinutes;
        private String sourceChapter;
        private String sourceDetail;
        private Boolean changed;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RescheduleDiffItem {
        private Long taskId;
        private String taskName;
        private String beforeDate;
        private String afterDate;
        private Integer beforeMinutes;
        private Integer afterMinutes;
        private String sourceChapter;
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanDraftPayload {
        private String title;
        private String goalSummary;
        private String examDate;
        private Integer weekdayLimitMin;
        private Integer weekendLimitMin;
        private String materialName;
        @Builder.Default
        private List<TaskDraftItem> tasks = new ArrayList<>();
        private Map<String, Integer> dailyTotals;
        @Builder.Default
        private List<String> validationWarnings = new ArrayList<>();
        @Builder.Default
        private List<RescheduleDiffItem> rescheduleDiffs = new ArrayList<>();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanDraftVO {
        private Long id;
        private Long sessionId;
        private String draftType;
        private Long targetPlanId;
        private PlanDraftPayload payload;
        private Boolean validationPassed;
        private String confirmationStatus;
        private LocalDateTime confirmedAt;
    }

    @Data
    public static class ChatMessageRequest {
        @NotBlank(message = "消息内容不能为空")
        private String message;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChatMessageItem {
        private String role;
        private String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChatSessionVO {
        private Long id;
        private String title;
        private ParsedContext parsedContext;
        private Long activeDraftId;
        private PlanDraftVO activeDraft;
        private List<ChatMessageItem> messages;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChatMessageResponse {
        private Long sessionId;
        private String reply;
        private String intent;
        private List<String> missingFields;
        private PlanDraftVO draft;
        private boolean planUpdated;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanWithTasksVO {
        private StudyPlan plan;
        private List<StudyTask> tasks;
        private int overdueCount;
    }

    @Data
    public static class TaskStatusUpdateRequest {
        @NotBlank(message = "任务状态不能为空（PENDING 或 DONE）")
        private String status;
    }
}
