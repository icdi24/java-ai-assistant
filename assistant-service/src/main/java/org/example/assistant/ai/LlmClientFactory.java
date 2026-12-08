package org.example.assistant.ai;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.http.client.HttpClient;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpRequest;
import dev.langchain4j.http.client.SuccessfulHttpResponse;
import dev.langchain4j.http.client.jdk.JdkHttpClient;
import dev.langchain4j.http.client.sse.ServerSentEventListener;
import dev.langchain4j.http.client.sse.ServerSentEventParser;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.assistant.config.LlmProperties;
import org.example.common.result.BizException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * 大模型客户端工厂（基于 LangChain4j 1.0.0 GA）：
 * - 统一采用 langchain4j-open-ai 对接 OpenAI 兼容协议；
 * - 主模型：阿里云百炼专属节点（默认 qwen3.7-plus，通过自定义 HttpClientBuilder 注入 enable_thinking=false 以获得秒级 JSON/Tool 响应）；
 * - 跨平台兜底：当主模型调用失败且配置了 DEEPSEEK_API_KEY 时自动回退至 DeepSeek。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LlmClientFactory {

    private final LlmProperties llmProperties;

    private volatile ChatModel primaryModel;
    private volatile ChatModel fallbackModel;

    public ChatModel getPrimaryModel() {
        if (primaryModel == null) {
            synchronized (this) {
                if (primaryModel == null) {
                    if (llmProperties.getApiKey() == null || llmProperties.getApiKey().isBlank()) {
                        throw new BizException("未配置大模型 API Key，请在 .env 或环境变量中设置 LLM_API_KEY");
                    }
                    OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
                            .baseUrl(llmProperties.getBaseUrl())
                            .apiKey(llmProperties.getApiKey())
                            .modelName(llmProperties.getModel())
                            .temperature(llmProperties.getTemperature())
                            .timeout(Duration.ofSeconds(llmProperties.getTimeoutSeconds()))
                            .maxRetries(2);
                    if (llmProperties.getModel() != null && llmProperties.getModel().toLowerCase().startsWith("qwen3")) {
                        builder.httpClientBuilder(new DisableThinkingHttpClientBuilder());
                    }
                    primaryModel = builder.build();
                }
            }
        }
        return primaryModel;
    }

    public ChatModel getFallbackModel() {
        LlmProperties.Fallback fb = llmProperties.getFallback();
        if (fb == null || fb.getApiKey() == null || fb.getApiKey().isBlank()) {
            return null;
        }
        if (fallbackModel == null) {
            synchronized (this) {
                if (fallbackModel == null) {
                    fallbackModel = OpenAiChatModel.builder()
                            .baseUrl(fb.getBaseUrl())
                            .apiKey(fb.getApiKey())
                            .modelName(fb.getModel())
                            .temperature(llmProperties.getTemperature())
                            .timeout(Duration.ofSeconds(llmProperties.getTimeoutSeconds()))
                            .maxRetries(1)
                            .build();
                }
            }
        }
        return fallbackModel;
    }

    /**
     * 带自动回退的对话生成（先走主模型，异常时回退 DeepSeek）
     */
    public String generate(List<ChatMessage> messages) {
        try {
            ChatResponse response = getPrimaryModel().chat(messages);
            return response.aiMessage().text();
        } catch (Exception primaryEx) {
            log.warn("主模型({})调用失败，尝试回退模型: {}", llmProperties.getModel(), primaryEx.getMessage());
            ChatModel fb = getFallbackModel();
            if (fb != null) {
                try {
                    ChatResponse fbResp = fb.chat(messages);
                    log.info("已成功回退至备用模型({})", llmProperties.getFallback().getModel());
                    return fbResp.aiMessage().text();
                } catch (Exception fbEx) {
                    log.error("备用模型调用同样失败: {}", fbEx.getMessage());
                }
            }
            throw new BizException("大模型服务暂时不可用，请检查网络或 API 配置后重试");
        }
    }

    public String getPrimaryModelName() {
        return llmProperties.getModel();
    }

    /**
     * 针对阿里云百炼 Qwen3/3.7 系列混合推理模型的轻量 HttpClient 包装器：
     * 在 /chat/completions JSON 请求体中自动注入 "enable_thinking": false，
     * 避免默认开启长推理链导致结构化 JSON 生成超时，将单次响应时间从 90s+ 降至 2~5s。
     */
    private static class DisableThinkingHttpClientBuilder implements HttpClientBuilder {
        private Duration connectTimeout = Duration.ofSeconds(15);
        private Duration readTimeout = Duration.ofSeconds(90);

        @Override
        public Duration connectTimeout() {
            return connectTimeout;
        }

        @Override
        public HttpClientBuilder connectTimeout(Duration connectTimeout) {
            if (connectTimeout != null) this.connectTimeout = connectTimeout;
            return this;
        }

        @Override
        public Duration readTimeout() {
            return readTimeout;
        }

        @Override
        public HttpClientBuilder readTimeout(Duration readTimeout) {
            if (readTimeout != null) this.readTimeout = readTimeout;
            return this;
        }

        @Override
        public HttpClient build() {
            HttpClient delegate = JdkHttpClient.builder()
                    .connectTimeout(connectTimeout)
                    .readTimeout(readTimeout)
                    .build();
            return new HttpClient() {
                @Override
                public SuccessfulHttpResponse execute(HttpRequest request) {
                    return delegate.execute(injectDisableThinking(request));
                }

                @Override
                public void execute(HttpRequest request, ServerSentEventParser parser, ServerSentEventListener listener) {
                    delegate.execute(injectDisableThinking(request), parser, listener);
                }

                private HttpRequest injectDisableThinking(HttpRequest req) {
                    if (req.body() == null || !req.body().trim().startsWith("{")) {
                        return req;
                    }
                    try {
                        JSONObject json = JSON.parseObject(req.body());
                        if (!json.containsKey("enable_thinking")) {
                            json.put("enable_thinking", false);
                        }
                        return HttpRequest.builder()
                                .method(req.method())
                                .url(req.url())
                                .headers(req.headers())
                                .body(json.toJSONString())
                                .build();
                    } catch (Exception ignored) {
                        return req;
                    }
                }
            };
        }
    }
}
