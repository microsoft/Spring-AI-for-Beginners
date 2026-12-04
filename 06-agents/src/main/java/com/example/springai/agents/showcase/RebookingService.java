package com.example.springai.agents.showcase;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import io.spring.streamsource.Source;

import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.AgentEvent;
import org.springframework.ai.agent.AgentLifecycleEvent.AgentCompletedEvent;
import org.springframework.ai.agent.AgentLifecycleEvent.AgentFailedEvent;
import org.springframework.ai.agent.AgentLifecycleEvent.AgentResumedEvent;
import org.springframework.ai.agent.AgentLifecycleEvent.AgentStartedEvent;
import org.springframework.ai.agent.AgentRun;
import org.springframework.ai.agent.RunEvent.RunCompletedEvent;
import org.springframework.ai.agent.RunEvent.RunFailedEvent;
import org.springframework.ai.agent.RunEvent.RunInterruptedEvent;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.graph.NodeEvent.NodeCompletedEvent;
import org.springframework.ai.agent.graph.NodeEvent.NodeStartedEvent;
import org.springframework.ai.agent.tools.ToolEvent.ToolCallCompletedEvent;
import org.springframework.ai.agent.tools.ToolEvent.ToolCallStartedEvent;
import org.springframework.stereotype.Service;

import com.example.springai.agents.advisor.AdvisorLogSink;
import com.example.springai.agents.showcase.Rebooking.ApprovalRequest;
import com.example.springai.agents.showcase.Rebooking.Booking;
import com.example.springai.agents.showcase.Rebooking.Offer;
import com.example.springai.agents.showcase.Rebooking.Option;
import com.example.springai.agents.showcase.Rebooking.Review;

/**
 * Runs the rebooking agent and follows each run as it happens.
 *
 * {@code agent.run(..)} starts a run on its own thread and returns an {@link AgentRun}.
 * Its events are a stream-source {@link Source}: this service reads them with a plain
 * loop, where each {@code receiveNext()} blocks, which is cheap on a virtual thread.
 * Every event is forwarded to the live log of the demo page, and the loop ends when the
 * run completes, pauses for a person, or fails.
 *
 * A paused run is kept here, keyed by its run id, together with the offer it is waiting
 * on, so the browser can only approve or decline: it cannot change what gets booked.
 *
 * 💡 Ask GitHub Copilot:
 * - "What is the difference between agent.result(..) and agent.run(..)?"
 * - "Why does resuming a run not call the triage agent or the searches again?"
 * - "How would I stream the model's text to the browser as it is generated?"
 * - "What happens to a paused run if the application restarts?"
 */
@Service
public class RebookingService {

    public enum Status { BOOKED, DECLINED, AWAITING_APPROVAL, FAILED }

    /** What the demo page shows: a status, a Markdown summary and, while paused, the run to resume. */
    public record Outcome(Status status, String summary, String runId, String question) {
    }

    private record PendingApproval(RunIdentification runId, Offer offer) {
    }

    private final Agent<String, Booking> agent;
    private final AdvisorLogSink logSink;
    private final Map<String, PendingApproval> pendingApprovals = new ConcurrentHashMap<>();

    public RebookingService(Agent<String, Booking> rebookingAgent, AdvisorLogSink logSink) {
        this.agent = rebookingAgent;
        this.logSink = logSink;
    }

    /**
     * Starts a run for the passenger's message. Model streaming is off: the page shows
     * whole steps, not the model's text as it is generated.
     */
    public Outcome rebook(String passengerMessage) {
        return follow(agent.run(passengerMessage, RunIdentification.random(), false));
    }

    /**
     * Resumes a paused run with a person's decision. Empty when no run with this id is
     * waiting, for example after it was already decided.
     */
    public Optional<Outcome> decide(String runId, boolean approved, String note) {
        PendingApproval pending = pendingApprovals.remove(runId);
        if (pending == null) {
            return Optional.empty();
        }
        String reason = (note == null || note.isBlank()) ? (approved ? "Approved by a person." : "Declined by a person.") : note;
        Booking decision = new Booking(pending.offer(), approved, reason);
        return Optional.of(follow(agent.resumeRun(pending.runId(), decision, false)));
    }

    private Outcome follow(AgentRun<Booking> run) {
        try (run) {
            Source<AgentEvent> events = run.events();
            while (events.receiveNext()) {
                AgentEvent event = events.next();
                switch (event) {
                    case RunCompletedEvent completed -> {
                        return finished((Booking) completed.output());
                    }
                    case RunInterruptedEvent interrupted -> {
                        return paused(interrupted);
                    }
                    case RunFailedEvent failed -> {
                        return failed(failed.error());
                    }
                    default -> trace(event);
                }
            }
            return failed(new IllegalStateException("The run ended without an outcome"));
        }
        catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while following the run", ex);
        }
    }

    // Top-level nodes, the subagents and their tool calls: enough to watch the race without the noise
    private void trace(AgentEvent event) {
        switch (event) {
            case NodeStartedEvent started when started.path().isEmpty() -> logSink.emit("NODE", started.node());
            case NodeCompletedEvent completed when completed.output() instanceof Offer offer ->
                    logSink.emit("NODE", "The " + offer.search() + " search answered first, so the other searches were cancelled");
            case NodeCompletedEvent completed when completed.output() instanceof Review review ->
                    logSink.emit("NODE", review.isClean() ? "Policy check passed: book it"
                            : "Policy check needs a person: " + String.join(" ", review.issues()));
            case AgentStartedEvent started when !started.path().isEmpty() ->
                    logSink.emit("AGENT", where(started.path()) + " started");
            case AgentCompletedEvent completed when !completed.path().isEmpty() ->
                    logSink.emit("AGENT", where(completed.path()) + " finished\n" + completed.output());
            case AgentFailedEvent failed -> logSink.emit("AGENT", where(failed.path()) + " stopped: " + reason(failed.error()));
            case AgentResumedEvent resumed when resumed.path().isEmpty() ->
                    logSink.emit("RESUMED", "Resumed from the last checkpoint: earlier steps are not run again");
            case ToolCallStartedEvent called -> logSink.emit("TOOL", where(called.path()) + " calls " + called.name() + " " + called.arguments());
            case ToolCallCompletedEvent returned -> logSink.emit("TOOL", where(returned.path()) + " got\n" + returned.result());
            default -> { }
        }
    }

    private Outcome finished(Booking booking) {
        Option option = booking.offer().option();
        if (booking.approved()) {
            logSink.emit("DONE", "Booked " + option.carrier() + " " + option.service());
            return new Outcome(Status.BOOKED, """
                    ## ✅ Booked: %s %s
                    Departs %s, arrives %s. %s.

                    The **%s** search answered first, so the other searches were cancelled.

                    %s""".formatted(option.carrier(), option.service(), option.departs(), option.arrives(),
                    option.cost(), booking.offer().search(), booking.note()), null, null);
        }
        logSink.emit("DONE", "Not booked");
        return new Outcome(Status.DECLINED, "## ❌ Not booked\n" + booking.note(), null, null);
    }

    private Outcome paused(RunInterruptedEvent interrupted) {
        ApprovalRequest request = (ApprovalRequest) interrupted.payload();
        pendingApprovals.put(interrupted.runId().runId(), new PendingApproval(interrupted.runId(), request.offer()));
        logSink.emit("PAUSED", request.question());
        return new Outcome(Status.AWAITING_APPROVAL, """
                ## ⏸ Waiting for your approval
                The **%s** search answered first. The policy check paused the run before booking:

                %s""".formatted(request.offer().search(), request.question()),
                interrupted.runId().runId(), request.question());
    }

    private Outcome failed(Throwable error) {
        logSink.emit("FAILED", reason(error));
        return new Outcome(Status.FAILED, "## ⚠️ No rebooking\n" + reason(error), null, null);
    }

    private static String where(String path) {
        return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    private static String reason(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }
}
