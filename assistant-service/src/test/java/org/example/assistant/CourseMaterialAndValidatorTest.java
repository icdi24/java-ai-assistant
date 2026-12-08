package org.example.assistant;

import org.example.assistant.ai.PlanValidator;
import org.example.assistant.config.StorageProperties;
import org.example.assistant.dto.PlanDtos;
import org.example.assistant.io.CourseMaterialLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CourseMaterialAndValidatorTest {

    private CourseMaterialLoader materialLoader;
    private PlanValidator planValidator;
    private CourseMaterialLoader.CourseDocument doc;

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties();
        materialLoader = new CourseMaterialLoader(props);
        planValidator = new PlanValidator();
        doc = materialLoader.loadCurrentMaterial();
    }

    @Test
    @DisplayName("课程资料加载器：应准确解析默认 Java 复习大纲全部 13 章并支持 BM25 检索")
    void shouldParseAll13ChaptersAndSupportBm25Search() {
        assertEquals("java-review-outline.txt", doc.getFileName());
        assertEquals(13, doc.getChapters().size(), "默认复习大纲应解析出 13 章");
        assertFalse(doc.isLargeDocument(), "默认大纲约 1800 字，应命中自动小文档模式");
        assertEquals("第一章 Java 概述", doc.getChapters().get(0).getFullTitle());
        assertEquals("第十三章 数据库", doc.getChapters().get(12).getFullTitle());

        List<CourseMaterialLoader.CourseChapter> jdbcHits = materialLoader.searchChaptersByBm25(doc, "JDBC PreparedStatement 事务", 2);
        assertFalse(jdbcHits.isEmpty());
        assertEquals(13, jdbcHits.get(0).getChapterNumber(), "BM25 检索 JDBC 应排第一为第十三章");

        List<CourseMaterialLoader.CourseChapter> ioHits = materialLoader.searchChaptersByBm25(doc, "try-with-resources 缓冲流", 2);
        assertFalse(ioHits.isEmpty());
        assertEquals(10, ioHits.get(0).getChapterNumber(), "BM25 检索 try-with-resources 应命中第十章");
    }

    @Test
    @DisplayName("PlanValidator：合法计划应通过校验；超工作日时长上限与幻觉出处应被严格拦截")
    void shouldValidateDurationLimitsAndMaterialSources() {
        // 1. 合法计划（2026-12-09 周三 45 分钟，出处真实可查）
        PlanDtos.PlanDraftPayload valid = PlanDtos.PlanDraftPayload.builder()
                .title("Java 期末复习")
                .examDate("2026-12-15")
                .weekdayLimitMin(45)
                .weekendLimitMin(90)
                .tasks(List.of(
                        PlanDtos.TaskDraftItem.builder()
                                .taskName("复习 Java I/O 缓冲流与异常关闭")
                                .taskDate("2026-12-09")
                                .estimatedMinutes(45)
                                .sourceChapter("第十章 I/O")
                                .sourceDetail("区分字节流与字符流，掌握缓冲流及 try-with-resources")
                                .build()
                ))
                .build();
        PlanValidator.ValidationResult okRes = planValidator.validate(valid, doc);
        assertTrue(okRes.isPassed(), "合法计划应通过校验，实际错误: " + okRes.getErrors());
        assertEquals(45, okRes.getDailyTotals().get("2026-12-09"));

        // 2. 工作日总时长超限（25 + 30 = 55 > 45）
        PlanDtos.PlanDraftPayload overLimit = PlanDtos.PlanDraftPayload.builder()
                .weekdayLimitMin(45)
                .weekendLimitMin(90)
                .tasks(List.of(
                        PlanDtos.TaskDraftItem.builder()
                                .taskName("复习泛型")
                                .taskDate("2026-12-09")
                                .estimatedMinutes(25)
                                .sourceChapter("第七章 泛型")
                                .sourceDetail("泛型类、泛型方法与通配符")
                                .build(),
                        PlanDtos.TaskDraftItem.builder()
                                .taskName("复习字符串")
                                .taskDate("2026-12-09")
                                .estimatedMinutes(30)
                                .sourceChapter("第八章 字符串")
                                .sourceDetail("String 不可变性与 equals、StringBuilder")
                                .build()
                ))
                .build();
        PlanValidator.ValidationResult overRes = planValidator.validate(overLimit, doc);
        assertFalse(overRes.isPassed());
        assertTrue(overRes.getErrors().stream().anyMatch(e -> e.contains("超过每日上限")));

        // 3. 幻觉章节拦截
        PlanDtos.PlanDraftPayload hallucinated = PlanDtos.PlanDraftPayload.builder()
                .weekdayLimitMin(45)
                .weekendLimitMin(90)
                .tasks(List.of(
                        PlanDtos.TaskDraftItem.builder()
                                .taskName("学习量子计算")
                                .taskDate("2026-12-10")
                                .estimatedMinutes(30)
                                .sourceChapter("第十四章 量子计算")
                                .sourceDetail("量子比特与纠缠态")
                                .build()
                ))
                .build();
        PlanValidator.ValidationResult halRes = planValidator.validate(hallucinated, doc);
        assertFalse(halRes.isPassed());
        assertTrue(halRes.getErrors().stream().anyMatch(e -> e.contains("不存在")));
    }
}
