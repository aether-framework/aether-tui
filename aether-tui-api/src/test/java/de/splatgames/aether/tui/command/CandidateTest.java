package de.splatgames.aether.tui.command;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CandidateTest {

    @Test
    void factories() {
        assertEquals(new Candidate("config", "config", "", true), Candidate.of("config"));
        assertEquals(new Candidate("--json", "--json", "machine-readable output", true),
                Candidate.of("--json", "machine-readable output"));
        assertEquals("", new Candidate("", "(empty)", "", false).value());
    }

    @Test
    void nullsThrow() {
        assertEquals("value", assertThrows(NullPointerException.class, () -> Candidate.of(null)).getMessage());
        assertEquals("description",
                assertThrows(NullPointerException.class, () -> Candidate.of("x", null)).getMessage());
        assertEquals("display",
                assertThrows(NullPointerException.class, () -> new Candidate("x", null, "", true)).getMessage());
    }
}
