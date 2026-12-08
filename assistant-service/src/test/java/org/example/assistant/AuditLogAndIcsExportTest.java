package org.example.assistant;

import org.example.assistant.config.StorageProperties;
import org.example.assistant.entity.StudyPlan;
import org.example.assistant.entity.StudyTask;
import org.example.assistant.io.AuditLogService;
import org.example.assistant.service.IcsExportService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuditLogAndIcsExportTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("AuditLogService：必须彻底脱敏 sk-* API Key、Bearer Token 与密码字段")
    void shouldRedactAllSecretsInAuditLog() {
        StorageProperties props = new StorageProperties();
        props.setDataDir(tempDir.toString());
        AuditLogService auditLogService = new AuditLogService(props);

        String dangerous = "调用失败 api_key=sk-test-1234567890abcdef Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.secret.sig password=mySecret123";
        auditLogService.record("SECURITY_TEST", 1L, "OK", dangerous);

        List<String> lines = auditLogService.readRecentLogs(10);
        assertEquals(1, lines.size());
        String line = lines.get(0);
        assertFalse(line.contains("sk-test-"), "日志中严禁出现真实或模拟 sk- 密钥");
        assertFalse(line.contains("eyJhbGci"), "日志中严禁出现 Bearer Token");
        assertFalse(line.contains("mySecret123"), "日志中严禁出现明文密码");
        assertTrue(line.contains("[REDACTED"), "应替换为脱敏占位符");
    }

    @Test
    @DisplayName("IcsExportService：生成符合 RFC 5545 规范的标准 .ics 日历文件")
    void shouldGenerateValidRfc5545IcsCalendar() {
        IcsExportService icsService = new IcsExportService(null, null, null);

        StudyPlan plan = new StudyPlan();
        plan.setId(100L);
        plan.setTitle("Java 期末冲刺计划");

        StudyTask t1 = new StudyTask();
        t1.setId(1L);
        t1.setTaskName("复习多线程与同步机制");
        t1.setTaskDate(LocalDate.of(2026, 12, 10));
        t1.setEstimatedMinutes(45);
        t1.setSourceChapter("第十一章 线程");
        t1.setSourceDetail("Thread、Runnable、synchronized 与 wait/notify");
        t1.setStatus("PENDING");

        StudyTask t2 = new StudyTask();
        t2.setId(2L);
        t2.setTaskName("JDBC 与数据库事务综合练习");
        t2.setTaskDate(LocalDate.of(2026, 12, 12));
        t2.setEstimatedMinutes(60);
        t2.setSourceChapter("第十三章 数据库");
        t2.setSourceDetail("Connection、PreparedStatement、ResultSet 和事务提交回滚");
        t2.setStatus("DONE");

        String ics = icsService.buildIcsContent(plan, List.of(t1, t2));
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"));
        assertTrue(ics.contains("VERSION:2.0\r\n"));
        assertTrue(ics.contains("BEGIN:VEVENT\r\n"));
        assertTrue(ics.contains("DTSTART;TZID=Asia/Shanghai:20261210T200000\r\n"));
        assertTrue(ics.contains("DTEND;TZID=Asia/Shanghai:20261210T204500\r\n"));
        assertTrue(ics.contains("DTSTART;TZID=Asia/Shanghai:20261212T100000\r\n"));
        assertTrue(ics.contains("SUMMARY:复习多线程与同步机制\r\n"));
        assertTrue(ics.contains("STATUS:COMPLETED\r\n"));
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"));
    }
}
