package com.reqforge.ai.prompt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 读取并渲染 resources/prompts 下的外部 Prompt 模板。
 *
 * <p>解决问题：Prompt 版本进入代码库，可以和实验数据一起复现，也可以让非 Java 人员审查措辞。
 * 不这么做会怎样：Prompt 散落在 Java 字符串中，改一处难追踪，论文中的版本也无法冻结。
 * 如何验证：模板测试用固定变量渲染，并断言所有 {{变量}} 都已替换。
 * 大白话：这是把“给模型的说明书”放在独立文件里，再把本次数据填进去。</p>
 *
 * <p>学习映射：课程第 10 章 Prompt 模板、第 12 章 Prompt 版本化；笔记外知识：严格模板变量校验。</p>
 */
@Component
public class PromptTemplateRenderer {

    private static final Pattern VARIABLE = Pattern.compile("\\{\\{([A-Za-z0-9_.-]+)}}");

    /**
     * 渲染一个 classpath 模板。
     *
     * @param templateName 模板文件名，例如 extractor-system.st
     * @param variables 模板变量；值会按字符串原样注入，不做业务语义改写
     * @return 渲染后的 Prompt
     */
    public String render(String templateName, Map<String, ?> variables) {
        if (templateName == null || templateName.isBlank()) {
            throw new IllegalArgumentException("templateName must not be blank");
        }
        try {
            String template = new ClassPathResource("prompts/" + templateName)
                    .getContentAsString(StandardCharsets.UTF_8);
            Matcher matcher = VARIABLE.matcher(template);
            StringBuffer rendered = new StringBuffer();
            while (matcher.find()) {
                String name = matcher.group(1);
                if (variables == null || !variables.containsKey(name) || variables.get(name) == null) {
                    throw new IllegalArgumentException("missing prompt variable: " + name);
                }
                matcher.appendReplacement(rendered,
                        Matcher.quoteReplacement(String.valueOf(variables.get(name))));
            }
            matcher.appendTail(rendered);
            return rendered.toString();
        } catch (IOException ex) {
            throw new IllegalStateException("prompt template cannot be read: " + templateName, ex);
        }
    }
}
