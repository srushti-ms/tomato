package com.tomato.support.service;

import com.tomato.support.ai.AiProvider.Topic;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SupportIntentResolverTests {
    @Test void lateQuestionSelectsDelayFacts() {
        var resolver=new SupportIntentResolver();
        var selection=resolver.resolve("Why is it late?",UUID.randomUUID());
        assertThat(selection.intent()).isEqualTo(SupportIntentResolver.Intent.SPECIFIC_ORDER);
        assertThat(selection.topics()).contains(Topic.DELAY,Topic.ETA);
        assertThat(resolver.resolve("Why is it late?",null).intent()).isEqualTo(SupportIntentResolver.Intent.CLARIFY);
    }
}
