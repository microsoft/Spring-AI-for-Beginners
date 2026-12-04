package com.example.springai.agents.showcase;

import java.util.List;

/**
 * The typed data that flows through the rebooking graph. Every node declares the
 * record it reads and the record it returns, so the compiler checks that each edge
 * connects compatible nodes.
 */
public final class Rebooking {

    private Rebooking() {
    }

    /** What the triage agent understood from the passenger's message. */
    public record Disruption(String flight, String from, String to, String arriveBy) {
    }

    /** A seat that one of the searches found. */
    public record Option(String carrier, String service, String departs, String arrives, String cost) {
    }

    /** The option that won the race, and the search that found it: flights, partners or rail. */
    public record Offer(String search, Option option) {
    }

    /** The policy check's verdict. An offer without issues is booked straight away. */
    public record Review(Offer offer, List<String> issues) {

        public boolean isClean() {
            return issues.isEmpty();
        }
    }

    /** What the run asks a person when it pauses before booking. */
    public record ApprovalRequest(String question, Offer offer) {
    }

    /** The result of a run, and the value a person resumes a paused run with. */
    public record Booking(Offer offer, boolean approved, String note) {
    }
}
