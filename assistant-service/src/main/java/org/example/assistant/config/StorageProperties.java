package org.example.assistant.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 本地文件存储路径配置（支持从根目录或 assistant-service 目录启动时自动定位 data/）
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "assistant.storage")
public class StorageProperties {

    private String dataDir = "./data";
    private String materialFile = "java-review-outline.txt";
    private String scheduleFile = "schedule.txt";
    private String auditLogFile = "assistant-audit.txt";
    private int smallDocCharThreshold = 12000;

    public Path resolveDataDir() {
        Path direct = Paths.get(dataDir).toAbsolutePath().normalize();
        if (Files.exists(direct.resolve("materials").resolve(materialFile))) {
            return direct;
        }
        Path parentData = Paths.get("..").resolve(dataDir).toAbsolutePath().normalize();
        if (Files.exists(parentData.resolve("materials").resolve(materialFile))) {
            return parentData;
        }
        return direct;
    }

    public Path resolveMaterialPath() {
        return resolveDataDir().resolve("materials").resolve(materialFile);
    }

    public Path resolveSchedulePath() {
        return resolveDataDir().resolve("schedules").resolve(scheduleFile);
    }

    public Path resolveAuditLogPath() {
        return resolveDataDir().resolve("logs").resolve(auditLogFile);
    }
}
