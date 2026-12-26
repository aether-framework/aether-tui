package de.splatgames.aether.tui.terminal;

import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Proof that a terminal is in raw input mode, and the means to leave it again.
 *
 * <p>{@link Terminal#enterRawMode()} captures the terminal's input mode, switches to raw mode and
 * returns a handle. Closing the handle puts back exactly the mode that was captured. While a
 * handle is open, the terminal delivers every key press immediately as bytes: no line editing, no
 * echo, and control keys such as Ctrl+C ({@code 0x03}) and Ctrl+Z ({@code 0x1A}) arrive as bytes
 * instead of signals.</p>
 *
 * <h2>Restore Guarantee</h2>
 * <ul>
 *   <li>{@link #close()} restores the captured mode the first time it is called; later calls do
 *       nothing.</li>
 *   <li>{@link Terminal#close()} closes a handle that is still open, after running the action
 *       set with {@link #beforeTerminalClose(Runnable)}.</li>
 *   <li>A handle that is never closed is restored when the JVM shuts down normally, including
 *       {@link System#exit(int)} and termination by {@code SIGTERM}. A JVM that is killed
 *       ({@code SIGKILL}) or crashes cannot restore anything.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>{@link #close()} may be called from any thread, including a shutdown hook, and concurrently
 * with itself; the mode is restored exactly once.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = Terminal.open();
 *      RawModeHandle raw = terminal.enterRawMode()) {
 *     byte[] buffer = new byte[16];
 *     int n;
 *     do {
 *         n = terminal.channel().read(buffer, 0, buffer.length, Duration.ofMillis(100));
 *     } while (n == 0);
 * }   // raw mode is left here, even if read threw
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Terminal#enterRawMode()
 * @since 0.1.0
 */
public interface RawModeHandle extends AutoCloseable {

    /**
     * Sets an action that {@link Terminal#close()} runs while this handle is still open, before it
     * closes the channel and restores the input mode.
     *
     * <p>Output modes that the owner of the handle switched on, such as the alternate screen or
     * mouse reporting, can only be reset while the channel accepts writes. The action is the place
     * to do that when another thread closes the terminal in the middle of the work: it runs on the
     * thread that calls {@code Terminal.close()}, at most once, and the channel is still open while
     * it runs. Closing the handle itself and the restore at JVM shutdown do not run it. A later
     * call replaces the action; a call after the handle was closed has no effect.</p>
     *
     * <p>A {@link RuntimeException} or {@link Error} thrown by the action does not stop the close:
     * the terminal is closed and the input mode restored regardless, and the exception is then
     * thrown from {@code Terminal.close()}, with a failure of the restore attached as
     * suppressed.</p>
     *
     * <p>The terminals of this library run the action. The default implementation only checks
     * the argument and ignores it, so that a {@link Terminal} written before this method existed
     * keeps working; the action then never runs.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * RawModeHandle raw = terminal.enterRawMode();
     * byte[] leave = "\u001B[?1049l".getBytes(StandardCharsets.US_ASCII);
     * raw.beforeTerminalClose(() -> {
     *     try {
     *         terminal.channel().write(leave, 0, leave.length);
     *     } catch (IOException e) {
     *         throw new UncheckedIOException(e);
     *     }
     * });
     * }</pre>
     *
     * @param action the action to run; must not be {@code null}
     * @throws NullPointerException if {@code action} is {@code null}
     * @since 0.1.1
     */
    default void beforeTerminalClose(@NotNull final Runnable action) {
        Objects.requireNonNull(action, "action");
    }

    /**
     * Restores the input mode the terminal had when raw mode was entered.
     *
     * <p>The first call restores the mode; every later call returns immediately without touching
     * the terminal. If restoring fails, the handle still counts as closed, so retrying is a no-op
     * and the owning terminal accepts a new {@link Terminal#enterRawMode()} call.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * RawModeHandle raw = terminal.enterRawMode();
     * try {
     *     // interactive work
     * } finally {
     *     raw.close();
     * }
     * }</pre>
     *
     * <p><b>Thread safety:</b> safe to call from any thread and concurrently with itself.</p>
     *
     * @throws java.io.UncheckedIOException if the operating system rejects the restore, for
     *                                      example because the terminal was hung up; its cause is
     *                                      an {@link java.io.IOException} naming the failed call
     *                                      and the error number
     */
    @Override
    void close();
}
