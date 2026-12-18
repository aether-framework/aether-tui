package de.splatgames.aether.tui.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NamesTest {

    @Test
    void validCommandNames() {
        for (String name : List.of("config", "über", "日本", "a-b", "x_y", "a.b", "a-", "c1", "/x",
                "a\u00A0b")) {
            assertSame(name, Names.requireCommandName(name));
        }
    }

    @Test
    void invalidCommandNamesThrow() {
        for (String name : List.of("-x", "a b", "a\"b", "a=b", "", "a'b", "a\\b", "a\tb", "a\u0001b", "a\u3000b",
                "a\u007Fb")) {
            IllegalArgumentException e =
                    assertThrows(IllegalArgumentException.class, () -> Names.requireCommandName(name));
            assertEquals("invalid command name: '" + name + "'", e.getMessage());
        }
        assertThrows(NullPointerException.class, () -> Names.requireCommandName(null));
    }

    @Test
    void validOptionNames() {
        for (String name : List.of("-a", "-Z", "-9", "--dry-run", "--log.level", "--a", "--x_y", "--9z", "--a-")) {
            assertSame(name, Names.requireOptionName(name));
        }
    }

    @Test
    void invalidOptionNamesThrow() {
        for (String name : List.of("-ab", "-", "--", "---x", "--a=b", "-é", "--é", "x", "", "--a b", "-_",
                "--_a")) {
            IllegalArgumentException e =
                    assertThrows(IllegalArgumentException.class, () -> Names.requireOptionName(name));
            assertEquals("invalid option name: '" + name + "'", e.getMessage());
        }
        assertThrows(NullPointerException.class, () -> Names.requireOptionName(null));
    }

    @Test
    void labelRules() {
        for (String label : List.of("key", "file-name", "日本", "a.b", "N")) {
            assertSame(label, Names.requireLabel(label));
        }
        for (String label : List.of("", "a b", "<a>", "a>", "[a", "a]", "a\nb", "a\u0000")) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Names.requireLabel(label));
            assertEquals("invalid label: '" + label + "'", e.getMessage());
        }
    }

    @Test
    void defaultLabelStripsDashes() {
        assertEquals("theme", Names.defaultLabel("--theme"));
        assertEquals("t", Names.defaultLabel("-t"));
        assertEquals("dry-run", Names.defaultLabel("--dry-run"));
    }

    @Test
    void shortOptionDetection() {
        assertTrue(Names.isShortOption("-j"));
        assertFalse(Names.isShortOption("--json"));
    }
}
