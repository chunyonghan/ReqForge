package com.reqforge.ai.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reqforge.ai.api.BaselinePipelineController;
import com.reqforge.ai.api.DGroupController;
import com.reqforge.ai.model.ChatModelClient;
import com.reqforge.ai.prompt.PromptTemplateRenderer;
import com.reqforge.ai.support.ModelCallSupport;
import com.reqforge.common.metrics.AgentMetrics;
import com.reqforge.service.gate.QualityGateService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * 验证评测配置隔离：默认应用不加载基线节点，显式开启后整套接口及依赖可装配。
 * 学习映射：第 8 章配置隔离；笔记外知识：ApplicationContextRunner 只加载待测组件，
 * 无需数据库、Docker 或 API Key，也能发现 Profile 导致的依赖装配错误。
 */
class EvaluationProfileTest {

    private static final Class<?>[] EVALUATION_COMPONENTS = {
            BaselinePipelineController.class, DGroupController.class,
            BaselinePipelineNode.class, SingleAgentBaselineNode.class, ReadOnlyEvaluationValidator.class
    };

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(EVALUATION_COMPONENTS)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(ChatModelClient.class, () -> mock(ChatModelClient.class))
            .withBean(QualityGateService.class, () -> mock(QualityGateService.class))
            .withBean(PromptTemplateRenderer.class, PromptTemplateRenderer::new)
            .withBean(ModelCallSupport.class, () -> new ModelCallSupport(0, 0))
            .withBean(AgentMetrics.class, () -> new AgentMetrics(new SimpleMeterRegistry()));

    /** 日常 dev/prod 环境不注册评测接口，也不额外创建只服务于实验的节点。 */
    @Test
    void baselineComponentsAreDisabledUnlessEvaluationIsExplicitlyEnabled() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            for (Class<?> component : EVALUATION_COMPONENTS) {
                assertThat(context).doesNotHaveBean(component);
            }
        });
    }

    /** 开启 evaluation 后控制器及其真实依赖应一起装配，不能只开启入口而漏掉 Service。 */
    @Test
    void evaluationProfileLoadsCompleteBaselineInfrastructure() {
        runner.withPropertyValues("spring.profiles.active=dev,evaluation").run(context -> {
            assertThat(context).hasNotFailed();
            for (Class<?> component : EVALUATION_COMPONENTS) {
                assertThat(context).hasSingleBean(component);
            }
        });
    }
}
