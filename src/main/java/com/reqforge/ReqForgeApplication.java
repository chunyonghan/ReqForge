package com.reqforge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * ReqForge 后端应用的启动入口。
 *
 * <p>{@link SpringBootApplication} 会组合自动配置、组件扫描和配置类声明：
 * Spring Boot 根据依赖自动创建 Web 服务器等基础组件，并从本包开始发现业务组件。</p>
 */
@SpringBootApplication
public class ReqForgeApplication {

    /**
     * 启动 Spring 容器并运行 Web 服务。
     *
     * @param args 命令行参数；Spring Boot 可从中读取启动参数和配置覆盖项
     */
    public static void main(String[] args) {
        SpringApplication.run(ReqForgeApplication.class, args);
    }
}
