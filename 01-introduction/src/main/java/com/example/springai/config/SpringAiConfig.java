package com.example.springai.config;

import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration for Spring AI with Microsoft Foundry using the OpenAI SDK starter.
 *
 * The OpenAI SDK starter (spring-ai-starter-model-openai) auto-configures
 * {@code OpenAiChatModel} and a {@code ChatClient.Builder} from properties in
 * application.yaml:
 *
 *   spring.ai.openai.base-url  → AZURE_OPENAI_ENDPOINT
 *   spring.ai.openai.api-key   → AZURE_OPENAI_API_KEY
 *   spring.ai.openai.microsoft-deployment-name → AZURE_OPENAI_FAST_DEPLOYMENT
 *
 * Azure mode is detected automatically when the base URL ends in
 * cognitiveservices.azure.com (what azd up gives you) or openai.azure.com.
 *
 * This config adds the session beans used by {@code ConversationService} to keep
 * per-conversation history through the {@code SessionAdvisors}.
 *
 * 💡 Ask GitHub Copilot:
 * - "What exactly does the spring-ai-starter-model-openai auto-configure for me?"
 * - "How would I switch this app from Microsoft Foundry to OpenAI.com or a local model?"
 * - "How do the session advisors decide which conversation a request belongs to?"
 * - "How would I swap InMemorySessionRepository for the JDBC session repository?"
 */
@Configuration
public class SpringAiConfig {

    /**
     * In-memory store for session events. Each session is keyed by its conversation ID.
     * Loses all data on application restart — swap for a JDBC repository in production.
     */
    @Bean
    public SessionRepository sessionRepository() {
        return InMemorySessionRepository.builder().build();
    }

    /**
     * The API the session advisors use to read a conversation's history and append to it.
     */
    @Bean
    public SessionService sessionService(SessionRepository sessionRepository) {
        return DefaultSessionService.builder()
                .sessionRepository(sessionRepository)
                .build();
    }
}
