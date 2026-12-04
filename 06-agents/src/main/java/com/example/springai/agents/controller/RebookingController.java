package com.example.springai.agents.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.springai.agents.showcase.RebookingService;

/**
 * Endpoints of the Spring AI Agent showcase: start a rebooking run, then approve or
 * decline the offer when the run pauses for a person.
 */
@RestController
@RequestMapping("/api/agents/showcase")
public class RebookingController {

    public record RebookRequest(String message) {
    }

    public record Decision(boolean approved, String note) {
    }

    /** {@code result} is the Markdown summary the demo page renders, like the other patterns. */
    public record RebookingResponse(String status, String result, String runId, String question, long timestamp) {

        static RebookingResponse of(RebookingService.Outcome outcome) {
            return new RebookingResponse(outcome.status().name(), outcome.summary(), outcome.runId(),
                    outcome.question(), System.currentTimeMillis());
        }
    }

    private final RebookingService rebookingService;

    public RebookingController(RebookingService rebookingService) {
        this.rebookingService = rebookingService;
    }

    @PostMapping("/rebook")
    public RebookingResponse rebook(@RequestBody RebookRequest request) {
        return RebookingResponse.of(rebookingService.rebook(request.message()));
    }

    @PostMapping("/rebook/{runId}/approval")
    public ResponseEntity<RebookingResponse> decide(@PathVariable String runId, @RequestBody Decision decision) {
        return rebookingService.decide(runId, decision.approved(), decision.note())
                .map(outcome -> ResponseEntity.ok(RebookingResponse.of(outcome)))
                .orElse(ResponseEntity.notFound().build());
    }
}
