package com.reqforge;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** 通过实际创建 Spring 容器，检查启动入口和基础配置可以一起加载。 */
@SpringBootTest
class ReqForgeApplicationTests {

    /**
     * 测试方法本身不执行断言；如果上下文配置错误，SpringBootTest 会在运行测试前失败。
     */
    @Test
    void contextLoads() {
    }
}
