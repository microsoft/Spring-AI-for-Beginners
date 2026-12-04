package com.example.springai.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ConversationService - Stateful Conversation Management
 * Run: ./start.sh (from module directory, after deploying Azure resources with azd up)
 *
 * Service for managing conversational interactions with memory.
 * Maintains separate conversation histories for different conversation IDs.
 *
 * This demonstrates the core difference between stateless and stateful AI:
 * - Without memory: Each request is independent, no context
 * - With memory: The recent turns of the conversation are sent with each request
 *
 * Conversation history is managed automatically by the session advisors
 * ({@link SessionAdvisors}) wired into {@link ChatClient}. They read the session ID
 * from the request, load that session's history from the shared {@link SessionService}
 * into the prompt, and append the new exchange — no manual add/get bookkeeping
 * needed in this service.
 *
 * Key Concepts:
 * - ChatClient fluent API with advisor-driven memory
 * - A session keeps every message as an event in an append-only log
 * - Compaction keeps the last 5 turns (10 messages) in view; older turns stay in the log
 * - Per-conversation isolation via {@code SessionAdvisors.session(conversationId)}
 *
 * 💡 Ask GitHub Copilot:
 * - "How do the session advisors decide which messages to include in each call?"
 * - "Can I store sessions in a database instead of in memory?"
 * - "What happens if I keep more turns in view than the model's token limit allows?"
 * - "How would I summarize old turns instead of dropping them from the view?"
 */
@Service
public class ConversationService {

    /** Turns kept in view after compaction: 5 turns of 2 messages = the last 10 messages. */
    private static final int KEPT_TURNS = 5;

    private final ChatClient chatClient;
    private final SessionService sessionService;
    private final Set<String> activeConversations = ConcurrentHashMap.newKeySet();

    public ConversationService(ChatClient.Builder chatClientBuilder, SessionService sessionService) {
        this.sessionService = sessionService;
        this.chatClient = chatClientBuilder
                .defaultAdvisors(SessionAdvisors.builder(sessionService)
                        .compaction(new TurnCountTrigger(KEPT_TURNS),
                                WindowCompactionStrategy.builder().lastTurns(KEPT_TURNS).build())
                        .build())
                .build();
    }

    /**
     * Start a new conversation and return a unique conversation ID.
     *
     * @return new conversation ID
     */
    public String startConversation() {
        String conversationId = UUID.randomUUID().toString();
        activeConversations.add(conversationId);
        return conversationId;
    }

    /**
     * Send a message within an existing conversation. The session advisors load
     * the conversation's history for the given {@code conversationId}, send it
     * along with the new user message, and append the exchange to the session.
     *
     * @param conversationId the conversation ID
     * @param message the user message
     * @return AI response
     */
    public String chat(String conversationId, String message) {
        activeConversations.add(conversationId);

        return chatClient.prompt()
                .user(message)
                .advisors(SessionAdvisors.session(conversationId))
                .call()
                .content();
    }

    /**
     * Get the conversation history the model currently sees: the session's active view.
     *
     * @param conversationId the conversation ID
     * @return list of messages
     */
    public List<Message> getHistory(String conversationId) {
        return sessionService.getActiveMessages(conversationId);
    }

    /**
     * Clear conversation history for a given conversation ID.
     *
     * @param conversationId the conversation ID
     */
    public void clearConversation(String conversationId) {
        sessionService.delete(conversationId);
        activeConversations.remove(conversationId);
    }

    /**
     * Check if a conversation exists.
     *
     * @param conversationId the conversation ID
     * @return true if conversation exists
     */
    public boolean conversationExists(String conversationId) {
        return activeConversations.contains(conversationId);
    }
}
