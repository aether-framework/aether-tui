package de.splatgames.aether.tui.terminal;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link TerminalCapabilities}: the color detection rules of
 * {@link TerminalCapabilities#fromEnvironment(Map)} in their order of precedence, the handling of
 * absent, empty and {@code null} values, the {@code null} checks, and the ascending declaration
 * order of {@link ColorDepth}.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class TerminalCapabilitiesTest {

    @NotNull
    private static ColorDepth depthOf(@NotNull final Map<String, String> environment) {
        return TerminalCapabilities.fromEnvironment(environment).colorDepth();
    }

    @Test
    void nullEnvironmentThrowsNpe() {
        final NullPointerException e =
                assertThrows(NullPointerException.class, () -> TerminalCapabilities.fromEnvironment(null));
        assertEquals("environment", e.getMessage());
    }

    @Test
    void nullColorDepthThrowsNpe() {
        final NullPointerException e =
                assertThrows(NullPointerException.class, () -> new TerminalCapabilities(null));
        assertEquals("colorDepth", e.getMessage());
    }

    @Test
    void emptyEnvironmentIsBasic16() {
        assertEquals(ColorDepth.BASIC_16, depthOf(Map.of()));
    }

    @Test
    void noColorNonEmptyWinsOverTruecolor() {
        assertEquals(ColorDepth.NONE,
                depthOf(Map.of("NO_COLOR", "1", "COLORTERM", "truecolor", "TERM", "xterm-256color")));
    }

    @Test
    void noColorZeroStillDisables() {
        assertEquals(ColorDepth.NONE, depthOf(Map.of("NO_COLOR", "0", "TERM", "xterm")));
    }

    @Test
    void noColorEmptyIsIgnored() {
        assertEquals(ColorDepth.TRUE_COLOR, depthOf(Map.of("NO_COLOR", "", "COLORTERM", "truecolor")));
    }

    @Test
    void dumbTermIsNone() {
        assertEquals(ColorDepth.NONE, depthOf(Map.of("TERM", "dumb")));
    }

    @Test
    void dumbTermWinsOverColorterm() {
        assertEquals(ColorDepth.NONE, depthOf(Map.of("TERM", "dumb", "COLORTERM", "24bit")));
    }

    @Test
    void colortermTruecolor() {
        assertEquals(ColorDepth.TRUE_COLOR, depthOf(Map.of("COLORTERM", "truecolor", "TERM", "xterm")));
    }

    @Test
    void colortermTruecolorCaseInsensitive() {
        assertEquals(ColorDepth.TRUE_COLOR, depthOf(Map.of("COLORTERM", "TrueColor")));
        assertEquals(ColorDepth.TRUE_COLOR, depthOf(Map.of("COLORTERM", "24BIT")));
    }

    @Test
    void colorterm24bit() {
        assertEquals(ColorDepth.TRUE_COLOR, depthOf(Map.of("COLORTERM", "24bit")));
    }

    @Test
    void colortermYesFallsThroughToTerm() {
        assertEquals(ColorDepth.INDEXED_256, depthOf(Map.of("COLORTERM", "yes", "TERM", "xterm-256color")));
        assertEquals(ColorDepth.BASIC_16, depthOf(Map.of("COLORTERM", " truecolor")));
    }

    @Test
    void term256color() {
        assertEquals(ColorDepth.INDEXED_256, depthOf(Map.of("TERM", "xterm-256color")));
    }

    @Test
    void screen256color() {
        assertEquals(ColorDepth.INDEXED_256, depthOf(Map.of("TERM", "screen-256color")));
    }

    @Test
    void plainXtermIsBasic16() {
        assertEquals(ColorDepth.BASIC_16, depthOf(Map.of("TERM", "xterm")));
        assertEquals(ColorDepth.BASIC_16, depthOf(Map.of("TERM", "")));
        assertEquals(ColorDepth.BASIC_16, depthOf(Map.of("TERM", "dumb ")));
    }

    @Test
    void nullValueTreatedAsAbsent() {
        final Map<String, String> environment = new HashMap<>();
        environment.put("NO_COLOR", null);
        environment.put("TERM", null);
        environment.put("COLORTERM", null);
        assertEquals(ColorDepth.BASIC_16, depthOf(environment));
    }

    @Test
    void colorDepthOrderAscending() {
        assertEquals(List.of(ColorDepth.NONE, ColorDepth.BASIC_16, ColorDepth.INDEXED_256, ColorDepth.TRUE_COLOR),
                List.of(ColorDepth.values()));
        assertTrue(ColorDepth.TRUE_COLOR.compareTo(ColorDepth.INDEXED_256) > 0);
        assertTrue(ColorDepth.BASIC_16.compareTo(ColorDepth.INDEXED_256) < 0);
    }
}
