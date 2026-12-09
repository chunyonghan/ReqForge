package com.reqforge.service.gate;

/**
 * 仅供 BoundedProcessRunnerTest 使用的外部 Java 子进程夹具。
 *
 * <p>问题：超时、异常退出和输出上限无法靠一个正常返回的命令覆盖。
 * 不这么做会怎样：进程封装看似能跑通，但遇到不退出或海量输出时可能卡死或耗尽内存。
 * 如何验证：测试分别让它睡眠、输出大量文本和返回非零码。
 * 大白话：这是一个故意“捣乱”的小程序，用来检验门禁的保险丝。</p>
 *
 * <p>笔记外知识：测试真实外部进程边界时使用独立 JVM，而不是模拟 Process。</p>
 */
public final class ProcessFixtureMain {
    private ProcessFixtureMain() {
    }

    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 ? "exit" : args[0];
        switch (mode) {
            case "sleep" -> Thread.sleep(30_000);
            case "spam" -> {
                for (int i = 0; i < 100_000; i++) {
                    System.out.println("0123456789abcdef0123456789abcdef");
                }
            }
            case "error" -> {
                System.err.println("fixture failure");
                System.exit(7);
            }
            default -> System.out.println("fixture ok");
        }
    }
}