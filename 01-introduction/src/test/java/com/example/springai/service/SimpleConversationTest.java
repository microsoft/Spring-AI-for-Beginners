package com.example.springai.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Simple tests for ConversationService demonstrating conversation management and memory.
 * These tests validate conversation lifecycle, memory management, and context preservation.
 *
 * Testing Philosophy for Beginners:
 * - Uses Mockito to mock the underlying OpenAiChatModel
 * - The service consumes a {@link ChatClient}; here we hand it a real ChatClient built
 *   around the mocked ChatModel, so every fluent call still routes through the mock
 * - Memory is wired through a {@link SessionService} backed by
 *   {@link InMemorySessionRepository} \u2014 the same wiring used at runtime, but
 *   isolated per test
 * - Keeps tests fast, deterministic, and independent
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Conversation Service Tests")
class SimpleConversationTest {

    private ConversationService conversationService;

    @Mock
    private OpenAiChatModel mockChatModel;

    private static ChatResponse mockChatResponse(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    @BeforeEach
    void setUp() {
        // Set up default mock behavior - return a simple response
        when(mockChatModel.call(any(Prompt.class)))
            .thenReturn(mockChatResponse("This is a test response"));

        // ChatClient internally calls chatModel.getOptions().mutate() to
        // merge per-request options, so the mock must return a non-null instance.
        when(mockChatModel.getOptions())
            .thenReturn(OpenAiChatOptions.builder().build());

        // Real SessionService backed by an in-memory repository
        SessionService sessionService = DefaultSessionService.builder()
                .sessionRepository(InMemorySessionRepository.builder().build())
                .build();

        // Real ChatClient.Builder wrapping the mocked ChatModel so the fluent
        // chatClient.prompt(...).call() chain ultimately routes through the mock
        conversationService = new ConversationService(
                ChatClient.builder(mockChatModel),
                sessionService);
    }

    @Test
    @DisplayName("Should create a new conversation with unique ID")
    void shouldStartConversation() {
        // When
        String conversationId = conversationService.startConversation();

        // Then
        assertThat(conversationId)
            .isNotNull()
            .isNotEmpty();
        assertThat(conversationService.conversationExists(conversationId)).isTrue();
    }

    @Test
    @DisplayName("Should generate different conversation IDs for each new conversation")
    void shouldGenerateUniqueConversationIds() {
        // When
        String id1 = conversationService.startConversation();
        String id2 = conversationService.startConversation();

        // Then
        assertThat(id1).isNotEqualTo(id2);
    }

    @Test
    @DisplayName("Should maintain conversation history across multiple messages")
    void shouldMaintainConversationHistory() {
        // Given
        String conversationId = conversationService.startConversation();
        
        // Configure mock to return different responses
        when(mockChatModel.call(any(Prompt.class)))
            .thenReturn(mockChatResponse("Response 1"))
            .thenReturn(mockChatResponse("Response 2"))
            .thenReturn(mockChatResponse("Response 3"));

        // When
        conversationService.chat(conversationId, "First message");
        conversationService.chat(conversationId, "Second message");
        conversationService.chat(conversationId, "Third message");

        // Then
        List<Message> history = conversationService.getHistory(conversationId);
        assertThat(history).hasSize(6); // 3 user messages + 3 AI responses
    }

    @Test
    @DisplayName("Should include previous messages as context in new prompts")
    void shouldIncludeContextInPrompt() {
        // Given
        String conversationId = conversationService.startConversation();
        
        when(mockChatModel.call(any(Prompt.class)))
            .thenReturn(mockChatResponse("Response"));

        // When
        conversationService.chat(conversationId, "Tell me about Java");
        conversationService.chat(conversationId, "What about Spring Boot?");

        // Then
        List<Message> history = conversationService.getHistory(conversationId);
        assertThat(history).hasSize(4); // 2 user + 2 AI messages

        // The second call sends the first exchange along with the new question
        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(mockChatModel, times(2)).call(prompts.capture());
        assertThat(prompts.getAllValues().get(1).getInstructions())
            .extracting(Message::getText)
            .containsExactly("Tell me about Java", "Response", "What about Spring Boot?");
    }

    @Test
    @DisplayName("Should isolate conversations by ID")
    void shouldIsolateConversationsByid() {
        // Given
        String conv1 = conversationService.startConversation();
        String conv2 = conversationService.startConversation();
        
        when(mockChatModel.call(any(Prompt.class)))
            .thenReturn(mockChatResponse("Response"));

        // When
        conversationService.chat(conv1, "Message for conversation 1");
        conversationService.chat(conv2, "Message for conversation 2");

        // Then
        List<Message> history1 = conversationService.getHistory(conv1);
        List<Message> history2 = conversationService.getHistory(conv2);
        
        assertThat(history1).hasSize(2); // 1 user + 1 AI
        assertThat(history2).hasSize(2); // 1 user + 1 AI
        // Each conversation maintains its own separate history
    }

    @Test
    @DisplayName("Should clear conversation history")
    void shouldClearConversation() {
        // Given
        String conversationId = conversationService.startConversation();
        when(mockChatModel.call(any(Prompt.class)))
            .thenReturn(mockChatResponse("Response"));
        conversationService.chat(conversationId, "Test message");

        // When
        conversationService.clearConversation(conversationId);

        // Then
        assertThat(conversationService.conversationExists(conversationId)).isFalse();
        assertThat(conversationService.getHistory(conversationId)).isEmpty();
    }

    @Test
    @DisplayName("Should auto-create conversation if ID doesn't exist")
    void shouldAutoCreateConversationIfNotExists() {
        // Given
        String nonExistentId = "non-existent-conversation-id";
        when(mockChatModel.call(any(Prompt.class)))
            .thenReturn(mockChatResponse("Response"));

        // When
        String response = conversationService.chat(nonExistentId, "Test message");

        // Then
        assertThat(response).isNotNull();
        assertThat(conversationService.conversationExists(nonExistentId)).isTrue();
    }

    @Test
    @DisplayName("Should respect maximum message window of 10 messages")
    void shouldRespectMaxMessageWindow() {
        // Given
        String conversationId = conversationService.startConversation();
        when(mockChatModel.call(any(Prompt.class)))
            .thenReturn(mockChatResponse("Response"));

        // When - Send 12 messages (6 exchanges = 6 user + 6 AI messages = 12 total)
        for (int i = 1; i <= 6; i++) {
            conversationService.chat(conversationId, "Message " + i);
        }

        // Then - Compaction keeps only the last 5 turns (10 messages) in view
        List<Message> history = conversationService.getHistory(conversationId);
        assertThat(history).hasSize(10);
        assertThat(history.get(0).getText()).isEqualTo("Message 2");
    }
}
