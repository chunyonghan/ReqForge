package com.reqforge.ai.evaluation;

/**
 * 7A A/B 组的一次性流水线模式。
 *
 * <p>A 组只生成，不运行确定性门禁；B 组在相同生成步骤后运行一次门禁并只报告问题。
 * 两种模式都没有 Reviewer 和修复循环，避免把实验变量混在一起。</p>
 */
public enum EvaluationPipelineMode {
    /** Extractor -> Writer；不运行门禁、不修复。 */
    A_NO_GATE("A", "a", false),
    /** Extractor -> Writer -> 一次性门禁；只报告问题、不修复。 */
    B_GATE_REPORT_ONLY("B", "b", true);

    private final String groupCode;
    private final String metricPrefix;
    private final boolean gateEnabled;

    EvaluationPipelineMode(String groupCode, String metricPrefix, boolean gateEnabled) {
        this.groupCode = groupCode;
        this.metricPrefix = metricPrefix;
        this.gateEnabled = gateEnabled;
    }

    public String groupCode() {
        return groupCode;
    }

    public String metricPrefix() {
        return metricPrefix;
    }

    public boolean gateEnabled() {
        return gateEnabled;
    }
}
