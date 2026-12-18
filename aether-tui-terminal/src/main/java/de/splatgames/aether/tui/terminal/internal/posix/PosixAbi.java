package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.ValueLayout;

/**
 * Every platform fact the shared POSIX terminal code depends on: struct layouts, flag bits,
 * request numbers and error numbers.
 *
 * <p>POSIX standardizes the names of the terminal functions and constants but not their binary
 * values or struct layouts; C libraries differ in flag width, flag values, the size of the
 * control-character array, the {@code TIOCGWINSZ} request number, the width of {@code nfds_t} and
 * the error numbers. {@link LibC}, {@link PosixTerminalProvider}, {@link PosixRawModeHandle} and
 * {@link PosixRawByteChannel} are written once against this interface; each C library contributes
 * one implementation holding its values: {@link LinuxTermios} for glibc on Linux and
 * {@link DarwinTermios} for the Darwin C library on macOS. The hierarchy is sealed because an
 * implementation is a statement about a real ABI, not an extension point.</p>
 *
 * <h2>Fact Categories</h2>
 * <ul>
 *   <li>{@code struct termios} - {@link #termiosLayout()}, {@link #makeRaw(MemorySegment)},
 *       {@link #isRaw(MemorySegment)}, {@link #tcsaNow()};</li>
 *   <li>{@code struct winsize} - {@link #winsizeLayout()}, {@link #tiocgwinsz()},
 *       {@link #readWinsize(MemorySegment)};</li>
 *   <li>{@code struct pollfd} - {@link #pollfdLayout()}, {@link #setPollFd(MemorySegment, int, int)},
 *       {@link #readRevents(MemorySegment)}, {@link #nfdsLayout()} and the event bits
 *       {@link #pollIn()}, {@link #pollOut()}, {@link #pollErr()}, {@link #pollHup()},
 *       {@link #pollNval()};</li>
 *   <li>error numbers - {@link #eintr()}, {@link #eagain()}.</li>
 * </ul>
 *
 * <p>Methods that take a segment accept heap and native segments. They reject {@code null} with a
 * {@link NullPointerException} and a segment smaller than the corresponding layout with an
 * {@link IllegalArgumentException}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Implementations are stateless and thread-safe.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * PosixAbi abi = LinuxTermios.INSTANCE;
 * try (Arena arena = Arena.ofConfined()) {
 *     MemorySegment pollfd = arena.allocate(abi.pollfdLayout());
 *     abi.setPollFd(pollfd, 0, abi.pollIn());
 *     // ... poll ...
 *     boolean readable = (abi.readRevents(pollfd) & abi.pollIn()) != 0;
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see LinuxTermios
 * @see DarwinTermios
 * @since 0.1.0
 */
@ApiStatus.Internal
public sealed interface PosixAbi permits LinuxTermios, DarwinTermios {

    /**
     * Returns the layout of {@code struct termios}.
     *
     * @return the layout, including any padding the C compiler inserts
     */
    @Contract(pure = true)
    @NotNull
    StructLayout termiosLayout();

    /**
     * Applies the C library's {@code cfmakeraw} transformation to a {@code struct termios} in
     * place, leaving every byte that {@code cfmakeraw} leaves untouched unchanged.
     *
     * <p>The transformation is computed in Java without calling {@code cfmakeraw}, so it works on
     * heap segments as well as on native ones.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * MemorySegment termios = MemorySegment.ofArray(new byte[(int) abi.termiosLayout().byteSize()]);
     * abi.makeRaw(termios);
     * assert abi.isRaw(termios);
     * }</pre>
     *
     * @param termios the struct to modify; must not be {@code null}
     * @throws NullPointerException     if {@code termios} is {@code null}
     * @throws IllegalArgumentException if {@code termios} is smaller than {@link #termiosLayout()}
     */
    void makeRaw(@NotNull final MemorySegment termios);

    /**
     * Tells whether a {@code struct termios} has every setting {@link #makeRaw} establishes.
     *
     * @param termios the struct to inspect; must not be {@code null}
     * @return {@code true} if all raw-mode flags and control characters are in effect
     * @throws NullPointerException     if {@code termios} is {@code null}
     * @throws IllegalArgumentException if {@code termios} is smaller than {@link #termiosLayout()}
     */
    @Contract(pure = true)
    boolean isRaw(@NotNull final MemorySegment termios);

    /**
     * Returns the value of {@code TCSANOW} for {@code tcsetattr}.
     *
     * @return the optional-actions value that applies a change immediately
     */
    @Contract(pure = true)
    int tcsaNow();

    /**
     * Returns the {@code ioctl} request number {@code TIOCGWINSZ}.
     *
     * @return the request number, as the C {@code unsigned long} it is passed as
     */
    @Contract(pure = true)
    long tiocgwinsz();

    /**
     * Returns the layout of {@code struct winsize}.
     *
     * @return the layout
     */
    @Contract(pure = true)
    @NotNull
    StructLayout winsizeLayout();

    /**
     * Reads the row and column counts from a {@code struct winsize}, treating them as unsigned.
     *
     * @param winsize the struct filled by {@code ioctl(TIOCGWINSZ)}; must not be {@code null}
     * @return the size it describes
     * @throws NullPointerException     if {@code winsize} is {@code null}
     * @throws IllegalArgumentException if {@code winsize} is smaller than {@link #winsizeLayout()}
     */
    @Contract(pure = true)
    @NotNull
    TerminalSize readWinsize(@NotNull final MemorySegment winsize);

    /**
     * Returns the layout of {@code struct pollfd}.
     *
     * @return the layout
     */
    @Contract(pure = true)
    @NotNull
    StructLayout pollfdLayout();

    /**
     * Fills a {@code struct pollfd} with a file descriptor and requested events and zeroes its
     * returned events.
     *
     * @param pollfd the struct to fill; must not be {@code null}
     * @param fd     the file descriptor to wait on
     * @param events the requested event bits, an unsigned 16-bit value
     * @throws NullPointerException     if {@code pollfd} is {@code null}
     * @throws IllegalArgumentException if {@code pollfd} is smaller than {@link #pollfdLayout()} or
     *                                  {@code events} is outside {@code 0..0xFFFF}
     */
    void setPollFd(@NotNull final MemorySegment pollfd, final int fd, @Range(from = 0, to = 0xFFFF) final int events);

    /**
     * Reads the returned events of a {@code struct pollfd} as an unsigned 16-bit value.
     *
     * @param pollfd the struct after {@code poll} returned; must not be {@code null}
     * @return the returned event bits, in {@code 0..0xFFFF}
     * @throws NullPointerException     if {@code pollfd} is {@code null}
     * @throws IllegalArgumentException if {@code pollfd} is smaller than {@link #pollfdLayout()}
     */
    @Contract(pure = true)
    @Range(from = 0, to = 0xFFFF)
    int readRevents(@NotNull final MemorySegment pollfd);

    /**
     * Returns the {@code POLLIN} event bit.
     *
     * @return the bit value
     */
    @Contract(pure = true)
    int pollIn();

    /**
     * Returns the {@code POLLOUT} event bit.
     *
     * @return the bit value
     */
    @Contract(pure = true)
    int pollOut();

    /**
     * Returns the {@code POLLERR} event bit.
     *
     * @return the bit value
     */
    @Contract(pure = true)
    int pollErr();

    /**
     * Returns the {@code POLLHUP} event bit.
     *
     * @return the bit value
     */
    @Contract(pure = true)
    int pollHup();

    /**
     * Returns the {@code POLLNVAL} event bit.
     *
     * @return the bit value
     */
    @Contract(pure = true)
    int pollNval();

    /**
     * Returns the value layout of the C type {@code nfds_t}.
     *
     * @return the layout of the second {@code poll} parameter
     */
    @Contract(pure = true)
    @NotNull
    ValueLayout nfdsLayout();

    /**
     * Returns the error number {@code EINTR}.
     *
     * @return the error number of an interrupted call
     */
    @Contract(pure = true)
    int eintr();

    /**
     * Returns the error number {@code EAGAIN}.
     *
     * @return the error number of a call that would block on a non-blocking descriptor
     */
    @Contract(pure = true)
    int eagain();
}
