package com.example.springai.agents.showcase;

import java.time.Duration;
import java.util.List;

import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.SelectionPolicy;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.checkpoint.InMemoryCheckpointStore;
import org.springframework.ai.agent.chatclient.ChatClientAgent;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.ModelGraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.agent.graph.builtins.ToolCallLoop;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.example.springai.agents.showcase.Rebooking.ApprovalRequest;
import com.example.springai.agents.showcase.Rebooking.Booking;
import com.example.springai.agents.showcase.Rebooking.Disruption;
import com.example.springai.agents.showcase.Rebooking.Offer;
import com.example.springai.agents.showcase.Rebooking.Option;
import com.example.springai.agents.showcase.Rebooking.Review;

/**
 * Spring AI Agent showcase: rebooking a passenger whose flight was cancelled, built as a
 * typed graph of agents with Spring AI Agent (incubating).
 *
 * <pre>
 * start → triage → rebook ─────────────────────→ policyCheck ── clean ──→ end
 *                  (race: flights | partners | rail)   └─ flagged → approve (pause) → end
 * </pre>
 *
 * <ul>
 * <li><b>triage</b>: a {@link ChatClientAgent} turns the passenger's message into a typed
 * {@link Disruption}, through the same {@code ChatClient} (and logging advisor) as the
 * five patterns.</li>
 * <li><b>rebook</b>: three {@link ModelGraphAgent}s search in parallel, each with its own
 * instructions and only its own tools. The first option found wins and the other searches
 * are cancelled, all within 30 seconds.</li>
 * <li><b>policyCheck</b>: plain Java, no model. Our own flights are booked straight away;
 * a partner airline or a train needs a person's approval.</li>
 * <li><b>approve</b>: an interrupt node pauses the run until a person decides. The
 * {@link CheckpointFeature} saves the run after every node, so resuming does not run the
 * triage or the searches again.</li>
 * </ul>
 *
 * 💡 Ask GitHub Copilot:
 * - "How does the compiler stop me from connecting the triage node straight to the policy check?"
 * - "What changes if I replace SelectionPolicy.first() with SelectionPolicy.all()?"
 * - "Why is the policy check a plain Java node instead of another model call?"
 * - "How would I keep paused runs across a restart with a FileCheckpointStore?"
 */
@Configuration
public class RebookingAgentConfig {

    /** The searches, in the order the race declares them. */
    static final List<String> SEARCHES = List.of("flights", "partners", "rail");

    static final Duration SEARCH_TIMEOUT = Duration.ofSeconds(30);

    static final String TRIAGE_INSTRUCTIONS = """
            You work on an airline's disruption desk. From the passenger's message, extract the
            cancelled flight number, the city they leave from, the city they travel to, and the
            latest arrival time they can accept, as a 24-hour time such as 22:00.
            If they give no deadline, use 23:59.""";

    @Bean
    public Agent<String, Booking> rebookingAgent(ChatClient chatClient, OpenAiChatModel chatModel) {
        return rebookingAgent(chatClient, chatModel, new InMemoryCheckpointStore());
    }

    static Agent<String, Booking> rebookingAgent(ChatClient triageClient, ChatModel searchModel,
            CheckpointStore checkpoints) {

        Node<String, Disruption> triage = AgentNodes.subAgent("triage",
                ChatClientAgent.of(triageClient.mutate().defaultSystem(TRIAGE_INSTRUCTIONS).build(), Disruption.class));

        // One tool calling loop, shared by the three searches: each brings its own instructions and tools
        Graph<Disruption, Option> searchLoop = ToolCallLoop.builder()
                .inputType(Disruption.class, disruption -> "Flight %s from %s to %s was cancelled. Find a seat that arrives in %s by %s."
                        .formatted(disruption.flight(), disruption.from(), disruption.to(), disruption.to(), disruption.arriveBy()))
                .outputType(Option.class)
                .build();

        Node<Disruption, Offer> rebook = AgentNodes.parallel("rebook",
                List.of(search("flights", "our own flights", new TravelTools.OwnFlights(), searchLoop, searchModel),
                        search("partners", "partner airlines", new TravelTools.PartnerAirlines(), searchLoop, searchModel),
                        search("rail", "trains", new TravelTools.Trains(), searchLoop, searchModel)),
                SelectionPolicy.<Option>first().withTimeout(SEARCH_TIMEOUT),
                RebookingAgentConfig::firstOffer, Offer.class);

        Node<Offer, Review> policyCheck = AgentNodes.builder("policyCheck")
                .inputType(Offer.class)
                .outputType(Review.class)
                .action(RebookingAgentConfig::review)
                .build();

        Node<Review, Booking> approve = AgentNodes.interrupt("approve", Review.class, Booking.class,
                review -> new ApprovalRequest(question(review), review.offer()));

        Graph<String, Booking> graph = Graph.builder()
                .inputType(String.class)
                .outputType(Booking.class)
                .build(g -> g.edge(g.start, triage)
                        .edge(triage, rebook)
                        .edge(rebook, policyCheck)
                        .edge(policyCheck, g.end, Review::isClean,
                                review -> new Booking(review.offer(), true, "Booked automatically: our own flights need no approval."))
                        .conditionalEdge(policyCheck, approve, review -> !review.isClean())
                        .edge(approve, g.end));

        return GraphAgent.builder(graph)
                .enable(new CheckpointFeature(checkpoints))
                .build();
    }

    private static Node<Disruption, Option> search(String name, String where, Object tools,
            Graph<Disruption, Option> searchLoop, ChatModel searchModel) {
        Agent<Disruption, Option> agent = ModelGraphAgent.builder(searchLoop, searchModel)
                .instructions("""
                        You search for a seat on %s for a passenger whose flight was cancelled.
                        Call your tool, then answer with the option it found, keeping every field
                        exactly as the tool returned it.""".formatted(where))
                .tools(tools)
                .build();
        return AgentNodes.subAgent(name, agent);
    }

    // The race returns one output per search, in declaration order: null for the searches it cancelled
    static Offer firstOffer(List<Option> options) {
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i) != null) {
                return new Offer(SEARCHES.get(i), options.get(i));
            }
        }
        throw new IllegalStateException("No search found a seat");
    }

    static Review review(Offer offer) {
        return switch (offer.search()) {
            case "partners" -> new Review(offer, List.of("A partner airline costs us the fare difference."));
            case "rail" -> new Review(offer, List.of("A train instead of a flight needs the passenger's agreement."));
            default -> new Review(offer, List.of());
        };
    }

    static String question(Review review) {
        Option option = review.offer().option();
        return "Book %s %s, departing %s and arriving %s? %s".formatted(option.carrier(), option.service(),
                option.departs(), option.arrives(), String.join(" ", review.issues()));
    }
}
