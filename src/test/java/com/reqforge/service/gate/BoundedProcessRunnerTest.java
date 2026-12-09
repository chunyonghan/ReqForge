package com.reqforge.service.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

/**
 * 外部进程封装的边界测试：超时、输出上限和非零退出码。
 *
 * <p>学习映射：课程第 24 章边界校验；笔记外知识：Process 的 stdin/stdout 必须并行消费，
 * 否则子进程在管道写满后会与父进程互相等待。</p>
 */
class BoundedProcessRunnerTest {
    private final BoundedProcessRunner runner = new BoundedProcessRunner();

    @Test
    void timeoutTerminatesNonReturningProcess() {
        assertThrows(TimeoutException.class, () -> runner.run(command("sleep"), "",
                Duration.ofMillis(200), 1024));
    }

    @Test
    void outputIsCappedWithoutBlockingProcess() throws Exception {
        var output = runner.run(command("spam"), "", Duration.ofSeconds(5), 128);

        assertTrue(output.truncated());
        assertTrue(output.text().getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 128);
    }

    @Test
    void nonZeroExitCodeAndDiagnosticArePreserved() throws Exception {
        var output = runner.run(command("error"), "", Duration.ofSeconds(5), 1024);

        assertEquals(7, output.exitCode());
        assertTrue(output.text().contains("fixture failure"));
    }

    private List<String> command(String mode) {
        String java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java").toString();
        return List.of(java, "-cp", System.getProperty("java.class.path"),
                ProcessFixtureMain.class.getName(), mode);
    }
}