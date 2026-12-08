package org.example.assistant.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.io.CourseMaterialLoader;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * 计划草稿 Java 严格校验器：
 * 1. 必填字段与格式校验（任务名、ISO 日期 yyyy-MM-dd、正整数预计用时、资料出处章节与知识点）；
 * 2. 每日时长上限校验（工作日合计 <= weekdayLimitMin，周末合计 <= weekendLimitMin）；
 * 3. 资料出处真实可查性校验（章节必须真实存在于课程资料中，且知识点与原文内容有关键词匹配，防止大模型幻觉）。
 */
@Component
public class PlanValidator {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ValidationResult {
        private boolean passed;
        @Builder.Default
        private List<String> errors = new ArrayList<>();
        @Builder.Default
        private Map<String, Integer> dailyTotals = new TreeMap<>();
    }

    public ValidationResult validate(PlanDtos.PlanDraftPayload payload,
                                     CourseMaterialLoader.CourseDocument materialDoc) {
        List<String> errors = new ArrayList<>();
        Map<String, Integer> dailyTotals = new TreeMap<>();

        if (payload == null) {
            return ValidationResult.builder()
                    .passed(false)
                    .errors(List.of("计划草稿内容为空"))
                    .build();
        }
        if (payload.getTasks() == null || payload.getTasks().isEmpty()) {
            errors.add("计划至少需要包含 1 项具体学习任务");
            return ValidationResult.builder().passed(false).errors(errors).build();
        }

        int weekdayLimit = payload.getWeekdayLimitMin() != null && payload.getWeekdayLimitMin() > 0
                ? payload.getWeekdayLimitMin() : 45;
        int weekendLimit = payload.getWeekendLimitMin() != null && payload.getWeekendLimitMin() > 0
                ? payload.getWeekendLimitMin() : 90;

        for (int i = 0; i < payload.getTasks().size(); i++) {
            PlanDtos.TaskDraftItem item = payload.getTasks().get(i);
            String prefix = "第 " + (i + 1) + " 项任务";

            if (item.getTaskName() == null || item.getTaskName().isBlank()) {
                errors.add(prefix + "缺少任务名称(taskName)");
            }

            LocalDate parsedDate = null;
            if (item.getTaskDate() == null || item.getTaskDate().isBlank()) {
                errors.add(prefix + "缺少执行日期(taskDate)");
            } else {
                try {
                    parsedDate = LocalDate.parse(item.getTaskDate().trim());
                } catch (DateTimeParseException e) {
                    errors.add(prefix + "日期格式非法(" + item.getTaskDate() + ")，必须为 yyyy-MM-dd");
                }
            }

            if (item.getEstimatedMinutes() == null || item.getEstimatedMinutes() <= 0) {
                errors.add(prefix + "预计用时(estimatedMinutes)必须为正整数");
            } else if (parsedDate != null) {
                String dateKey = parsedDate.toString();
                dailyTotals.merge(dateKey, item.getEstimatedMinutes(), Integer::sum);
            }

            if (item.getSourceChapter() == null || item.getSourceChapter().isBlank()) {
                errors.add(prefix + "缺少资料出处章节(sourceChapter)");
            } else if (item.getSourceDetail() == null || item.getSourceDetail().isBlank()) {
                errors.add(prefix + "缺少资料出处知识点(sourceDetail)");
            } else if (materialDoc != null && materialDoc.getChapters() != null && !materialDoc.getChapters().isEmpty()) {
                CourseMaterialLoader.CourseChapter matchedChapter = matchChapter(item.getSourceChapter(), materialDoc);
                if (matchedChapter == null) {
                    errors.add(prefix + "的资料出处章节「" + item.getSourceChapter() + "」在当前课程资料中不存在");
                } else {
                    // 规范化章节名，保证前端可直接精准定位原文
                    item.setSourceChapter(matchedChapter.getFullTitle());
                    if (!verifySourceDetailMatchesChapter(item.getSourceDetail(), matchedChapter)) {
                        errors.add(prefix + "的出处知识点「" + item.getSourceDetail()
                                + "」与「" + matchedChapter.getFullTitle() + "」原文内容不匹配");
                    }
                }
            }
        }

        // 校验每日总时长上限
        for (Map.Entry<String, Integer> entry : dailyTotals.entrySet()) {
            LocalDate date = LocalDate.parse(entry.getKey());
            int total = entry.getValue();
            boolean isWeekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
            int limit = isWeekend ? weekendLimit : weekdayLimit;
            if (total > limit) {
                String dayType = isWeekend ? "周末" : "工作日";
                errors.add(String.format("日期 %s（%s）累计用时 %d 分钟，超过每日上限 %d 分钟",
                        date, dayType, total, limit));
            }
        }

        payload.setDailyTotals(dailyTotals);
        return ValidationResult.builder()
                .passed(errors.isEmpty())
                .errors(errors)
                .dailyTotals(dailyTotals)
                .build();
    }

    public CourseMaterialLoader.CourseChapter matchChapter(String sourceChapter,
                                                           CourseMaterialLoader.CourseDocument doc) {
        if (sourceChapter == null || doc == null) {
            return null;
        }
        String normalized = sourceChapter.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        for (CourseMaterialLoader.CourseChapter ch : doc.getChapters()) {
            String fullNorm = ch.getFullTitle().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
            String labelNorm = ch.getChapterLabel().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
            String titleNorm = ch.getChapterTitle().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
            if (fullNorm.equals(normalized)
                    || normalized.contains(fullNorm)
                    || fullNorm.contains(normalized)
                    || (normalized.contains(labelNorm) && normalized.contains(titleNorm))
                    || normalized.equals(labelNorm)
                    || normalized.equals(titleNorm)) {
                return ch;
            }
        }
        return null;
    }

    private boolean verifySourceDetailMatchesChapter(String sourceDetail,
                                                     CourseMaterialLoader.CourseChapter chapter) {
        String chapterRaw = chapter.getRawText().toLowerCase(Locale.ROOT);
        List<String> detailTokens = CourseMaterialLoader.tokenize(sourceDetail);
        if (detailTokens.isEmpty()) {
            return false;
        }
        int hits = 0;
        for (String token : new HashSet<>(detailTokens)) {
            if (token.length() >= 2 && chapterRaw.contains(token)) {
                hits++;
            }
        }
        // 至少命中 1 个二字词或英文关键词；若全是单字则放宽检查单字命中
        if (hits >= 1) {
            return true;
        }
        int charHits = 0;
        for (String token : new HashSet<>(detailTokens)) {
            if (chapterRaw.contains(token)) {
                charHits++;
            }
        }
        return charHits >= 2;
    }
}
