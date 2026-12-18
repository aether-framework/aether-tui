package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.render.AnsiWriter;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Diff;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Renders two frames of a small styled screen to standard output with the render layer alone.
 *
 * <p>The demo draws a 60x12 screen with the dark theme: a title in the accent color, the 16
 * indexed colors, an RGB gradient built with {@link Color#lerp(Color, Color, double)}, one word
 * per text attribute and a line mixing wide characters and emoji. It writes the first frame with
 * {@link Diff#full(Frame)}, then changes only the status line and writes
 * {@link Diff#between(Frame, Frame)}, which repaints just the changed cells.</p>
 *
 * <p>No terminal set-up happens here: the output is written to the normal screen, not the
 * alternate screen, and raw mode is not needed because the demo reads no input.</p>
 *
 * <h2>Running</h2>
 * <pre>{@code
 * mvn -B -q compile
 * java -cp aether-tui-engine/target/classes:aether-tui-examples/target/classes \
 *     de.splatgames.aether.tui.examples.RenderDemo
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>The class holds no state of its own; every run builds its own {@link ScreenBuffer}. Two runs
 * at the same time would still interleave their escape sequences on {@link System#out}.</p>
 *
 * @author Erik Pförtner
 * @see ScreenBuffer
 * @see AnsiWriter
 * @since 0.1.0
 */
public final class RenderDemo {

    /**
     * The width of the demo screen in columns, wide enough for the 40-step gradient behind its label.
     */
    private static final int WIDTH = 60;

    /**
     * The height of the demo screen in rows; the cursor is parked on the last one.
     */
    private static final int HEIGHT = 12;

    /**
     * The row of the status line, the only part of the screen the second frame changes.
     */
    private static final int STATUS_ROW = 10;

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private RenderDemo() {
    }

    /**
     * Draws and writes both frames.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * RenderDemo.main(new String[0]);
     * }</pre>
     *
     * @param args the command-line arguments; ignored
     * @throws IOException declared because {@link AnsiWriter#write(Diff, java.io.OutputStream)}
     *                     declares it; {@link System#out} is a {@link java.io.PrintStream}, which
     *                     records write errors instead of throwing them, so it is not thrown in
     *                     practice
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final Theme theme = Theme.dark();
        final Style base = theme.baseStyle();
        final ScreenBuffer buffer = new ScreenBuffer(WIDTH, HEIGHT);

        buffer.fill(0, 0, WIDTH, HEIGHT, new Cell(" ", base));
        buffer.putString(2, 0, "Aether TUI render demo", base.withForeground(theme.accent()).withBold(true));

        int column = buffer.putString(2, 2, "Indexed: ", base);
        for (int index = 0; index < 16; index++) {
            column = buffer.putString(column, 2, "  ", base.withBackground(Color.indexed(index)));
        }

        column = buffer.putString(2, 4, "Gradient: ", base);
        final Color from = theme.accent();
        final Color to = theme.error();
        final int steps = 40;
        for (int step = 0; step < steps; step++) {
            final double t = step / (double) (steps - 1);
            column = buffer.putString(column, 4, " ", base.withBackground(Color.lerp(from, to, t)));
        }

        column = buffer.putString(2, 6, "bold", base.withBold(true)) + 1;
        column = buffer.putString(column, 6, "dim", base.withDim(true)) + 1;
        column = buffer.putString(column, 6, "italic", base.withItalic(true)) + 1;
        column = buffer.putString(column, 6, "underline", base.withUnderline(true)) + 1;
        column = buffer.putString(column, 6, "reverse", base.withReverse(true)) + 1;
        buffer.putString(column, 6, "strikethrough", base.withStrikethrough(true));

        buffer.putString(2, 8, "Wide: 漢字 and \uD83D\uDE00", base);

        buffer.putString(2, STATUS_ROW, "Status: rendering", base.withForeground(theme.accent()));
        buffer.setCursor(new Position(0, HEIGHT - 1));
        final Frame first = buffer.toFrame();
        AnsiWriter.write(Diff.full(first), System.out);

        buffer.fill(0, STATUS_ROW, WIDTH, 1, new Cell(" ", base));
        buffer.putString(2, STATUS_ROW, "Status: done", base.withForeground(theme.success()));
        final Frame second = buffer.toFrame();
        AnsiWriter.write(Diff.between(first, second), System.out);

        System.out.println();
    }
}
