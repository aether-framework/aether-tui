package de.splatgames.aether.tui.examples.docs.harness;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Turns drawings into text, and reads the expected text of a sample. */
public final class Screens {

    private Screens() {
    }

    // @start region="harness-draw"
    /** Draws once, without an event loop, and returns the screen as text. */
    public static String draw(int columns, int rows, Consumer<ScreenBuffer> drawing) {
        var capabilities = new TerminalCapabilities(ColorDepth.TRUE_COLOR);
        var context = new AetherContext(capabilities, Theme.dark());
        var buffer = new ScreenBuffer(columns, rows);
        context.run(() -> drawing.accept(buffer));
        return text(buffer.toFrame());
    }

    /** The rows of a frame, without spaces and empty rows at the end. */
    public static String text(Frame frame) {
        return IntStream.range(0, frame.height())
                .mapToObj(row -> frame.rowText(row).stripTrailing())
                .collect(Collectors.joining("\n"))
                .stripTrailing() + "\n";
    }
    // @end

    /** Reads a file below {@code docs} in the test resources, such as {@code start/first-screen.txt}. */
    public static String expected(String path) throws IOException {
        String name = "/de/splatgames/aether/tui/examples/docs/" + path;
        try (InputStream in = Screens.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("no resource " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
