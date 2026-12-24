package de.splatgames.aether.tui.examples.docs.colors;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;

/** Chooses a theme that the terminal can show. */
final class Themes {

    private Themes() {
    }

    // @start region="choose-colors-and-a-theme-by-depth"
    static Theme themeFor(ColorDepth depth, boolean light) {
        return switch (depth) {
            case TRUE_COLOR -> light ? Theme.light() : Theme.dark();
            case INDEXED_256 -> light
                    ? indexed(231, 236, 26, 124, 28)
                    : indexed(234, 253, 75, 168, 114);
            case BASIC_16 -> new Theme(Color.DEFAULT, Color.DEFAULT,
                    Color.indexed(4), Color.indexed(1), Color.indexed(2));
            case NONE -> new Theme(Color.DEFAULT, Color.DEFAULT,
                    Color.DEFAULT, Color.DEFAULT, Color.DEFAULT);
        };
    }

    private static Theme indexed(int background, int foreground,
            int accent, int error, int success) {
        return new Theme(
                Color.indexed(background), Color.indexed(foreground),
                Color.indexed(accent), Color.indexed(error),
                Color.indexed(success));
    }
    // @end

    // @start region="choose-colors-and-a-theme-run"
    static void run(Terminal terminal, Program program, boolean light)
            throws IOException {
        ColorDepth depth = terminal.capabilities().colorDepth();
        try (EventLoop loop = EventLoop.builder(terminal)
                .theme(themeFor(depth, light))
                .build()) {
            loop.run(program);
        }
    }
    // @end

    // @start region="choose-colors-and-a-theme-own"
    static final Theme FOREST = new Theme(
            Color.hex(0x10201A),   // background
            Color.hex(0xE4EFE7),   // foreground
            Color.hex(0xA6F25E),   // accent: selection and focus
            Color.hex(0xFF8A80),   // error
            Color.hex(0x7BD88F));  // success
    // @end
}
