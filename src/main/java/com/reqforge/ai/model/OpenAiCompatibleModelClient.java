package com.reqforge.ai.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * OpenAI Chat Completions 兼容客户端。
 *
 * <p>解决的问题：Extractor、Writer、Reviewer 都可以通过同一个 Java 端口接入
 * DeepSeek、SiliconFlow 或企业内部 OpenAI 兼容网关，节点代码不绑定某一家 SDK。
 * 客户端只返回正文、Token 用量和经过白名单解析的工具调用，不把原始响应或密钥带进业务层。</p>
 *
 * <p>课程映射：第 6/7 章模型接入与配置隔离、第 8 章超时和重试；笔记外知识：
 * OpenAI 兼容 tools.function 请求格式以及工具调用响应解析。</p>
 */
@Component
public class OpenAiCompatibleModelClient implements ToolCallingModelClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String model;
    private final int maxOutputTokens;
    private final boolean enableThinking;

    /**
     * 生产构造函数由 Spring 注入配置。
     *
     * <p>显式标注 {@link Autowired} 是必要的，因为类还提供了单元测试用的重载构造函数；
     * 没有该标注时，Spring 在多构造函数场景下可能错误地寻找无参构造函数。</p>
     */
    @Autowired
    public OpenAiCompatibleModelClient(
            @Value("${reqforge.ai.base-url:https://api.deepseek.com}") String baseUrl,
            @Value("${reqforge.ai.api-key:}") String apiKey,
            @Value("${reqforge.ai.model:deepseek-chat}") String model,
            @Value("${reqforge.ai.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${reqforge.ai.read-timeout-ms:120000}") int readTimeoutMs,
            @Value("${reqforge.ai.max-output-tokens:4096}") int maxOutputTokens,
            @Value("${reqforge.ai.enable-thinking:false}") boolean enableThinking,
            ObjectMapper objectMapper) {
        if (connectTimeoutMs <= 0 || readTimeoutMs <= 0 || maxOutputTokens <= 0) {
            throw new IllegalArgumentException("model timeouts and maxOutputTokens must be positive");
        }
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(normalizeBaseUrl(baseUrl))
                .requestFactory(requestFactory)
                .build();
        this.objectMapper = objectMapper;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = requireNonBlank(model, "model");
        this.maxOutputTokens = maxOutputTokens;
        this.enableThinking = enableThinking;
    }

    /** 保留旧测试构造函数，避免单元测试必须知道生产环境的所有配置项。 */
    public OpenAiCompatibleModelClient(String baseUrl, String apiKey, String model,
                                       int connectTimeoutMs, int readTimeoutMs,
                                       ObjectMapper objectMapper) {
        this(baseUrl, apiKey, model, connectTimeoutMs, readTimeoutMs,
                4096, false, objectMapper);
    }

    /** 普通 JSON 或文本模型调用。 */
    @Override
    public ModelCompletion complete(String nodeName, List<ModelMessage> messages, boolean jsonMode) {
        return completeInternal(nodeName, messages, jsonMode, List.of());
    }

    /** 带工具定义的模型调用，供 Reviewer Lite 使用。 */
    @Override
    public ModelCompletion completeWithTools(String nodeName, List<ModelMessage> messages,
                                             boolean jsonMode, List<ModelToolDefinition> tools) {
        return completeInternal(nodeName, messages, jsonMode,
                tools == null ? List.of() : tools);
    }

    private ModelCompletion completeInternal(String nodeName, List<ModelMessage> messages,
                                             boolean jsonMode, List<ModelToolDefinition> tools) {
        if (nodeName == null || nodeName.isBlank()) {
            throw new IllegalArgumentException("nodeName must not be blank");
        }
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("messages must not be empty");
        }
        if (apiKey.isBlank()) {
            throw new ModelClientException("模型 API Key 未配置，请设置 REQFORGE_AI_API_KEY。", false, 401);
        }

        ObjectNode request = objectMapper.createObjectNode();
        request.put("model", model);
        request.put("temperature", 0);
        // 限制最终输出长度，避免结构化 JSON 失控地增长；思考长度由供应商自行处理。
        request.put("max_tokens", maxOutputTokens);
        // Qwen 推理模型默认可能开启思考阶段。结构化节点默认关闭以降低延迟，实验可显式打开。
        request.put("enable_thinking", enableThinking);

        ArrayNode messageArray = request.putArray("messages");
        messages.forEach(message -> {
            ObjectNode item = messageArray.addObject();
            item.put("role", message.role());
            item.put("content", message.content());
        });
        if (jsonMode) {
            request.putObject("response_format").put("type", "json_object");
        }
        if (tools != null && !tools.isEmpty()) {
            ArrayNode toolArray = request.putArray("tools");
            tools.forEach(tool -> toolArray.add(tool.toRequestNode(objectMapper)));
        }

        try {
            JsonNode response = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
            return parseCompletion(response);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            throw new ModelClientException("模型服务返回 HTTP " + status,
                    isRetryable(status), status);
        } catch (ResourceAccessException ex) {
            throw new ModelClientException("模型服务连接或读取超时。", ex, true, 0);
        } catch (RestClientException ex) {
            // 不把响应正文写入异常，避免第三方网关返回的敏感信息进入日志。
            throw new ModelClientException("模型服务调用失败。", ex, false, 0);
        }
    }

    private ModelCompletion parseCompletion(JsonNode response) {
        if (response == null) {
            throw new ModelClientException("模型响应为空。", false, 0);
        }
        JsonNode choice = response.path("choices").path(0);
        JsonNode message = choice.path("message");
        JsonNode content = message.path("content");
        String text = content.isTextual() ? content.asText() : collectArrayText(content);
        List<ModelToolCall> toolCalls = parseToolCalls(message.path("tool_calls"));
        if (text.isBlank() && toolCalls.isEmpty()) {
            throw new ModelClientException("模型响应缺少 choices[0].message.content。", false, 0);
        }

        JsonNode usage = response.path("usage");
        long promptTokens = positiveOrZero(usage.path("prompt_tokens").asLong(0));
        long generationTokens = positiveOrZero(usage.path("completion_tokens")
                .asLong(usage.path("output_tokens").asLong(0)));
        return new ModelCompletion(text, new ModelUsage(promptTokens, generationTokens), toolCalls);
    }

    private static List<ModelToolCall> parseToolCalls(JsonNode toolCallsNode) {
        if (!toolCallsNode.isArray()) {
            return List.of();
        }
        List<ModelToolCall> result = new ArrayList<>();
        for (JsonNode call : toolCallsNode) {
            String id = call.path("id").asText("");
            JsonNode function = call.path("function");
            String name = function.path("name").asText("");
            JsonNode arguments = function.path("arguments");
            String argumentsJson = arguments.isTextual() ? arguments.asText() : arguments.toString();
            if (!id.isBlank() && !name.isBlank() && !argumentsJson.isBlank()) {
                result.add(new ModelToolCall(id, name, argumentsJson));
            }
        }
        return List.copyOf(result);
    }

    private static String collectArrayText(JsonNode content) {
        if (!content.isArray()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        for (JsonNode item : content) {
            JsonNode text = item.get("text");
            if (text != null && text.isTextual()) {
                result.append(text.asText());
            }
        }
        return result.toString();
    }

    private static boolean isRetryable(int status) {
        return status == 408 || status == 429 || status >= 500;
    }

    private static long positiveOrZero(long value) {
        return Math.max(0, value);
    }

    private static String normalizeBaseUrl(String baseUrl) {
        String value = requireNonBlank(baseUrl, "baseUrl");
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value.trim();
    }
}
