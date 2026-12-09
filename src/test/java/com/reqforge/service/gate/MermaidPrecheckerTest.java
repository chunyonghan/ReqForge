package com.reqforge.service.gate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Mermaid MVP 预检的正反例测试。 */
class MermaidPrecheckerTest {

    private final MermaidPrechecker prechecker = new MermaidPrechecker();

    @Test
    void flowchartAndGraphDirectionsWithEdgesPass() {
        assertTrue(prechecker.check("flowchart TD\n A[开始] --> B[结束]").isEmpty());
        assertTrue(prechecker.check("graph LR\n A --> B").isEmpty());
    }

    @Test
    void missingTargetAndMissingTypeFail() {
        assertFalse(prechecker.check("flowchart TD\n A -->").isEmpty());
        assertFalse(prechecker.check("A[开始] --> B[结束]").isEmpty());
    }

    @Test
    void unbalancedNodeDelimitersFail() {
        assertFalse(prechecker.check("flowchart TD\n A[开始 --> B[结束]").isEmpty());
    }
}
