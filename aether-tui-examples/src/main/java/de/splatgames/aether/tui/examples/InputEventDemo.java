package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.input.InputDecoder;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * Prints every key press, mouse action, paste and resize as a decoded {@link InputEvent}.
 *
 * <p>The demo opens the terminal, switches to raw mode, and asks the terminal for any-event mouse
 * tracking ({@code ESC [ ? 1003 h}), SGR mouse coordinates ({@code ESC [ ? 1006 h}) and bracketed
 * paste ({@code ESC [ ? 2004 h}). It then reads input with {@link RawByteChannel#read}, hands the
 * bytes to an {@link InputDecoder} and prints each resulting event. Reads wait at most until the
 * decoder's escape timeout is due, so a lone Escape press shows up after 50 milliseconds; when
 * nothing arrives, {@link InputDecoder#checkTimeout()} resolves it. The terminal size is polled
 * between reads and every change is printed as a {@link ResizeEvent}.</p>
 *
 * <p>Try arrow keys with Shift or Ctrl, Alt+letter, function keys, moving and clicking the mouse,
 * the wheel, and pasting text. Press {@code q} or Ctrl+C to quit. The mouse and paste modes are
 * switched off again before raw mode is left, also if the demo fails.</p>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * java --enable-native-access=ALL-UNNAMED \
 *      -cp aether-tui-terminal/target/classes:aether-tui-engine/target/classes:aether-tui-examples/target/classes \
 *      de.splatgames.aether.tui.examples.InputEventDemo
 * }</pre>
 *
 * <h2>Output</h2>
 * <p>Raw mode disables output post-processing, so every line ends in {@code "\r\n"}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The class holds no mutable state; its constants are immutable. {@link #main(String[])} is
 * meant to run once, on the thread that owns the terminal; two runs at the same time would
 * compete for the same input and switch the terminal modes under each other.</p>
 *
 * @author Erik Pförtner
 * @see InputDecoder
 * @see InputEvent
 * @see Terminal
 * @since 0.1.0
 */
public final class InputEventDemo {

    /**
     * Switches on any-event mouse tracking, SGR mouse coordinates and bracketed paste, in that
     * order.
     */
    @NotNull
    private static final String ENABLE_MODES = "\u001B[?1003h\u001B[?1006h\u001B[?2004h";

    /**
     * Switches the modes of {@link #ENABLE_MODES} off again, in reverse order, so the shell is not
     * left receiving mouse reports after the demo ends.
     */
    @NotNull
    private static final String DISABLE_MODES = "\u001B[?2004l\u001B[?1006l\u001B[?1003l";

    /**
     * The longest wait for input while no escape sequence is pending; it bounds how late a resize
     * is noticed.
     */
    @NotNull
    private static final Duration POLL_INTERVAL = Duration.ofMillis(100);

    /**
     * The event of a plain {@code q} press, which ends the demo.
     */
    @NotNull
    private static final KeyEvent QUIT = new KeyEvent.CharKey('q', Modifiers.NONE);

    /**
     * The event of a Ctrl+C press, which ends the demo; in raw mode it arrives as input instead of
     * raising a signal.
     */
    @NotNull
    private static final KeyEvent INTERRUPT = new KeyEvent.CharKey('c', Modifiers.CONTROL);

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private InputEventDemo() {
    }

    /**
     * Runs the demo until {@code q}, Ctrl+C or end of input.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * InputEventDemo.main(new String[0]);
     * }</pre>
     *
     * <p>The call blocks the calling thread for the whole session: every read waits for input
     * until the decoder's escape timeout is due, or up to 100 milliseconds when none is pending.</p>
     *
     * @param args the command-line arguments; ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        try (Terminal terminal = Terminal.open()) {
            final RawByteChannel channel = terminal.channel();
            TerminalSize lastSize = terminal.size();
            print(channel, "press keys, use the mouse or paste text; q or Ctrl+C quits");
            print(channel, describe(new ResizeEvent(lastSize.columns(), lastSize.rows())));

            try (RawModeHandle raw = terminal.enterRawMode()) {
                write(channel, ENABLE_MODES);
                try {
                    final InputDecoder decoder = new InputDecoder();
                    final byte[] buffer = new byte[4096];
                    boolean running = true;
                    while (running) {
                        final Duration wait = decoder.timeUntilTimeout().orElse(POLL_INTERVAL);
                        final int n = channel.read(buffer, 0, buffer.length, wait);
                        if (n < 0) {
                            break;
                        }
                        final List<InputEvent> events = n > 0 ? decoder.feed(buffer, 0, n) : decoder.checkTimeout();
                        for (InputEvent event : events) {
                            print(channel, describe(event));
                            if (event.equals(QUIT) || event.equals(INTERRUPT)) {
                                running = false;
                            }
                        }
                        final TerminalSize size = terminal.size();
                        if (!size.equals(lastSize)) {
                            lastSize = size;
                            print(channel, describe(new ResizeEvent(size.columns(), size.rows())));
                        }
                    }
                } finally {
                    write(channel, DISABLE_MODES);
                }
            }
        }
    }

    /**
     * Builds the output line for one event: a readable description of its kind followed by its
     * {@code toString()} form.
     *
     * <p>The switch is exhaustive over the sealed event hierarchy, so a new event type fails to
     * compile here instead of being printed without a description. The {@code toString()} part
     * goes through {@link #printable(String)} because it can carry pasted control characters.</p>
     *
     * @param event the event to describe
     * @return the description, without a line terminator
     */
    @Contract(pure = true)
    @NotNull
    private static String describe(@NotNull final InputEvent event) {
        final String kind = switch (event) {
            case KeyEvent.CharKey(int codePoint, Modifiers modifiers) ->
                    "character '" + Character.toString(codePoint) + "'" + modifierSuffix(modifiers);
            case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, Modifiers modifiers) ->
                    "special key " + type + modifierSuffix(modifiers);
            case KeyEvent.FunctionKey(int number, Modifiers modifiers) ->
                    "function key F" + number + modifierSuffix(modifiers);
            case MouseEvent(MouseEvent.Action action, MouseEvent.Button button, int x, int y, Modifiers modifiers) ->
                    "mouse " + action + " " + button + " at column " + x + ", row " + y + modifierSuffix(modifiers);
            case PasteEvent(String text) -> "paste of " + text.length() + " chars";
            case ResizeEvent(int columns, int rows) -> "size " + columns + " columns x " + rows + " rows";
        };
        return kind + "   " + printable(event.toString());
    }

    /**
     * Names the modifier keys held during an event.
     *
     * <p>The names appear in the fixed order Shift, Alt, Control, Meta, whatever the order the
     * terminal reported them in.</p>
     *
     * @param modifiers the modifier state of the event
     * @return an empty string if no modifier is held, otherwise {@code " with"} followed by the
     *         space-separated names of the held modifiers
     */
    @Contract(pure = true)
    @NotNull
    private static String modifierSuffix(@NotNull final Modifiers modifiers) {
        if (modifiers.isNone()) {
            return "";
        }
        final StringBuilder suffix = new StringBuilder(" with");
        if (modifiers.shift()) {
            suffix.append(" Shift");
        }
        if (modifiers.alt()) {
            suffix.append(" Alt");
        }
        if (modifiers.control()) {
            suffix.append(" Control");
        }
        if (modifiers.meta()) {
            suffix.append(" Meta");
        }
        return suffix.toString();
    }

    /**
     * Replaces control characters with visible escapes before text is printed.
     *
     * <p>Pasted text may contain control characters; printing them raw would drive the terminal.
     * Every code point below {@code 0x20} and every one from {@code 0x7F} to {@code 0x9F} (DEL and
     * the C1 controls) becomes {@code \xNN} with two upper-case hexadecimal digits; all other code
     * points are kept.</p>
     *
     * @param text the text to make printable
     * @return the text with its control characters escaped
     */
    @Contract(pure = true)
    @NotNull
    private static String printable(@NotNull final String text) {
        final StringBuilder result = new StringBuilder(text.length());
        text.codePoints().forEach(codePoint -> {
            if (codePoint < 0x20 || (codePoint >= 0x7F && codePoint <= 0x9F)) {
                result.append(String.format("\\x%02X", codePoint));
            } else {
                result.appendCodePoint(codePoint);
            }
        });
        return result.toString();
    }

    /**
     * Writes one line of output, terminated by {@code "\r\n"} because raw mode disables the
     * translation of a bare line feed.
     *
     * @param channel the channel of the open terminal to write to
     * @param line    the text of the line, without a line terminator
     * @throws IOException if the channel is closed or the operating system reports a write error
     */
    @Blocking
    private static void print(@NotNull final RawByteChannel channel, @NotNull final String line) throws IOException {
        write(channel, line + "\r\n");
    }

    /**
     * Writes text to the terminal as UTF-8 in a single channel write, which returns only once every
     * byte has been handed to the operating system.
     *
     * @param channel the channel of the open terminal to write to
     * @param text    the text to write, including any control sequences, as it is
     * @throws IOException if the channel is closed or the operating system reports a write error
     */
    @Blocking
    private static void write(@NotNull final RawByteChannel channel, @NotNull final String text) throws IOException {
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        channel.write(bytes, 0, bytes.length);
    }
}
