package com.example.springai.mcp.client;

import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI configuration for the MCP client.
 *
 * Provides the session beans used by {@link AgentService} so the LLM
 * orchestrating MCP tool calls can remember context (notably the active
 * gameId) across turns within a conversation.
 *
 * This mirrors the same pattern shown in
 * <a href="../../../../../../../../../../01-introduction/src/main/java/com/example/springai/config/SpringAiConfig.java">Module 01's SpringAiConfig</a>:
 * an in-memory repository holding one session per conversation ID, read
 * and appended by the session advisors that {@link AgentService} wires
 * into its {@code ChatClient}.
 *
 * The OpenAI SDK starter (spring-ai-starter-model-openai) auto-configures
 * the {@code ChatClient.Builder} from Microsoft Foundry credentials in
 * application.yaml — no extra config needed here for that.
 *
 * 💡 Ask GitHub Copilot:
 * - "How would I swap InMemorySessionRepository for the JDBC session repository?"
 * - "How many turns should stay in view when each turn may include a tool-call round-trip?"
 * - "How would I add summarization so the agent can remember more than the window holds?"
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
