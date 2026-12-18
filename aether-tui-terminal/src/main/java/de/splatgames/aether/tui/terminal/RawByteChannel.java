package de.splatgames.aether.tui.terminal;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.io.IOException;
import java.time.Duration;

/**
 * Unbuffered byte input from and output to a terminal, with timeout-bounded reads.
 *
 * <p>The channel is the lowest layer of terminal I/O. {@link #read(byte[], int, int, Duration)}
 * returns exactly the bytes the terminal delivered, without decoding: a multi-byte sequence such
 * as an escape sequence or a UTF-8 character may be split across calls, and callers accumulate
 * bytes themselves. {@link #write(byte[], int, int)} hands bytes to the operating system without
 * buffering them in Java.</p>
 *
 * <h2>Lifetime</h2>
 * <p>A channel is not {@link AutoCloseable}: it belongs to the {@link Terminal} it came from and
 * is closed by {@link Terminal#close()}. After that, {@code read} returns {@code -1} and
 * {@code write} throws {@link java.nio.channels.ClosedChannelException}.</p>
 *
 * <h2>Read Results - Quick Reference</h2>
 * <ul>
 *   <li>{@code n > 0} - {@code n} bytes were stored;</li>
 *   <li>{@code 0} - nothing arrived within the timeout, the wait ended early, or
 *       {@code length} was zero; call again;</li>
 *   <li>{@code -1} - end of input (the terminal hung up) or the channel is closed; stop
 *       reading.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>At most one thread may read at a time and at most one thread may write at a time. One reader
 * and one writer may run concurrently. A read in progress is not interruptible: it observes
 * {@link Terminal#close()} when its wait ends, that is after at most the given timeout. A waiting
 * read occupies its operating-system thread (for a virtual thread, its carrier thread).</p>
 *
 * <h2>Output and System.out</h2>
 * <p>Output written here bypasses {@link System#out}. Mixing both streams interleaves their bytes
 * unpredictably, because {@code System.out} buffers independently.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = Terminal.open();
 *      RawModeHandle raw = terminal.enterRawMode()) {
 *     RawByteChannel channel = terminal.channel();
 *     byte[] buffer = new byte[256];
 *     while (true) {
 *         int n = channel.read(buffer, 0, buffer.length, Duration.ofMillis(50));
 *         if (n < 0 || (n > 0 && buffer[0] == 'q')) {
 *             break;
 *         }
 *         if (n > 0) {
 *             channel.write(buffer, 0, n);
 *         }
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Terminal#channel()
 * @since 0.1.0
 */
public interface RawByteChannel {

    /**
     * Reads the bytes that are available, waiting at most {@code timeout} for the first one.
     *
     * <p>The arguments are checked first, in this order: {@code buffer} and {@code timeout} for
     * {@code null}, the range {@code offset}/{@code length} against {@code buffer.length}, then
     * {@code timeout} for a negative value. Afterwards:</p>
     * <ol>
     *   <li>if the channel is closed, {@code -1} is returned;</li>
     *   <li>if {@code length} is zero, {@code 0} is returned without contacting the operating
     *       system;</li>
     *   <li>otherwise the call waits up to {@code timeout} for input ({@link Duration#ZERO} checks
     *       without waiting) and stores what is available at {@code buffer[offset]}, never more
     *       than {@code min(length, 65536)} bytes. It does not wait for more bytes once some have
     *       arrived.</li>
     * </ol>
     * <p>The wait may end early, for example when a signal is delivered to the process; the call
     * then returns {@code 0} and callers simply loop. Bytes of {@code buffer} outside the returned
     * range are left untouched. In raw mode every byte is available as soon as it is typed, on
     * every platform. Outside raw mode, what is available is defined by the platform: a POSIX
     * terminal's line discipline makes only complete lines available, while a Windows console
     * delivers the characters of key presses as they arrive, without line editing. Code that
     * reads input interactively enters raw mode first.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * byte[] buffer = new byte[1024];
     * int n = channel.read(buffer, 0, buffer.length, Duration.ofMillis(100));
     * if (n > 0) {
     *     int firstByte = buffer[0] & 0xFF;   // bytes are signed in Java
     * }
     * }</pre>
     *
     * <p><b>Performance:</b> no Java-side buffering; each call performs at most one wait and one
     * read on the operating system.</p>
     *
     * @param buffer  the array that receives the bytes; must not be {@code null}
     * @param offset  the index in {@code buffer} at which the first byte is stored
     * @param length  the maximum number of bytes to store
     * @param timeout the longest time to wait for the first byte; must not be {@code null} or
     *                negative; durations beyond about 24 days are treated as about 24 days
     * @return the number of bytes stored (at least 1), {@code 0} if nothing was read, or
     *         {@code -1} at end of input or when the channel is closed
     * @throws NullPointerException      if {@code buffer} or {@code timeout} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     * @throws IllegalArgumentException  if {@code timeout} is negative
     * @throws IOException               if the operating system reports any other error
     */
    @Blocking
    @Range(from = -1, to = 65536)
    int read(@NotNull final byte[] buffer,
                                          @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                                          @Range(from = 0, to = Integer.MAX_VALUE) final int length,
                                          @NotNull final Duration timeout) throws IOException;

    /**
     * Writes all bytes of a range to the terminal, in order.
     *
     * <p>The arguments are checked first ({@code buffer} for {@code null}, then the range). A
     * closed channel throws {@link java.nio.channels.ClosedChannelException}; a zero
     * {@code length} returns immediately. Otherwise the call blocks until the operating system has
     * accepted every byte: partial writes are continued and a temporarily full terminal is waited
     * for. When the call returns, the bytes are with the operating system; nothing is buffered in
     * Java, so there is no flush.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * byte[] line = "ready\r\n".getBytes(StandardCharsets.UTF_8);
     * channel.write(line, 0, line.length);
     * }</pre>
     *
     * <p><b>Performance:</b> the range is copied once to native memory per call; batch output into
     * one call rather than writing byte by byte.</p>
     *
     * @param buffer the array holding the bytes; must not be {@code null}
     * @param offset the index of the first byte to write
     * @param length the number of bytes to write
     * @throws NullPointerException                     if {@code buffer} is {@code null}
     * @throws IndexOutOfBoundsException                if {@code offset} or {@code length} is
     *                                                  negative or
     *                                                  {@code offset + length > buffer.length}
     * @throws java.nio.channels.ClosedChannelException if the channel is closed
     * @throws IOException                              if the operating system reports an error,
     *                                                  for example after the terminal hung up
     */
    @Blocking
    void write(@NotNull final byte[] buffer,
               @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
               @Range(from = 0, to = Integer.MAX_VALUE) final int length) throws IOException;
}
