package org.example.assistant;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 基于 LangChain4j 的个人 AI 任务助理启动类
 */
@SpringBootApplication(scanBasePackages = "org.example")
@MapperScan("org.example.assistant.mapper")
public class AssistantApplication {

    public static void main(String[] args) {
        loadDotEnvIfPresent();
        SpringApplication.run(AssistantApplication.class, args);
    }

    /**
     * 轻量读取根目录 .env 文件并注入系统属性（仅在环境变量未显式配置时生效），
     * 便于本地 IDE 与命令行启动，同时保证密钥不写入源码与 application.yml。
     */
    private static void loadDotEnvIfPresent() {
        Path[] candidates = new Path[]{
                Paths.get(".env"),
                Paths.get("..", ".env")
        };
        for (Path path : candidates) {
            if (Files.isRegularFile(path)) {
                try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                            continue;
                        }
                        int idx = trimmed.indexOf('=');
                        if (idx <= 0) {
                            continue;
                        }
                        String key = trimmed.substring(0, idx).trim();
                        String value = trimmed.substring(idx + 1).trim();
                        if (System.getenv(key) == null && System.getProperty(key) == null) {
                            System.setProperty(key, value);
                        }
                    }
                } catch (IOException ignored) {
                    // .env 为可选本地开发文件，读取失败不阻断启动
                }
                break;
            }
        }
    }
}
