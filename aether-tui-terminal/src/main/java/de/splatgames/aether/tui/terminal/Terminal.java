package de.splatgames.aether.tui.terminal;

import de.splatgames.aether.tui.terminal.internal.TerminalProviders;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * The terminal the application runs in: its size, its capabilities, raw input mode and byte I/O.
 *
 * <p>{@link #open()} returns the system terminal, backed by the process's standard input and
 * standard output, both of which must be terminals. The returned object is a thin layer over the
 * operating system: it does not buffer, decode or interpret anything. Higher layers of Aether TUI
 * build rendering and input decoding on top of it.</p>
 *
 * <p>This is an interface so that other platform backends and test doubles can implement it. The
 * contract below is the contract every implementation honors.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #size()} - the current window size, queried on every call;</li>
 *   <li>{@link #capabilities()} - color support, determined once at {@link #open()};</li>
 *   <li>{@link #enterRawMode()} - switch input to raw mode, returning a {@link RawModeHandle}
 *       that restores it;</li>
 *   <li>{@link #channel()} - read and write raw bytes;</li>
 *   <li>{@link #close()} - restore everything this terminal changed.</li>
 * </ul>
 *
 * <h2>Native Access</h2>
 * <p>The system terminal is reached through the Foreign Function &amp; Memory API. Launch the
 * application with {@code --enable-native-access=ALL-UNNAMED}, or put
 * {@code Enable-Native-Access: ALL-UNNAMED} into the manifest of an executable JAR. Without the
 * flag the JVM prints a warning; with {@code --illegal-native-access=deny} the call fails with
 * {@link IllegalCallerException}.</p>
 *
 * <h2>Resize Detection</h2>
 * <p>A terminal does not push resize notifications through this interface. Poll {@link #size()}
 * periodically and compare with the previous value.</p>
 *
 * <h2>Lifecycle and State Restoration</h2>
 * <p>{@link #open()} does not change the input mode. Backends may change terminal state needed for
 * output; {@link #close()} restores everything this terminal changed. Use try-with-resources so
 * the terminal is left as it was found even when the application fails.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods may be called from any thread. {@link #enterRawMode()}, {@link #close()} and
 * {@link RawModeHandle#close()} are serialized against each other. The channel has its own
 * threading rules, described in {@link RawByteChannel}.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = Terminal.open()) {
 *     TerminalSize size = terminal.size();
 *     RawByteChannel channel = terminal.channel();
 *     byte[] greeting = ("size " + size.columns() + "x" + size.rows() + "\r\n")
 *             .getBytes(StandardCharsets.UTF_8);
 *     channel.write(greeting, 0, greeting.length);
 *
 *     try (RawModeHandle raw = terminal.enterRawMode()) {
 *         byte[] buffer = new byte[64];
 *         int n;
 *         while ((n = channel.read(buffer, 0, buffer.length, Duration.ofMillis(100))) >= 0) {
 *             if (n > 0 && buffer[0] == 0x03) {   // Ctrl+C arrives as a byte in raw mode
 *                 break;
 *             }
 *             if (!terminal.size().equals(size)) {
 *                 size = terminal.size();
 *             }
 *         }
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see RawModeHandle
 * @see RawByteChannel
 * @see TerminalSize
 * @see TerminalCapabilities
 * @since 0.1.0
 */
public interface Terminal extends AutoCloseable {

    /**
     * Opens the terminal attached to the process's standard input and standard output.
     *
     * <p>The platform is chosen from the {@code os.name} and {@code os.arch} system properties.
     * Opening does not change the input mode. Capabilities are determined from
     * {@link System#getenv()} at this moment.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (Terminal terminal = Terminal.open()) {
     *     System.out.println(terminal.capabilities().colorDepth());
     * } catch (IOException notATerminal) {
     *     System.err.println("run me in a terminal: " + notATerminal.getMessage());
     * }
     * }</pre>
     *
     * @return a new, open terminal; never {@code null}
     * @throws IOException                   if standard input or standard output is not a
     *                                       terminal, for example when output is piped; the
     *                                       message names the file descriptor and the error number
     * @throws UnsupportedOperationException if the operating system or processor architecture is
     *                                       not supported; the message contains {@code os.name}
     *                                       and {@code os.arch}
     * @throws IllegalCallerException        if native access is denied to the application
     */
    @Contract("-> new")
    @NotNull
    static Terminal open() throws IOException {
        return TerminalProviders.openSystemTerminal();
    }

    /**
     * Returns the current size of the terminal window.
     *
     * <p>The size is queried from the operating system on every call; nothing is cached, so this
     * method is suitable for polling. A terminal that has not been sized reports zero dimensions,
     * which are returned as they are rather than treated as an error.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TerminalSize last = terminal.size();
     * // ... later, on every tick
     * TerminalSize now = terminal.size();
     * if (!now.equals(last)) {
     *     last = now;   // re-layout
     * }
     * }</pre>
     *
     * <p><b>Performance:</b> one system call per invocation.</p>
     *
     * @return the current size; never {@code null}
     * @throws IllegalStateException if this terminal is closed
     * @throws IOException           if the operating system cannot report the size, for example
     *                               after the terminal hung up
     */
    @NotNull
    TerminalSize size() throws IOException;

    /**
     * Returns the capabilities determined when this terminal was opened.
     *
     * <p>The value is a snapshot; later changes to the environment are not reflected. This method
     * also works after {@link #close()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (terminal.capabilities().colorDepth() == ColorDepth.NONE) {
     *     // render without color
     * }
     * }</pre>
     *
     * @return the capability snapshot; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    TerminalCapabilities capabilities();

    /**
     * Switches terminal input to raw mode.
     *
     * <p>In raw mode every byte is delivered as soon as it is typed, input is not echoed, no line
     * editing takes place, control keys arrive as bytes (Ctrl+C as {@code 0x03}, so the JVM
     * receives no interrupt signal) and output is not post-processed: a line feed no longer
     * returns the cursor to the start of the line, so write {@code "\r\n"}.</p>
     *
     * <p>The mode in effect before the call is captured and restored by
     * {@link RawModeHandle#close()}, by {@link #close()}, or at JVM shutdown. Only one handle per
     * terminal may be open at a time. If switching fails, the terminal is put back into the mode
     * it had before the call; if that also fails, the restore failure is attached to the thrown
     * exception as a {@linkplain Throwable#getSuppressed() suppressed} exception.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (RawModeHandle raw = terminal.enterRawMode()) {
     *     // read key presses byte by byte
     * }
     * }</pre>
     *
     * @return the handle that restores the previous input mode; never {@code null}
     * @throws IllegalStateException if this terminal is closed, or if a handle obtained from this
     *                               terminal is still open
     * @throws IOException           if the input mode cannot be read, set or verified
     */
    @NotNull
    RawModeHandle enterRawMode() throws IOException;

    /**
     * Returns the byte channel of this terminal.
     *
     * <p>Every call returns the same instance, also after {@link #close()}; a closed terminal's
     * channel reports end of input on read and rejects writes.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * byte[] bytes = "hello\r\n".getBytes(StandardCharsets.UTF_8);
     * terminal.channel().write(bytes, 0, bytes.length);
     * }</pre>
     *
     * @return the channel; never {@code null}
     * @see RawByteChannel
     */
    @Contract(pure = true)
    @NotNull
    RawByteChannel channel();

    /**
     * Closes this terminal and restores everything it changed.
     *
     * <p>If a {@link RawModeHandle} is open, the action set with
     * {@link RawModeHandle#beforeTerminalClose(Runnable)} runs first, while the channel still
     * accepts writes. Then the channel is closed and the open handle is closed, restoring the
     * previous input mode. The channel is closed even if the action or restoring fails. A read
     * waiting on the channel returns {@code -1} when its wait ends; bytes that arrived meanwhile
     * stay unread. The process's standard input and standard output themselves stay open. Calling
     * this method again has no effect.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Terminal terminal = Terminal.open();
     * try {
     *     // work
     * } finally {
     *     terminal.close();
     * }
     * }</pre>
     *
     * @throws java.io.UncheckedIOException if restoring the input mode fails; the terminal is
     *                                      closed regardless
     * @throws RuntimeException             if the action set with
     *                                      {@link RawModeHandle#beforeTerminalClose(Runnable)}
     *                                      throws it; the terminal is closed regardless
     */
    @Override
    void close();
}
