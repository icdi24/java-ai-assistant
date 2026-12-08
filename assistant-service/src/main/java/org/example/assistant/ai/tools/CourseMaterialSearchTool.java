package org.example.assistant.ai.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import org.example.assistant.io.CourseMaterialLoader;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * LangChain4j @Tool：大文档模式下的本地 BM25 / 关键词课程资料检索工具
 */
@Component
@RequiredArgsConstructor
public class CourseMaterialSearchTool {

    private final CourseMaterialLoader courseMaterialLoader;

    @Tool("按关键词或主题从本地课程资料中检索最相关的章节及知识点原文，用于生成或核对带准确出处的学习任务")
    public String searchCourseMaterial(@P("要检索的课程知识点关键词，例如：泛型、I/O、多线程、JDBC") String query) {
        CourseMaterialLoader.CourseDocument doc = courseMaterialLoader.loadCurrentMaterial();
        List<CourseMaterialLoader.CourseChapter> matches = courseMaterialLoader.searchChaptersByBm25(doc, query, 3);
        if (matches.isEmpty()) {
            return "未在课程资料《" + doc.getTitle() + "》中找到与「" + query + "」直接匹配的章节。";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("在《").append(doc.getTitle()).append("》中检索到以下相关章节：\n");
        for (CourseMaterialLoader.CourseChapter ch : matches) {
            sb.append("\n").append(ch.getRawText()).append("\n");
        }
        return sb.toString();
    }
}
