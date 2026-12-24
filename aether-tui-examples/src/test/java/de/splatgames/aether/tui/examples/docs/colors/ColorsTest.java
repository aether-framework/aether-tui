package de.splatgames.aether.tui.examples.docs.colors;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.examples.docs.harness.MemoryTerminal;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(60)
final class ColorsTest {

    private static String written(Theme theme) throws IOException {
        MemoryTerminal terminal = new MemoryTerminal(20, 3);
        terminal.type("q");
        try (Terminal opened = terminal; EventLoop loop = EventLoop.builder(opened).theme(theme).build()) {
            loop.run(new TaskStates());
        }
        return terminal.written();
    }

    @Test
    void everyDepthGetsColorsThatItCanShow() throws IOException {
        for (boolean light : new boolean[] {false, true}) {
            assertTrue(written(Themes.themeFor(ColorDepth.TRUE_COLOR, light)).contains("38;2;"));
            String indexed = written(Themes.themeFor(ColorDepth.INDEXED_256, light));
            assertTrue(indexed.contains("38;5;"));
            assertFalse(indexed.contains("38;2;"));
            String basic = written(Themes.themeFor(ColorDepth.BASIC_16, light));
            assertTrue(basic.contains("31"));
            assertFalse(basic.contains("38;"));
            String none = written(Themes.themeFor(ColorDepth.NONE, light));
            assertFalse(none.contains("31"));
            assertFalse(none.contains("38;"));
            assertFalse(none.contains("48;"));
        }
    }

    @Test
    void theLibraryWritesTheChosenColors() throws IOException {
        assertTrue(written(Themes.FOREST).contains("48;2;16;32;26"));
    }

    @Test
    void theEnvironmentDecidesTheDepth() {
        assertEquals(ColorDepth.NONE, depth(Map.of("NO_COLOR", "1", "TERM", "xterm-256color")));
        assertEquals(ColorDepth.INDEXED_256, depth(Map.of("NO_COLOR", "", "TERM", "xterm-256color")));
        assertEquals(ColorDepth.TRUE_COLOR, depth(Map.of("COLORTERM", "truecolor")));
        assertEquals(ColorDepth.BASIC_16, depth(Map.of()));
    }

    private static ColorDepth depth(Map<String, String> environment) {
        return TerminalCapabilities.fromEnvironment(environment).colorDepth();
    }

    @Test
    void theStateIsReadableWithoutColor() throws IOException {
        assertEquals(Screens.expected("colors/states.txt"), Screens.draw(20, 3, new TaskStates()::render));
        assertEquals(Color.DEFAULT, Themes.themeFor(ColorDepth.NONE, false).accent());
    }
}
