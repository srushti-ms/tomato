package com.tomato.support.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.support.ai.AiProvider;
import com.tomato.support.ai.GeminiAiProvider;
import com.tomato.support.ai.GroqAiProvider;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.*;

class SupportAiConfigurationTests {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withUserConfiguration(SupportAiConfiguration.class);

    @Test void defaultsToGemini() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(AiProvider.class);
            assertThat(context.getBean(AiProvider.class)).isInstanceOf(GeminiAiProvider.class);
        });
    }

    @Test void selectsGroq() {
        runner.withPropertyValues("tomato.support.ai.provider=groq",
                "tomato.support.ai.groq.key=test-key", "tomato.support.ai.groq.model=test/model")
                .run(context -> {
                    assertThat(context).hasSingleBean(AiProvider.class);
                    assertThat(context.getBean(AiProvider.class)).isInstanceOf(GroqAiProvider.class);
                });
    }

    @Test void rejectsUnknownProviderAndIncompleteGroqConfiguration() {
        runner.withPropertyValues("tomato.support.ai.provider=unknown")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("tomato.support.ai.provider=groq")
                .run(context -> assertThat(context).hasFailed());
    }
}