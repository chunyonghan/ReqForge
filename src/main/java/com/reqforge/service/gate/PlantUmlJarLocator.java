package com.reqforge.service.gate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.springframework.core.io.ClassPathResource;

/**
 * 把配置的工具位置解析成子进程可用的真实文件。
 * 笔记外知识：java -jar 无法直接执行 Spring Boot JAR 内嵌资源，打包运行时需提取一次。
 * IDE 中 classpath 本身是磁盘文件时直接使用；临时副本在应用关闭时删除。
 */
final class PlantUmlJarLocator implements AutoCloseable {
    private final String location;
    private Path extracted;

    PlantUmlJarLocator(String location) {
        this.location = location;
    }

    synchronized Path resolve() throws IOException {
        if (location == null || location.isBlank()) {
            throw new IOException("未配置 PlantUML JAR");
        }
        if (!location.startsWith("classpath:")) {
            Path path = Path.of(location).toAbsolutePath();
            if (!Files.isRegularFile(path)) {
                throw new IOException("PlantUML JAR 文件不存在");
            }
            return path;
        }
        var resource = new ClassPathResource(location.substring("classpath:".length()));
        if (resource.isFile()) {
            return resource.getFile().toPath();
        }
        if (extracted == null) {
            Path temporary = Files.createTempFile("reqforge-plantuml-", ".jar");
            try (var input = resource.getInputStream()) {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
                extracted = temporary;
                extracted.toFile().deleteOnExit();
            } catch (IOException ex) {
                Files.deleteIfExists(temporary);
                throw ex;
            }
        }
        return extracted;
    }

    @Override
    public synchronized void close() throws IOException {
        if (extracted != null) {
            Files.deleteIfExists(extracted);
            extracted = null;
        }
    }
}
