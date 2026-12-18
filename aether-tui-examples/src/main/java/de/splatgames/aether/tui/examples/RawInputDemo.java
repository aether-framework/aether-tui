package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Shows the raw bytes every key press produces, and reports terminal resizes.
 *
 * <p>The demo opens the terminal, prints its size and assumed color depth, switches to raw mode
 * and then echoes every chunk of input as hexadecimal bytes. Arrow keys, function keys and
 * non-ASCII characters show up as the multi-byte sequences the terminal actually sends; Ctrl+C
 * shows up as {@code 03} and ends the demo, because in raw mode it is a byte rather than a
 * signal. While it waits for input, the demo polls the terminal size and prints every change.</p>
 *
 * <p>Press {@code q} or Ctrl+C to quit. Raw mode is left again when the demo ends, also if it
 * fails.</p>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * java --enable-native-access=ALL-UNNAMED \
 *      -cp aether-tui-terminal/target/classes:aether-tui-examples/target/classes \
 *      de.splatgames.aether.tui.examples.RawInputDemo
 * }</pre>
 *
 * <h2>Output</h2>
 * <p>Raw mode disables output post-processing, so every line ends in {@code "\r\n"}; a bare
 * {@code "\n"} would move down without returning to the first column.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The class holds no state of its own. {@link #main(String[])} is meant to run once, on the
 * thread that owns the terminal; two runs at the same time would compete for the same input.</p>
 *
 * @author Erik Pförtner
 * @see Terminal
 * @see RawModeHandle
 * @see RawByteChannel
 * @since 0.1.0
 */
public final class RawInputDemo {

    /**
     * The byte Ctrl+C produces in raw mode, where it no longer raises a signal and therefore has to
     * be recognized as input to end the demo.
     */
    private static final byte CTRL_C = 0x03;

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private RawInputDemo() {
    }

    /**
     * Runs the demo until {@code q}, Ctrl+C or end of input.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * RawInputDemo.main(new String[0]);
     * }</pre>
     *
     * <p>The call blocks the calling thread for the whole session: every read waits up to 100
     * milliseconds for input before the terminal size is polled again.</p>
     *
     * @param args the command-line arguments; ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final HexFormat hex = HexFormat.ofDelimiter(" ");
        try (Terminal terminal = Terminal.open()) {
            final RawByteChannel channel = terminal.channel();
            TerminalSize lastSize = terminal.size();
            print(channel, "size: " + lastSize.columns() + " columns x " + lastSize.rows() + " rows");
            print(channel, "color depth: " + terminal.capabilities().colorDepth());
            print(channel, "press keys to see their bytes; q or Ctrl+C quits");

            try (RawModeHandle raw = terminal.enterRawMode()) {
                final byte[] buffer = new byte[256];
                while (true) {
                    final int n = channel.read(buffer, 0, buffer.length, Duration.ofMillis(100));
                    if (n < 0) {
                        break;
                    }
                    if (n > 0) {
                        print(channel, hex.formatHex(buffer, 0, n));
                        if (containsQuitKey(buffer, n)) {
                            break;
                        }
                    }
                    final TerminalSize size = terminal.size();
                    if (!size.equals(lastSize)) {
                        lastSize = size;
                        print(channel, "resized: " + size.columns() + " columns x " + size.rows() + " rows");
                    }
                }
            }
        }
    }

    /**
     * Tells whether one chunk of input holds a byte that ends the demo.
     *
     * <p>The check looks at single bytes rather than decoded keys, so a {@code q} anywhere in the
     * chunk counts, also inside a pasted text or an Alt+q sequence; for a byte viewer that is
     * good enough and keeps the demo free of the input decoder.</p>
     *
     * @param buffer the array holding the chunk read from the terminal
     * @param length the number of bytes of the chunk, counted from index 0; at most
     *               {@code buffer.length}
     * @return {@code true} if one of the first {@code length} bytes is {@code q} or Ctrl+C
     */
    @Contract(pure = true)
    private static boolean containsQuitKey(@NotNull final byte[] buffer,
                                           @Range(from = 0, to = Integer.MAX_VALUE) final int length) {
        for (int i = 0; i < length; i++) {
            if (buffer[i] == 'q' || buffer[i] == CTRL_C) {
                return true;
            }
        }
        return false;
    }

    /**
     * Writes one line of output, terminated by {@code "\r\n"} because raw mode disables the
     * translation of a bare line feed.
     *
     * @param channel the channel of the open terminal to write to
     * @param line    the text of the line, without a line terminator; encoded as UTF-8
     * @throws IOException if the channel is closed or the operating system reports a write error
     */
    @Blocking
    private static void print(@NotNull final RawByteChannel channel, @NotNull final String line) throws IOException {
        final byte[] bytes = (line + "\r\n").getBytes(StandardCharsets.UTF_8);
        channel.write(bytes, 0, bytes.length);
    }
}
