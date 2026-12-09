package com.reqforge.service.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * PlantUML 外部检查器的边界测试。
 *
 * <p>问题：只测试一个被模拟的接口，无法证明真实 PlantUML JAR 能被安全启动。
 * 不这么做会怎样：生产环境可能出现 JAR 路径、进程退出码或诊断输出与测试不一致。
 * 如何验证：同时覆盖空输入、JAR 不存在、真实有效图和真实无效图。
 * 大白话：先测“工具坏了怎么办”，再测“工具真的判对了吗”。</p>
 *
 * <p>学习映射：课程第 24 章边界校验、第 26 章统一错误返回；笔记外知识：外部工具使用独立 JVM。</p>
 */
class PlantUmlProcessCheckerTest {

    @Test
    void emptySourceFailsBeforeStartingProcess() {
        PlantUmlProcessChecker checker = new PlantUmlProcessChecker("missing-plantuml.jar", 100);

        var issue = checker.check(" ");

        assertTrue(issue.isPresent());
        assertEquals("PLANTUML_SYNTAX_INVALID", issue.orElseThrow().ruleId());
    }

    @Test
    void missingJarReturnsExplicitFailure() {
        PlantUmlProcessChecker checker = new PlantUmlProcessChecker("missing-plantuml.jar", 100);

        var issue = checker.check("@startuml\nAlice -> Bob\n@enduml");

        assertTrue(issue.isPresent());
        assertEquals("PLANTUML_SYNTAX_INVALID", issue.orElseThrow().ruleId());
    }

    @Test
    void blankJarPathReturnsConfigurationFailure() {
        PlantUmlProcessChecker checker = new PlantUmlProcessChecker("", 100);

        assertTrue(checker.check("@startuml\n@enduml").isPresent());
    }

    @Test
    void validDiagramPassesRealPlantUmlSubprocess() throws IOException {
        PlantUmlProcessChecker checker = new PlantUmlProcessChecker("classpath:tools/plantuml.jar", 5_000);

        var issue = checker.check(fixture("valid-usecase.puml"));

        assertTrue(issue.isEmpty(), () -> "valid PlantUML was rejected: " + issue);
    }

    @Test
    void invalidDiagramFailsRealPlantUmlSubprocess() throws IOException {
        PlantUmlProcessChecker checker = new PlantUmlProcessChecker("classpath:tools/plantuml.jar", 5_000);

        var issue = checker.check(fixture("invalid-usecase-2.puml"));

        assertTrue(issue.isPresent());
        assertEquals("PLANTUML_SYNTAX_INVALID", issue.orElseThrow().ruleId());
    }

    private String fixture(String name) throws IOException {
        return new String(new ClassPathResource("fixtures/" + name).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8);
    }
}