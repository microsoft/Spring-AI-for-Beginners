package com.example.springai.agents.controller;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.example.springai.agents.showcase.RebookingService;
import com.example.springai.agents.showcase.RebookingService.Outcome;
import com.example.springai.agents.showcase.RebookingService.Status;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RebookingControllerTest {

    private final RebookingService service = mock(RebookingService.class);

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new RebookingController(service)).build();

    @Test
    void pausedRunReturnsTheRunIdToApprove() throws Exception {
        when(service.rebook("Flight cancelled"))
                .thenReturn(new Outcome(Status.AWAITING_APPROVAL, "## Waiting", "run-1", "Book MA 427?"));

        mvc.perform(post("/api/agents/showcase/rebook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Flight cancelled\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_APPROVAL"))
                .andExpect(jsonPath("$.result").value("## Waiting"))
                .andExpect(jsonPath("$.runId").value("run-1"))
                .andExpect(jsonPath("$.question").value("Book MA 427?"));
    }

    @Test
    void decisionForAnUnknownRunIsNotFound() throws Exception {
        when(service.decide("run-2", true, null)).thenReturn(Optional.empty());

        mvc.perform(post("/api/agents/showcase/rebook/run-2/approval")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isNotFound());
    }
}
