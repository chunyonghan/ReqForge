package com.reqforge.service.gate;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Mermaid 流程图的轻量确定性预检。
 *
 * <p>当前只检查图类型首行、基本连线和明显未闭合结构；它不是完整 Mermaid parser。
 * 完整解析可以在后续模块接入 Node 服务，但本模块必须先给出可复现的 MVP 结果。</p>
 */
public class MermaidPrechecker {

    private static final String RULE = "MERMAID_PRECHECK_INVALID";
    private static final Pattern TYPE_LINE = Pattern.compile(
            "^(flowchart|graph)\\s+(TB|TD|BT|RL|LR|RL)\\b.*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ARROW = Pattern.compile("(-->|-.->|==>|--x|--o|---)");
    private static final Pattern ARROW_WITH_TARGET = Pattern.compile(
            "(-->|-.->|==>|--x|--o|---)\\s*[^\\s].*");

    public Optional<GateIssue> check(String source) {
        if (source == null || source.isBlank()) {
            return Optional.of(issue("Mermaid 源码为空。", "非空 Mermaid 流程图源码", "空值",
                    "先生成流程图源码，再执行 Mermaid 预检。"));
        }

        String[] lines = source.replace("\r", "").split("\n");
        int firstMeaningfulLine = -1;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.isEmpty() && !line.startsWith("%%")) {
                firstMeaningfulLine = i;
                break;
            }
        }
        if (firstMeaningfulLine < 0 || !TYPE_LINE.matcher(lines[firstMeaningfulLine].trim()).matches()) {
            return Optional.of(issue("Mermaid 首行缺少受支持的 flowchart/graph 类型声明。",
                    "flowchart TD 或 graph TD", firstMeaningfulLine < 0 ? "空源码" : lines[firstMeaningfulLine].trim(),
                    "用 flowchart TD 开始流程图。"));
        }
        if (!ARROW.matcher(source).find()) {
            return Optional.of(issue("Mermaid 流程图没有检测到节点连线。",
                    "至少一条节点连线", "未发现箭头", "补充 A --> B 这类流程关系。"));
        }

        for (int i = firstMeaningfulLine + 1; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("%%") || line.equalsIgnoreCase("end")) {
                continue;
            }
            if (ARROW.matcher(line).find() && !ARROW_WITH_TARGET.matcher(line).find()) {
                return Optional.of(issue("Mermaid 连线缺少目标节点。",
                        "箭头后存在目标节点", line, "补全箭头右侧的节点或子图。"));
            }
            if (!hasBalancedDelimiters(line)) {
                return Optional.of(issue("Mermaid 行的括号或方括号没有闭合。",
                        "成对闭合的图形节点标记", line, "检查节点标签中的 []、() 和 {}。"));
            }
        }
        return Optional.empty();
    }

    private static boolean hasBalancedDelimiters(String line) {
        return count(line, '[') == count(line, ']')
                && count(line, '(') == count(line, ')')
                && count(line, '{') == count(line, '}');
    }

    private static long count(String text, char target) {
        return text.chars().filter(value -> value == target).count();
    }

    private static GateIssue issue(String message, String expected, String actual, String suggestion) {
        return new GateIssue(RULE, GateIssue.Severity.ERROR, "$.flowchartCode", message,
                expected, actual, suggestion);
    }
}
