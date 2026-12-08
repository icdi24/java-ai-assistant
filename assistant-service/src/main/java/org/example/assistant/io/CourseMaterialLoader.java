package org.example.assistant.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.config.StorageProperties;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 本地课程资料解析与自适应双模式加载器：
 * - 使用 Java 标准字符缓冲流（Files.newBufferedReader + try-with-resources）解析章节化 .txt；
 * - 小文档（字符数 <= 阈值，默认 12,000）全量结构化注入提示词；
 * - 大文档（字符数 > 阈值）自动启用本地 Java BM25 / 关键词倒排检索，零外部向量库依赖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseMaterialLoader {

    private static final Pattern CHAPTER_PATTERN = Pattern.compile("^第([一二三四五六七八九十百0-9]+)章\\s*(.+)$");

    private final StorageProperties storageProperties;

    private volatile CourseDocument cachedDocument;
    private volatile long cachedLastModified = -1L;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CourseChapter {
        private int chapterNumber;
        private String chapterLabel;
        private String chapterTitle;
        private String fullTitle;
        private List<String> points;
        private int startLine;
        private int endLine;

        public String getRawText() {
            StringBuilder sb = new StringBuilder(fullTitle);
            for (String p : points) {
                sb.append("\n- ").append(p);
            }
            return sb.toString();
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CourseDocument {
        private String fileName;
        private String title;
        private int totalChars;
        private boolean largeDocument;
        private List<CourseChapter> chapters;
    }

    public CourseDocument loadCurrentMaterial() {
        Path materialPath = storageProperties.resolveMaterialPath();
        return loadFromPath(materialPath);
    }

    public CourseDocument loadFromPath(Path materialPath) {
        if (!Files.exists(materialPath)) {
            throw new IllegalStateException("课程资料文件不存在: " + materialPath);
        }
        try {
            long lastModified = Files.getLastModifiedTime(materialPath).toMillis();
            if (cachedDocument != null
                    && cachedLastModified == lastModified
                    && materialPath.getFileName().toString().equals(cachedDocument.getFileName())) {
                return cachedDocument;
            }
            CourseDocument doc = parseMaterial(materialPath, storageProperties.getSmallDocCharThreshold());
            if (materialPath.equals(storageProperties.resolveMaterialPath())) {
                cachedDocument = doc;
                cachedLastModified = lastModified;
            }
            return doc;
        } catch (IOException e) {
            throw new IllegalStateException("读取课程资料失败: " + materialPath, e);
        }
    }

    /**
     * 核心解析逻辑（支持测试直接传入自定义路径与阈值）
     */
    public CourseDocument parseMaterial(Path materialPath, int smallDocThreshold) throws IOException {
        List<CourseChapter> chapters = new ArrayList<>();
        String docTitle = materialPath.getFileName().toString();
        CourseChapter current = null;
        int lineNum = 0;
        int totalChars = 0;

        try (BufferedReader reader = Files.newBufferedReader(materialPath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                lineNum++;
                String trimmed = line.trim();
                totalChars += trimmed.length();
                if (trimmed.isEmpty()) {
                    continue;
                }
                Matcher matcher = CHAPTER_PATTERN.matcher(trimmed);
                if (matcher.matches()) {
                    if (current != null) {
                        current.setEndLine(lineNum - 1);
                        chapters.add(current);
                    }
                    int chNum = chapters.size() + 1;
                    String chLabel = "第" + matcher.group(1) + "章";
                    String chTitle = matcher.group(2).trim();
                    current = CourseChapter.builder()
                            .chapterNumber(chNum)
                            .chapterLabel(chLabel)
                            .chapterTitle(chTitle)
                            .fullTitle(chLabel + " " + chTitle)
                            .points(new ArrayList<>())
                            .startLine(lineNum)
                            .endLine(lineNum)
                            .build();
                } else if (current != null) {
                    String cleaned = trimmed.startsWith("-") ? trimmed.substring(1).trim() : trimmed;
                    if (!cleaned.isEmpty()) {
                        current.getPoints().add(cleaned);
                        current.setEndLine(lineNum);
                    }
                } else if (lineNum <= 3) {
                    docTitle = trimmed;
                }
            }
            if (current != null) {
                chapters.add(current);
            }
        }

        return CourseDocument.builder()
                .fileName(materialPath.getFileName().toString())
                .title(docTitle)
                .totalChars(totalChars)
                .largeDocument(totalChars > smallDocThreshold)
                .chapters(chapters)
                .build();
    }

    /**
     * 小文档模式：全量结构化章节与知识点注入提示词
     */
    public String formatForPrompt(CourseDocument doc) {
        StringBuilder sb = new StringBuilder();
        sb.append("《").append(doc.getTitle()).append("》（文件：").append(doc.getFileName()).append("，共 ")
                .append(doc.getChapters().size()).append(" 章）\n");
        if (!doc.isLargeDocument()) {
            for (CourseChapter ch : doc.getChapters()) {
                sb.append(ch.getFullTitle()).append("：\n");
                for (String pt : ch.getPoints()) {
                    sb.append("  - ").append(pt).append("\n");
                }
            }
        } else {
            sb.append("【大文档模式：仅注入目录，请调用 searchCourseMaterial 工具检索具体章节知识点】\n");
            for (CourseChapter ch : doc.getChapters()) {
                sb.append("- ").append(ch.getFullTitle()).append("（").append(ch.getPoints().size()).append(" 条知识点）\n");
            }
        }
        return sb.toString();
    }

    /**
     * 大文档模式：本地 Java BM25 章节检索（支持中英文混合分词）
     */
    public List<CourseChapter> searchChaptersByBm25(CourseDocument doc, String query, int topK) {
        if (doc == null || doc.getChapters().isEmpty() || query == null || query.isBlank()) {
            return Collections.emptyList();
        }
        List<String> queryTerms = tokenize(query);
        if (queryTerms.isEmpty()) {
            return Collections.emptyList();
        }
        List<CourseChapter> chapters = doc.getChapters();
        int n = chapters.size();
        List<List<String>> docTokens = new ArrayList<>(n);
        double avgDocLen = 0.0;
        for (CourseChapter ch : chapters) {
            List<String> tokens = tokenize(ch.getRawText());
            docTokens.add(tokens);
            avgDocLen += tokens.size();
        }
        avgDocLen = n > 0 ? avgDocLen / n : 1.0;

        // 统计每个词的文档频率 DF
        Map<String, Integer> df = new HashMap<>();
        for (String term : new HashSet<>(queryTerms)) {
            int count = 0;
            for (List<String> tokens : docTokens) {
                if (tokens.contains(term)) {
                    count++;
                }
            }
            df.put(term, count);
        }

        double k1 = 1.5;
        double b = 0.75;
        List<Map.Entry<CourseChapter, Double>> scored = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            List<String> tokens = docTokens.get(i);
            Map<String, Long> tfMap = tokens.stream()
                    .collect(Collectors.groupingBy(t -> t, Collectors.counting()));
            double score = 0.0;
            for (String term : queryTerms) {
                long tf = tfMap.getOrDefault(term, 0L);
                if (tf == 0) {
                    continue;
                }
                int termDf = df.getOrDefault(term, 0);
                double idf = Math.log(1.0 + (n - termDf + 0.5) / (termDf + 0.5));
                double denom = tf + k1 * (1.0 - b + b * (tokens.size() / avgDocLen));
                score += idf * ((tf * (k1 + 1.0)) / denom);
            }
            if (score > 0) {
                scored.add(Map.entry(chapters.get(i), score));
            }
        }

        scored.sort((a, bEntry) -> Double.compare(bEntry.getValue(), a.getValue()));
        return scored.stream()
                .limit(Math.max(1, topK))
                .map(Map.Entry::getKey)
                .toList();
    }

    /**
     * 轻量中英文分词：英文/数字按连续词切分，中文按单字 + 二元组（bigram）切分
     */
    public static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        List<String> tokens = new ArrayList<>();
        String lower = text.toLowerCase(Locale.ROOT);
        StringBuilder asciiBuf = new StringBuilder();
        StringBuilder cjkBuf = new StringBuilder();

        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                flushCjk(cjkBuf, tokens);
                asciiBuf.append(c);
            } else if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                flushAscii(asciiBuf, tokens);
                cjkBuf.append(c);
            } else {
                flushAscii(asciiBuf, tokens);
                flushCjk(cjkBuf, tokens);
            }
        }
        flushAscii(asciiBuf, tokens);
        flushCjk(cjkBuf, tokens);
        return tokens;
    }

    private static void flushAscii(StringBuilder buf, List<String> tokens) {
        if (!buf.isEmpty()) {
            tokens.add(buf.toString());
            buf.setLength(0);
        }
    }

    private static void flushCjk(StringBuilder buf, List<String> tokens) {
        if (!buf.isEmpty()) {
            String s = buf.toString();
            for (int i = 0; i < s.length(); i++) {
                tokens.add(String.valueOf(s.charAt(i)));
                if (i + 1 < s.length()) {
                    tokens.add(s.substring(i, i + 2));
                }
            }
            buf.setLength(0);
        }
    }
}
