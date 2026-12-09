package com.reqforge.service.gate;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * 使用 java -jar ... -syntax 的真实子进程检查图语法。
 * 学习映射：第 24 章工具校验、第 26 章错误返回；笔记外知识：外部进程整体超时与协议判断。
 * 解决问题：只有明确的成功诊断才能放行，空输出、工具异常、超时都失败。
 * 验证方式：真实 JAR 的两个正例/两个反例，以及受控进程的超时/异常/输出超限测试。
 * 大白话：必须拿到检查器的合格证明，不能因为它没说话就认定合格。
 */
public class PlantUmlProcessChecker implements PlantUmlSyntaxChecker, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(PlantUmlProcessChecker.class);
    // 锁定的 1.2026.9 在 -syntax 成功时返回 DESCRIPTION 和一行描述；失败时返回 ERROR。
    private static final Pattern SUCCESS = Pattern.compile("\\ADESCRIPTION\\R\\([^\\r\\n]*\\)\\s*\\z");
    private static final Pattern START = Pattern.compile("(?im)^\\s*@startuml\\b");
    private static final Pattern END = Pattern.compile("(?im)^\\s*@enduml\\s*$");

    private final PlantUmlJarLocator jar;
    private final Duration timeout;
    private final int maxChars;
    private final int maxOutputBytes;
    private final BoundedProcessRunner runner;

    public PlantUmlProcessChecker(String location, long timeoutMillis) {
        this(location, timeoutMillis, 100_000, 16_384, new BoundedProcessRunner());
    }

    public PlantUmlProcessChecker(String location, long timeoutMillis, int maxChars, int maxOutputBytes) {
        this(location, timeoutMillis, maxChars, maxOutputBytes, new BoundedProcessRunner());
    }

    /** 注入执行器只用于隔离工具异常测试；生产路径默认是真实 ProcessBuilder。 */
    PlantUmlProcessChecker(String location, long timeoutMillis, int maxChars,
                           int maxOutputBytes, BoundedProcessRunner runner) {
        if (timeoutMillis <= 0 || maxChars <= 0 || maxOutputBytes <= 0) {
            throw new IllegalArgumentException("工具超时、输入和输出上限必须为正数");
        }
        this.jar = new PlantUmlJarLocator(location);
        this.timeout = Duration.ofMillis(timeoutMillis);
        this.maxChars = maxChars;
        this.maxOutputBytes = maxOutputBytes;
        this.runner = runner;
    }

    @Override
    public Optional<GateIssue> check(String source) {
        if (source == null || source.isBlank()) {
            return failed("PlantUML 源码为空。", null, "生成完整的用例图源码。");
        }
        if (source.length() > maxChars) {
            return failed("PlantUML 输入超过配置的长度上限。", "INPUT_LIMIT",
                    "缩短异常生成内容或按实际需求调整 max-diagram-chars。");
        }
        String code = source.strip();
        // -syntax 会为片段容错加壳；先检查唯一的图边界，避免只检查第一张图或遗漏结尾。
        if (!code.startsWith("@startuml") || !code.endsWith("@enduml")
                || START.matcher(code).results().count() != 1
                || END.matcher(code).results().count() != 1) {
            return failed("PlantUML 必须包含一对完整且唯一的图边界。", "INVALID_BOUNDARY",
                    "只返回一张 @startuml 到 @enduml 的图，不附加 Markdown 围栏。");
        }
        long start = System.nanoTime();
        try {
            // 使用当前 JVM 自带 java，避免 IDEA 可运行而 PATH 中没有 java。
            String java = Path.of(System.getProperty("java.home"), "bin",
                    System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java").toString();
            List<String> command = List.of(java, "-Xmx128m", "-Dfile.encoding=UTF-8",
                    "-Djava.awt.headless=true", "-DPLANTUML_SECURITY_PROFILE=SANDBOX",
                    "-jar", jar.resolve().toString(), "-charset", "UTF-8", "-syntax");
            var output = runner.run(command, code, timeout, maxOutputBytes);
            if (output.truncated()) {
                return failed("PlantUML 诊断输出超限，无法确认完整检查结果。", "OUTPUT_LIMIT",
                        "检查输入或工具环境，不把被截断结果当作成功。");
            }
            String diagnostics = output.text().strip();
            if (output.exitCode() != 0 || !SUCCESS.matcher(diagnostics).matches()) {
                return failed("PlantUML 未报告语法检查通过。",
                        "exitCode=" + output.exitCode() + "; " + summarize(diagnostics),
                        "根据检查器诊断修复图；空输出或异常退出需先排查工具。");
            }
            return Optional.empty();
        } catch (TimeoutException ex) {
            return failed("PlantUML 检查超时，子进程已终止。", "TIMEOUT",
                    "检查生成内容或调整 plantuml-timeout-ms 后重试。");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return failed("PlantUML 检查被中断。", "INTERRUPTED",
                    "保留取消信号，由上层决定是否重新发起。");
        } catch (IOException | RuntimeException ex) {
            log.error("gate tool unavailable: traceId={}, nodeName=plantuml, exceptionType={}",
                    MDC.get("traceId"), ex.getClass().getSimpleName());
            return failed("PlantUML 检查器不可用。", ex.getClass().getSimpleName(),
                    "运行 Maven process-resources 准备 JAR，或核对 REQFORGE_PLANTUML_JAR。");
        } finally {
            // 记录耗时和追踪号，不打印全量图代码；统一规则计数由门禁总服务完成。
            log.debug("gate tool finished: traceId={}, nodeName=plantuml, durationMs={}",
                    MDC.get("traceId"), (System.nanoTime() - start) / 1_000_000);
        }
    }

    private static String summarize(String text) {
        return text.isBlank() ? "NO_DIAGNOSTICS" : text.substring(0, Math.min(500, text.length()));
    }

    private static Optional<GateIssue> failed(String message, String actual, String suggestion) {
        return Optional.of(new GateIssue("PLANTUML_SYNTAX_INVALID", GateIssue.Severity.ERROR,
                "$.usecaseCode", message, "真实检查器明确报告语法通过", actual, suggestion));
    }

    @Override
    public void close() throws IOException {
        jar.close();
    }
}
