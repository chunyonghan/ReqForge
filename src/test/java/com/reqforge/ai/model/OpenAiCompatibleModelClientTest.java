package com.reqforge.ai.model;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 模型客户端的配置边界测试：未配置 Key 时必须快速失败，不能向未知地址发送请求。 */
class OpenAiCompatibleModelClientTest {

    @Test
    void missingApiKeyFailsBeforeNetworkCall() {
        OpenAiCompatibleModelClient client = new OpenAiCompatibleModelClient(
                "http://127.0.0.1:1", "", "test-model", 100, 100, new ObjectMapper());

        assertThrows(ModelClientException.class, () -> client.complete("extractor",
                List.of(new ModelMessage("user", "test")), true));
    }
}
