package org.example.assistant.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

public class FeatureDtos {

    @Data
    public static class FocusRecordRequest {
        @NotNull(message = "专注时长不能为空")
        @Min(value = 1, message = "专注时长至少为 1 分钟")
        private Integer durationMinutes;

        private String note;

        private Boolean markTaskDone;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChapterProgressVO {
        private int chapterNumber;
        private String chapterTitle;
        private int totalTasks;
        private int doneTasks;
        private int estimatedMinutes;
        private int actualMinutes;
        private int completionRate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyMinutesVO {
        private String date;
        private int estimatedMinutes;
        private int actualMinutes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DashboardSummaryVO {
        private boolean hasActivePlan;
        private String planTitle;
        private String examDate;
        private int totalTasks;
        private int doneTasks;
        private int pendingTasks;
        private int overdueTasks;
        private int completionRate;
        private int totalEstimatedMinutes;
        private int totalActualMinutes;
        private List<ChapterProgressVO> chapterProgress;
        private List<DailyMinutesVO> dailyMinutes;
    }
}
