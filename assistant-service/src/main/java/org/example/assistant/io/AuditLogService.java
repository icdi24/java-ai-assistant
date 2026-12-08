package org.example.assistant.io;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.config.StorageProperties;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 线程安全本地 .txt 审计日志服务：
 * - 记录计划生成、修改、确认、本地日程写入、状态更新、逾期提醒、智能重排、ICS 导出等关键操作；
 * - 内置密钥脱敏正则过滤器，严格杜绝 API Key / Bearer Token / 密码写入日志文件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Pattern SK_KEY_PATTERN = Pattern.compile("sk-[A-Za-z0-9._\\-]{8,}");
    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9._\\-]{8,}");
    private static final Pattern SECRET_KV_PATTERN = Pattern.compile("(?i)(api[_-]?key|password|secret|authorization)\\s*[:=]\\s*[^\\s,;\"]+");

    private final StorageProperties storageProperties;

    public synchronized void record(String operation, Long userId, String result, String detail) {
        Path logPath = storageProperties.resolveAuditLogPath();
        String sanitizedDetail = sanitize(detail);
        String line = String.format("[%s] [OP=%s] [USER=%s] [RESULT=%s] %s",
                LocalDateTime.now().format(TS_FMT),
                operation,
                userId != null ? userId : "SYSTEM",
                result,
                sanitizedDetail);
        try {
            Files.createDirectories(logPath.getParent());
            try (BufferedWriter writer = Files.newBufferedWriter(
                    logPath,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND)) {
                writer.write(line);
                writer.newLine();
            }
        } catch (IOException e) {
            log.error("写入本地审计日志失败: {}", logPath, e);
        }
    }

    /**
     * 密钥脱敏过滤器：屏蔽 sk-*、Bearer * 及常见敏感键值对
     */
    public String sanitize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String clean = text.replace("\r", " ").replace("\n", " | ");
        clean = SK_KEY_PATTERN.matcher(clean).replaceAll("[REDACTED_API_KEY]");
        clean = BEARER_PATTERN.matcher(clean).replaceAll("Bearer [REDACTED]");
        clean = SECRET_KV_PATTERN.matcher(clean).replaceAll("$1=[REDACTED]");
        return clean;
    }

    /**
     * 读取最近 N 条审计日志（按倒序或正序返回）
     */
    public synchronized List<String> readRecentLogs(int limit) {
        Path logPath = storageProperties.resolveAuditLogPath();
        if (!Files.exists(logPath)) {
            return Collections.emptyList();
        }
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(logPath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    lines.add(line);
                }
            }
        } catch (IOException e) {
            log.error("读取审计日志失败: {}", logPath, e);
            return Collections.emptyList();
        }
        if (limit <= 0 || lines.size() <= limit) {
            return lines;
        }
        return new ArrayList<>(lines.subList(lines.size() - limit, lines.size()));
    }
}
