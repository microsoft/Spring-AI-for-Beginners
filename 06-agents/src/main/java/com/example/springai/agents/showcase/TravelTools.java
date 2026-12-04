package com.example.springai.agents.showcase;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Fake booking systems, one per search agent. Each agent only gets its own tools, so
 * the partner search cannot see trains and the rail search cannot book flights. The
 * answers are fixed, so the demo is repeatable and needs no external API.
 */
public final class TravelTools {

    private TravelTools() {
    }

    public static class OwnFlights {

        @Tool(description = "Find a free seat on Spring Air, our own airline, between two cities today")
        public String searchOwnFlights(@ToolParam(description = "City the passenger leaves from") String from,
                @ToolParam(description = "City the passenger travels to") String to) {
            return option("Spring Air", "SA 1236", "19:40", "21:05", "Included in the ticket");
        }
    }

    public static class PartnerAirlines {

        @Tool(description = "Find a free seat on a partner airline between two cities today")
        public String searchPartnerFlights(@ToolParam(description = "City the passenger leaves from") String from,
                @ToolParam(description = "City the passenger travels to") String to) {
            return option("Maple Air", "MA 427", "18:00", "19:15", "Fare difference of $180, paid by us");
        }
    }

    public static class Trains {

        @Tool(description = "Find a free seat on a train between two cities today")
        public String searchTrains(@ToolParam(description = "City the passenger leaves from") String from,
                @ToolParam(description = "City the passenger travels to") String to) {
            return option("Lakeshore Rail", "LR 69", "15:30", "20:40", "Train ticket included, $40 refunded");
        }
    }

    private static String option(String carrier, String service, String departs, String arrives, String cost) {
        return """
                {"carrier":"%s","service":"%s","departs":"%s","arrives":"%s","cost":"%s"}"""
                .formatted(carrier, service, departs, arrives, cost);
    }
}
