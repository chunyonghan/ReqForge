package com.reqforge.service.gate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 有界外部进程执行器。
 * 笔记外知识：进程的 stdin/stdout 都可能阻塞；先写完再 waitFor 不能保证整体超时。
 * 同时写入和读取，统一截止时间；输出超限后继续排空但不再存储，避免管道死锁或内存增长。
 * 测试用真实 Java 子进程模拟不读输入、海量输出和长时间不退出。
 */
class BoundedProcessRunner {
    record Output(int exitCode, String text, boolean truncated) {}

    Output run(List<String> command, String input, Duration timeout, int maxOutputBytes)
            throws IOException, InterruptedException, TimeoutException {
        if (timeout.isNegative() || timeout.isZero() || maxOutputBytes < 1) {
            throw new IllegalArgumentException("timeout 和 maxOutputBytes 必须为正数");
        }
        long deadline = System.nanoTime() + timeout.toNanos();
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        var io = Executors.newFixedThreadPool(2, task -> {
            Thread thread = new Thread(task, "reqforge-plantuml-io");
            thread.setDaemon(true);
            return thread;
        });
        Future<?> write = null;
        Future<Capture> read = null;
        try {
            read = io.submit(() -> capture(process.getInputStream(), maxOutputBytes));
            write = io.submit(() -> {
                try (var stdin = process.getOutputStream()) {
                    stdin.write(input.getBytes(StandardCharsets.UTF_8));
                    stdin.flush();
                }
                return null;
            });
            if (!process.waitFor(remaining(deadline), TimeUnit.NANOSECONDS)) {
                throw new TimeoutException("PlantUML 子进程超过整体截止时间");
            }
            // 进程结束后仍用同一个截止时间等 I/O，不能再额外无限等待 readAllBytes。
            Capture captured = read.get(remaining(deadline), TimeUnit.NANOSECONDS);
            write.get(remaining(deadline), TimeUnit.NANOSECONDS);
            return new Output(process.exitValue(), captured.text(), captured.truncated());
        } catch (ExecutionException ex) {
            throw new IOException("子进程输入输出异常", ex.getCause());
        } finally {
            // 不杀用户的其他 Java 进程；只清理本次创建的 Process。
            if (process.isAlive()) {
                process.destroyForcibly();
            }
            // 关闭 stdin 的内部锁可能正由写线程持有，先终止子进程再关流。
            closeQuietly(process.getInputStream());
            closeQuietly(process.getErrorStream());
            try { process.getOutputStream().close(); } catch (IOException ignored) { }
            if (write != null) { write.cancel(true); }
            if (read != null) { read.cancel(true); }
            io.shutdownNow();
        }
    }

    private static long remaining(long deadline) throws TimeoutException {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) {
            throw new TimeoutException("进程等待或输入输出超过整体截止时间");
        }
        return nanos;
    }

    private static Capture capture(InputStream input, int limit) throws IOException {
        try (input; var buffer = new ByteArrayOutputStream(Math.min(limit, 4096))) {
            byte[] chunk = new byte[4096];
            boolean truncated = false;
            int count;
            while ((count = input.read(chunk)) != -1) {
                int keep = Math.min(count, Math.max(0, limit - buffer.size()));
                buffer.write(chunk, 0, keep);
                truncated |= keep < count;
            }
            return new Capture(buffer.toString(StandardCharsets.UTF_8), truncated);
        }
    }

    private static void closeQuietly(InputStream input) {
        try { input.close(); } catch (IOException ignored) { }
    }

    private record Capture(String text, boolean truncated) {}
}
