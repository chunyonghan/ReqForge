package com.reqforge.service.gate;

import java.util.Optional;

/** PlantUML 语法检查器抽象，生产环境由真实 Java 子进程实现，测试可注入确定性替身。 */
@FunctionalInterface
public interface PlantUmlSyntaxChecker {

    /**
     * 检查用例图源码。
     *
     * @param source PlantUML 源码
     * @return 失败时返回一个门禁问题，通过时返回空 Optional
     */
    Optional<GateIssue> check(String source);
}
