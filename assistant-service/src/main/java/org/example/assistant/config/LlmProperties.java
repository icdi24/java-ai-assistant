package org.example.assistant.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 大模型接入配置（主模型：阿里云百炼 OpenAI 兼容协议；备用回退：DeepSeek）
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "assistant.llm")
public class LlmProperties {

    private String apiKey;
    private String baseUrl = "https://ws-fc0kv4ztly8ubeuv.cn-beijing.maas.aliyuncs.com/compatible-mode/v1";
    private String model = "qwen3.7-plus";
    private double temperature = 0.2;
    private int timeoutSeconds = 90;
    private Fallback fallback = new Fallback();

    @Data
    public static class Fallback {
        private String apiKey;
        private String baseUrl = "https://api.deepseek.com/v1";
        private String model = "deepseek-chat";
    }
}
