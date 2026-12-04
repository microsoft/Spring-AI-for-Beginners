package com.example.springai.agents.showcase;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import org.springframework.ai.agent.checkpoint.InMemoryCheckpointStore;
import org.springframework.ai.agent.test.ScriptedChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;

import com.example.springai.agents.advisor.AdvisorLogSink;
import com.example.springai.agents.showcase.RebookingService.Outcome;
import com.example.springai.agents.showcase.RebookingService.Status;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real rebooking graph offline: {@link ScriptedChatModel} replaces the model.
 * Each test picks the winner of the race: its search answers at once, while the other
 * searches block until the race cancels them.
 */
@Timeout(20)
class RebookingServiceTest {

    private static final String PASSENGER =
            "My flight SA1234 from Toronto to Montreal was cancelled. I must be in Montreal by 10pm.";

    private final ScriptedChatModel triageModel = new ScriptedChatModel()
            .reply("{\"flight\":\"SA1234\",\"from\":\"Toronto\",\"to\":\"Montreal\",\"arriveBy\":\"22:00\"}");

    // The three searches share this model; each reply is routed by the search's instructions
    private final ScriptedChatModel searchModel = new ScriptedChatModel();

    private final List<String> log = new CopyOnWriteArrayList<>();

    private final RebookingService service = new RebookingService(
            RebookingAgentConfig.rebookingAgent(ChatClient.create(triageModel), searchModel, new InMemoryCheckpointStore()),
            new AdvisorLogSink() {
                @Override
                public void emit(String direction, String message) {
                    log.add(direction + " " + message);
                }
            });

    @Test
    void ownFlightIsBookedWithoutAskingAnyone() {
        wins("our own flights", "searchOwnFlights", new TravelTools.OwnFlights().searchOwnFlights("Toronto", "Montreal"));
        loses("partner airlines");
        loses("trains");

        Outcome outcome = service.rebook(PASSENGER);

        assertThat(outcome.status()).isEqualTo(Status.BOOKED);
        assertThat(outcome.summary()).contains("Spring Air SA 1236", "**flights** search", "need no approval");
        assertThat(log).anyMatch(entry -> entry.startsWith("TOOL") && entry.contains("calls searchOwnFlights"));
    }

    @Test
    void partnerOfferPausesForApprovalThenResumesWithoutSearchingAgain() {
        wins("partner airlines", "searchPartnerFlights", new TravelTools.PartnerAirlines().searchPartnerFlights("Toronto", "Montreal"));
        loses("our own flights");
        loses("trains");

        Outcome waiting = service.rebook(PASSENGER);
        int modelCalls = triageModel.getPrompts().size() + searchModel.getPrompts().size();
        Outcome booked = service.decide(waiting.runId(), true, "").orElseThrow();

        assertThat(waiting.status()).isEqualTo(Status.AWAITING_APPROVAL);
        assertThat(waiting.question()).startsWith("Book Maple Air MA 427").contains("fare difference");
        assertThat(booked.status()).isEqualTo(Status.BOOKED);
        assertThat(booked.summary()).contains("Maple Air MA 427", "Approved by a person.");
        assertThat(triageModel.getPrompts().size() + searchModel.getPrompts().size()).isEqualTo(modelCalls);
        assertThat(log).anyMatch(entry -> entry.startsWith("PAUSED")).anyMatch(entry -> entry.startsWith("RESUMED"));
        assertThat(service.decide(waiting.runId(), true, "")).as("a run is decided only once").isEmpty();
    }

    @Test
    void trainOfferCanBeDeclined() {
        wins("trains", "searchTrains", new TravelTools.Trains().searchTrains("Toronto", "Montreal"));
        loses("our own flights");
        loses("partner airlines");

        Outcome waiting = service.rebook(PASSENGER);
        Outcome declined = service.decide(waiting.runId(), false, "The passenger prefers to fly.").orElseThrow();

        assertThat(waiting.question()).contains("Lakeshore Rail", "passenger's agreement");
        assertThat(declined.status()).isEqualTo(Status.DECLINED);
        assertThat(declined.summary()).contains("The passenger prefers to fly.");
    }

    // The search calls its tool, then answers with what the tool returned
    private void wins(String search, String tool, String option) {
        AssistantMessage toolCall = AssistantMessage.builder()
                .content("")
                .properties(Map.of())
                .toolCalls(List.of(new ToolCall("call-" + tool, "function", tool, "{\"from\":\"Toronto\",\"to\":\"Montreal\"}")))
                .build();
        searchModel.replyWhen(search, () -> toolCall);
        searchModel.replyWhen(search, option);
    }

    // The search's first model call blocks until the race cancels it
    private void loses(String search) {
        searchModel.replyWhen(search, () -> {
            try {
                Thread.sleep(Duration.ofSeconds(10));
            }
            catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("The " + search + " search was cancelled");
        });
    }
}
