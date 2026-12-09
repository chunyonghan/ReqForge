package com.reqforge.ai.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.model.ModelClientException;
import com.reqforge.ai.model.ModelCompletion;
import com.reqforge.ai.model.ModelMessage;
import com.reqforge.ai.model.ModelUsage;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** 有界重试测试，确认 429 类可重试错误不会无限循环。 */
class ModelCallSupportTest {

    @Test
    void retryableFailureThenSuccessUsesSecondAttempt() {
        AtomicInteger calls = new AtomicInteger();
        ChatModelClient client = (node, messages, jsonMode) -> {
            if (calls.getAndIncrement() == 0) {
                throw new ModelClientException("429", true, 429);
            }
            return new ModelCompletion("{}", ModelUsage.empty());
        };

        ModelCompletion result = new ModelCallSupport(2, 0).complete(client, "extractor",
                List.of(new ModelMessage("user", "test")), true);

        assertEquals("{}", result.text());
        assertEquals(2, calls.get());
    }

    @Test
    void retryableFailuresStopAtConfiguredMaximum() {
        AtomicInteger calls = new AtomicInteger();
        ChatModelClient client = (node, messages, jsonMode) -> {
            calls.incrementAndGet();
            throw new ModelClientException("503", true, 503);
        };

        assertThrows(ModelClientException.class, () -> new ModelCallSupport(2, 0).complete(client,
                "writer", List.of(new ModelMessage("user", "test")), true));
        assertEquals(3, calls.get());
    }
}
