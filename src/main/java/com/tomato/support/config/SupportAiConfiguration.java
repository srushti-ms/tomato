package com.tomato.support.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.support.ai.AiProvider;
import com.tomato.support.ai.GeminiAiProvider;
import com.tomato.support.ai.GroqAiProvider;
import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class SupportAiConfiguration {
    private static final Logger log = LoggerFactory.getLogger(SupportAiConfiguration.class);

    @Bean
    AiProvider aiProvider(ObjectMapper mapper,
            @Value("${tomato.support.ai.provider:gemini}") String provider,
            @Value("${tomato.support.ai.key:}") String geminiKey,
            @Value("${tomato.support.ai.model:gemini-3.8-flash}") String geminiModel,
            @Value("${tomato.support.ai.base-url:https://generativelanguage.googleapis.com}") String geminiUrl,
            @Value("${tomato.support.ai.connect-timeout-ms:5000}") int geminiConnect,
            @Value("${tomato.support.ai.response-timeout-ms:15000}") int geminiResponse,
            @Value("${tomato.support.ai.groq.key:}") String groqKey,
            @Value("${tomato.support.ai.groq.model:}") String groqModel,
            @Value("${tomato.support.ai.groq.base-url:https://api.groq.com/openai/v1}") String groqUrl,
            @Value("${tomato.support.ai.groq.connect-timeout-ms:10000}") int groqConnect,
            @Value("${tomato.support.ai.groq.response-timeout-ms:60000}") int groqResponse) {
        String selected = provider == null ? "" : provider.strip().toLowerCase(Locale.ROOT);
        return switch (selected) {
            case "gemini" -> {
                log.info("Support AI configuration provider=gemini keyConfigured={} model={}",
                        geminiKey != null && !geminiKey.isBlank(), GeminiAiProvider.safeModel(geminiModel));
                yield new GeminiAiProvider(client(geminiConnect, geminiResponse), mapper, geminiKey, geminiModel, geminiUrl);
            }
            case "groq" -> {
                if (groqKey == null || groqKey.isBlank())
                    throw new IllegalStateException("GROQ_API_KEY is required when AI_PROVIDER=groq");
                if (groqModel == null || groqModel.isBlank())
                    throw new IllegalStateException("GROQ_MODEL is required when AI_PROVIDER=groq");
                validateUrl(groqUrl);
                if (groqConnect <= 0 || groqResponse <= 0)
                    throw new IllegalStateException("Groq timeouts must be positive");
                log.info("Support AI configuration provider=groq keyConfigured=true");
                yield new GroqAiProvider(client(groqConnect, groqResponse), mapper, groqKey, groqModel, groqUrl);
            }
            default -> throw new IllegalStateException("AI_PROVIDER must be gemini or groq");
        };
    }

    private static RestClient client(int connectTimeout, int responseTimeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.max(1, connectTimeout)));
        factory.setReadTimeout(Duration.ofMillis(Math.max(1, responseTimeout)));
        return RestClient.builder().requestFactory(factory).build();
    }

    private static void validateUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null)
                throw new IllegalArgumentException();
        } catch (RuntimeException e) {
            throw new IllegalStateException("GROQ_BASE_URL must be a valid HTTPS base URL");
        }
    }
}