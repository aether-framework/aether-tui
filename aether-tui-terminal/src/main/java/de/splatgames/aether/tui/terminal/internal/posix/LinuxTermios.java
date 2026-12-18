package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.ValueLayout;
import java.util.Objects;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * The terminal ABI of glibc on Linux x86_64 and aarch64.
 *
 * <p>Every constant was measured with a C program compiled against the glibc 2.36 headers on
 * x86_64 ({@code offsetof}, {@code sizeof} and the macro values). aarch64 has no architecture
 * override of the termios, ioctl, poll or errno headers in either glibc or the kernel UAPI and
 * therefore uses the same generic definitions.</p>
 *
 * <p>The struct layouts are declared both as {@link MemoryLayout}s (for allocation and for the
 * downcall descriptors) and as offset constants (for field access). Fields are read and written
 * with the unaligned value layouts at those offsets so that the same code works on heap segments,
 * whose alignment is one byte. A static self-check compares the two descriptions and fails class
 * initialization if they disagree.</p>
 *
 * <p>The raw-mode masks reproduce glibc {@code cfmakeraw} exactly, measured by applying the real
 * {@code cfmakeraw} to a struct filled with all-zero and all-one bytes: it clears
 * {@code IGNBRK|BRKINT|PARMRK|ISTRIP|INLCR|IGNCR|ICRNL|IXON}, {@code OPOST},
 * {@code CSIZE|PARENB} (then sets {@code CS8}) and {@code ECHO|ECHONL|ICANON|ISIG|IEXTEN}, sets
 * {@code VMIN} to 1 and {@code VTIME} to 0, and touches no other byte.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless and thread-safe; use {@link #INSTANCE}.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * PosixAbi abi = LinuxTermios.INSTANCE;
 * byte[] bytes = new byte[(int) abi.termiosLayout().byteSize()];
 * MemorySegment termios = MemorySegment.ofArray(bytes);
 * abi.makeRaw(termios);
 * boolean raw = abi.isRaw(termios);   // true
 * }</pre>
 *
 * @author Erik Pförtner
 * @see PosixAbi
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class LinuxTermios implements PosixAbi {

    /**
     * The only instance.
     */
    @NotNull
    public static final LinuxTermios INSTANCE = new LinuxTermios();

    /** {@code sizeof(struct termios)}; measured against glibc 2.36 headers (x86_64). */
    static final int TERMIOS_SIZE = 60;
    /** {@code offsetof(struct termios, c_iflag)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_IFLAG = 0;
    /** {@code offsetof(struct termios, c_oflag)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_OFLAG = 4;
    /** {@code offsetof(struct termios, c_cflag)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_CFLAG = 8;
    /** {@code offsetof(struct termios, c_lflag)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_LFLAG = 12;
    /** {@code offsetof(struct termios, c_line)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_LINE = 16;
    /** {@code offsetof(struct termios, c_cc)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_CC = 17;
    /** {@code NCCS}; measured against glibc 2.36 headers (x86_64). */
    static final int NCCS = 32;
    /**
     * {@code offsetof(struct termios, c_ispeed)}, after 3 padding bytes; measured against glibc 2.36
     * headers (x86_64).
     */
    static final int OFFSET_ISPEED = 52;
    /** {@code offsetof(struct termios, c_ospeed)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_OSPEED = 56;
    /** {@code VTIME} index into {@code c_cc}; measured against glibc 2.36 headers (x86_64). */
    static final int VTIME = 5;
    /** {@code VMIN} index into {@code c_cc}; measured against glibc 2.36 headers (x86_64). */
    static final int VMIN = 6;

    /**
     * {@code IGNBRK|BRKINT|PARMRK|ISTRIP|INLCR|IGNCR|ICRNL|IXON}; measured against glibc 2.36 headers
     * (x86_64) and real {@code cfmakeraw}.
     */
    static final int IFLAG_RAW_CLEAR = 0x5EB;
    /** {@code OPOST}; measured against glibc 2.36 headers (x86_64) and real {@code cfmakeraw}. */
    static final int OFLAG_RAW_CLEAR = 0x1;
    /**
     * {@code CSIZE|PARENB}; measured against glibc 2.36 headers (x86_64) and real {@code cfmakeraw}.
     */
    static final int CFLAG_RAW_CLEAR = 0x130;
    /** {@code CS8}; measured against glibc 2.36 headers (x86_64) and real {@code cfmakeraw}. */
    static final int CFLAG_RAW_SET = 0x30;
    /**
     * {@code ECHO|ECHONL|ICANON|ISIG|IEXTEN}; measured against glibc 2.36 headers (x86_64) and real
     * {@code cfmakeraw}.
     */
    static final int LFLAG_RAW_CLEAR = 0x804B;
    /** {@code TCSANOW}; measured against glibc 2.36 headers (x86_64). */
    static final int TCSANOW = 0;

    /** {@code TIOCGWINSZ}; measured against glibc 2.36 headers (x86_64). */
    static final long TIOCGWINSZ = 0x5413L;
    /** {@code sizeof(struct winsize)}; measured against glibc 2.36 headers (x86_64). */
    static final int WINSIZE_SIZE = 8;
    /** {@code offsetof(struct winsize, ws_row)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_WS_ROW = 0;
    /** {@code offsetof(struct winsize, ws_col)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_WS_COL = 2;

    /** {@code sizeof(struct pollfd)}; measured against glibc 2.36 headers (x86_64). */
    static final int POLLFD_SIZE = 8;
    /** {@code offsetof(struct pollfd, fd)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_POLL_FD = 0;
    /** {@code offsetof(struct pollfd, events)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_POLL_EVENTS = 4;
    /** {@code offsetof(struct pollfd, revents)}; measured against glibc 2.36 headers (x86_64). */
    static final int OFFSET_POLL_REVENTS = 6;
    /** {@code POLLIN}; measured against glibc 2.36 headers (x86_64). */
    static final int POLLIN = 0x1;
    /** {@code POLLOUT}; measured against glibc 2.36 headers (x86_64). */
    static final int POLLOUT = 0x4;
    /** {@code POLLERR}; measured against glibc 2.36 headers (x86_64). */
    static final int POLLERR = 0x8;
    /** {@code POLLHUP}; measured against glibc 2.36 headers (x86_64). */
    static final int POLLHUP = 0x10;
    /** {@code POLLNVAL}; measured against glibc 2.36 headers (x86_64). */
    static final int POLLNVAL = 0x20;

    /** {@code EINTR}; measured against glibc 2.36 headers (x86_64). */
    static final int EINTR = 4;
    /**
     * {@code EAGAIN} (equal to {@code EWOULDBLOCK}); measured against glibc 2.36 headers (x86_64).
     */
    static final int EAGAIN = 11;

    /**
     * The layout of {@code struct termios}: four {@code tcflag_t} flags, {@code c_line}, the
     * {@code NCCS} control characters, three padding bytes and the two speeds. The names match the
     * C members so that the static self-check can look the offsets up.
     */
    @NotNull
    private static final StructLayout TERMIOS_LAYOUT = MemoryLayout.structLayout(
            JAVA_INT.withName("c_iflag"),
            JAVA_INT.withName("c_oflag"),
            JAVA_INT.withName("c_cflag"),
            JAVA_INT.withName("c_lflag"),
            JAVA_BYTE.withName("c_line"),
            MemoryLayout.sequenceLayout(NCCS, JAVA_BYTE).withName("c_cc"),
            MemoryLayout.paddingLayout(3),
            JAVA_INT.withName("c_ispeed"),
            JAVA_INT.withName("c_ospeed"));

    /**
     * The layout of {@code struct winsize}: four {@code unsigned short} members, of which only
     * {@code ws_row} and {@code ws_col} are read.
     */
    @NotNull
    private static final StructLayout WINSIZE_LAYOUT = MemoryLayout.structLayout(
            JAVA_SHORT.withName("ws_row"),
            JAVA_SHORT.withName("ws_col"),
            JAVA_SHORT.withName("ws_xpixel"),
            JAVA_SHORT.withName("ws_ypixel"));

    /**
     * The layout of {@code struct pollfd}: the {@code int} descriptor followed by the two
     * {@code short} event masks.
     */
    @NotNull
    private static final StructLayout POLLFD_LAYOUT = MemoryLayout.structLayout(
            JAVA_INT.withName("fd"),
            JAVA_SHORT.withName("events"),
            JAVA_SHORT.withName("revents"));

    static {
        check("sizeof(struct termios)", TERMIOS_LAYOUT.byteSize(), TERMIOS_SIZE);
        check("c_iflag", offset(TERMIOS_LAYOUT, "c_iflag"), OFFSET_IFLAG);
        check("c_oflag", offset(TERMIOS_LAYOUT, "c_oflag"), OFFSET_OFLAG);
        check("c_cflag", offset(TERMIOS_LAYOUT, "c_cflag"), OFFSET_CFLAG);
        check("c_lflag", offset(TERMIOS_LAYOUT, "c_lflag"), OFFSET_LFLAG);
        check("c_line", offset(TERMIOS_LAYOUT, "c_line"), OFFSET_LINE);
        check("c_cc", offset(TERMIOS_LAYOUT, "c_cc"), OFFSET_CC);
        check("c_ispeed", offset(TERMIOS_LAYOUT, "c_ispeed"), OFFSET_ISPEED);
        check("c_ospeed", offset(TERMIOS_LAYOUT, "c_ospeed"), OFFSET_OSPEED);
        check("sizeof(struct winsize)", WINSIZE_LAYOUT.byteSize(), WINSIZE_SIZE);
        check("ws_row", offset(WINSIZE_LAYOUT, "ws_row"), OFFSET_WS_ROW);
        check("ws_col", offset(WINSIZE_LAYOUT, "ws_col"), OFFSET_WS_COL);
        check("sizeof(struct pollfd)", POLLFD_LAYOUT.byteSize(), POLLFD_SIZE);
        check("fd", offset(POLLFD_LAYOUT, "fd"), OFFSET_POLL_FD);
        check("events", offset(POLLFD_LAYOUT, "events"), OFFSET_POLL_EVENTS);
        check("revents", offset(POLLFD_LAYOUT, "revents"), OFFSET_POLL_REVENTS);
    }

    /**
     * Creates the only instance; the type is stateless, so {@link #INSTANCE} is all callers need.
     */
    private LinuxTermios() {
    }

    /**
     * Returns the byte offset of a named member of a struct layout, for the static self-check.
     *
     * @param layout the struct layout; must not be {@code null}
     * @param field  the member name as given to {@code withName}; must not be {@code null}
     * @return the member's offset in bytes from the start of the struct
     * @throws IllegalArgumentException if {@code layout} has no member called {@code field}
     */
    @Contract(pure = true)
    private static long offset(@NotNull final StructLayout layout, @NotNull final String field) {
        return layout.byteOffset(PathElement.groupElement(field));
    }

    /**
     * Fails class initialization if a layout disagrees with a measured value.
     *
     * <p>Throwing from the static initializer makes a transcription mistake in either description
     * surface on first use instead of silently corrupting a native struct.</p>
     *
     * @param what     the name of the checked size or member, for the message; must not be
     *                 {@code null}
     * @param actual   the value computed from the {@link MemoryLayout}
     * @param expected the measured value from the offset constants
     * @throws IllegalStateException if {@code actual} differs from {@code expected}
     */
    private static void check(@NotNull final String what, final long actual, final long expected) {
        if (actual != expected) {
            throw new IllegalStateException(
                    "layout of " + what + " is " + actual + " but the measured value is " + expected);
        }
    }

    /**
     * Checks that a segment argument is present and large enough for the struct it must hold.
     *
     * @param segment  the segment to check
     * @param name     the parameter name, which begins the message of either exception; must not
     *                 be {@code null}
     * @param required the minimum size in bytes
     * @throws NullPointerException     if {@code segment} is {@code null}
     * @throws IllegalArgumentException if {@code segment} is smaller than {@code required} bytes
     */
    private static void requireSize(@NotNull final MemorySegment segment, @NotNull final String name,
                                    final long required) {
        Objects.requireNonNull(segment, name);
        if (segment.byteSize() < required) {
            throw new IllegalArgumentException(
                    name + " must be at least " + required + " bytes: " + segment.byteSize());
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>glibc's layout is 60 bytes: the four flags at offsets 0 to 12, {@code c_line} at 16, the
     * 32 control characters from 17, three padding bytes and the two speeds at 52 and 56.</p>
     *
     * @return the same shared layout on every call
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public StructLayout termiosLayout() {
        return TERMIOS_LAYOUT;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Clears {@link #IFLAG_RAW_CLEAR}, {@link #OFLAG_RAW_CLEAR}, {@link #CFLAG_RAW_CLEAR} and
     * {@link #LFLAG_RAW_CLEAR}, sets {@link #CFLAG_RAW_SET}, and sets {@code VMIN} to 1 and
     * {@code VTIME} to 0. The flags are read and written unaligned, so heap segments work.</p>
     *
     * @param termios the struct to modify; must not be {@code null}
     * @throws NullPointerException     if {@code termios} is {@code null}
     * @throws IllegalArgumentException if {@code termios} is smaller than 60 bytes
     */
    @Override
    public void makeRaw(@NotNull final MemorySegment termios) {
        requireSize(termios, "termios", TERMIOS_SIZE);
        final int iflag = termios.get(JAVA_INT_UNALIGNED, OFFSET_IFLAG);
        final int oflag = termios.get(JAVA_INT_UNALIGNED, OFFSET_OFLAG);
        final int cflag = termios.get(JAVA_INT_UNALIGNED, OFFSET_CFLAG);
        final int lflag = termios.get(JAVA_INT_UNALIGNED, OFFSET_LFLAG);
        termios.set(JAVA_INT_UNALIGNED, OFFSET_IFLAG, iflag & ~IFLAG_RAW_CLEAR);
        termios.set(JAVA_INT_UNALIGNED, OFFSET_OFLAG, oflag & ~OFLAG_RAW_CLEAR);
        termios.set(JAVA_INT_UNALIGNED, OFFSET_CFLAG, (cflag & ~CFLAG_RAW_CLEAR) | CFLAG_RAW_SET);
        termios.set(JAVA_INT_UNALIGNED, OFFSET_LFLAG, lflag & ~LFLAG_RAW_CLEAR);
        termios.set(JAVA_BYTE, OFFSET_CC + VMIN, (byte) 1);
        termios.set(JAVA_BYTE, OFFSET_CC + VTIME, (byte) 0);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Checks exactly the bits and control characters {@link #makeRaw(MemorySegment)} changes;
     * every other bit is ignored.</p>
     *
     * @param termios the struct to inspect; must not be {@code null}
     * @return {@code true} if all raw-mode flags and control characters are in effect
     * @throws NullPointerException     if {@code termios} is {@code null}
     * @throws IllegalArgumentException if {@code termios} is smaller than 60 bytes
     */
    @Override
    @Contract(pure = true)
    public boolean isRaw(@NotNull final MemorySegment termios) {
        requireSize(termios, "termios", TERMIOS_SIZE);
        return (termios.get(JAVA_INT_UNALIGNED, OFFSET_IFLAG) & IFLAG_RAW_CLEAR) == 0
                && (termios.get(JAVA_INT_UNALIGNED, OFFSET_OFLAG) & OFLAG_RAW_CLEAR) == 0
                && (termios.get(JAVA_INT_UNALIGNED, OFFSET_CFLAG) & CFLAG_RAW_CLEAR) == CFLAG_RAW_SET
                && (termios.get(JAVA_INT_UNALIGNED, OFFSET_LFLAG) & LFLAG_RAW_CLEAR) == 0
                && termios.get(JAVA_BYTE, OFFSET_CC + VMIN) == 1
                && termios.get(JAVA_BYTE, OFFSET_CC + VTIME) == 0;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #TCSANOW}, which is {@code 0} on glibc
     */
    @Override
    @Contract(pure = true)
    public int tcsaNow() {
        return TCSANOW;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #TIOCGWINSZ}, which is {@code 0x5413} on glibc
     */
    @Override
    @Contract(pure = true)
    public long tiocgwinsz() {
        return TIOCGWINSZ;
    }

    /**
     * {@inheritDoc}
     *
     * @return the same shared 8-byte layout on every call
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public StructLayout winsizeLayout() {
        return WINSIZE_LAYOUT;
    }

    /**
     * {@inheritDoc}
     *
     * @param winsize the struct filled by {@code ioctl(TIOCGWINSZ)}; must not be {@code null}
     * @return a new size with rows and columns in {@code 0..65535}
     * @throws NullPointerException     if {@code winsize} is {@code null}
     * @throws IllegalArgumentException if {@code winsize} is smaller than 8 bytes
     */
    @Override
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public TerminalSize readWinsize(@NotNull final MemorySegment winsize) {
        requireSize(winsize, "winsize", WINSIZE_SIZE);
        final int rows = winsize.get(JAVA_SHORT_UNALIGNED, OFFSET_WS_ROW) & 0xFFFF;
        final int columns = winsize.get(JAVA_SHORT_UNALIGNED, OFFSET_WS_COL) & 0xFFFF;
        return new TerminalSize(rows, columns);
    }

    /**
     * {@inheritDoc}
     *
     * @return the same shared 8-byte layout on every call
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public StructLayout pollfdLayout() {
        return POLLFD_LAYOUT;
    }

    /**
     * {@inheritDoc}
     *
     * @param pollfd the struct to fill; must not be {@code null}
     * @param fd     the file descriptor to wait on
     * @param events the requested event bits, an unsigned 16-bit value
     * @throws NullPointerException     if {@code pollfd} is {@code null}
     * @throws IllegalArgumentException if {@code pollfd} is smaller than 8 bytes or {@code events}
     *                                  is outside {@code 0..0xFFFF}
     */
    @Override
    public void setPollFd(@NotNull final MemorySegment pollfd, final int fd,
                          @Range(from = 0, to = 0xFFFF) final int events) {
        requireSize(pollfd, "pollfd", POLLFD_SIZE);
        if (events < 0 || events > 0xFFFF) {
            throw new IllegalArgumentException("events must be in 0..0xFFFF: " + events);
        }
        pollfd.set(JAVA_INT_UNALIGNED, OFFSET_POLL_FD, fd);
        pollfd.set(JAVA_SHORT_UNALIGNED, OFFSET_POLL_EVENTS, (short) events);
        pollfd.set(JAVA_SHORT_UNALIGNED, OFFSET_POLL_REVENTS, (short) 0);
    }

    /**
     * {@inheritDoc}
     *
     * @param pollfd the struct after {@code poll} returned; must not be {@code null}
     * @return the returned event bits, in {@code 0..0xFFFF}
     * @throws NullPointerException     if {@code pollfd} is {@code null}
     * @throws IllegalArgumentException if {@code pollfd} is smaller than 8 bytes
     */
    @Override
    @Contract(pure = true)
    @Range(from = 0, to = 0xFFFF)
    public int readRevents(@NotNull final MemorySegment pollfd) {
        requireSize(pollfd, "pollfd", POLLFD_SIZE);
        return pollfd.get(JAVA_SHORT_UNALIGNED, OFFSET_POLL_REVENTS) & 0xFFFF;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLIN}, which is {@code 0x1} on glibc
     */
    @Override
    @Contract(pure = true)
    public int pollIn() {
        return POLLIN;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLOUT}, which is {@code 0x4} on glibc
     */
    @Override
    @Contract(pure = true)
    public int pollOut() {
        return POLLOUT;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLERR}, which is {@code 0x8} on glibc
     */
    @Override
    @Contract(pure = true)
    public int pollErr() {
        return POLLERR;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLHUP}, which is {@code 0x10} on glibc
     */
    @Override
    @Contract(pure = true)
    public int pollHup() {
        return POLLHUP;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLNVAL}, which is {@code 0x20} on glibc
     */
    @Override
    @Contract(pure = true)
    public int pollNval() {
        return POLLNVAL;
    }

    /**
     * {@inheritDoc}
     *
     * <p>On glibc {@code nfds_t} is {@code unsigned long}, 8 bytes on both supported
     * architectures.</p>
     *
     * @return {@link java.lang.foreign.ValueLayout#JAVA_LONG}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public ValueLayout nfdsLayout() {
        // nfds_t is unsigned long, sizeof 8; measured against glibc 2.36 headers (x86_64).
        return JAVA_LONG;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #EINTR}, which is {@code 4} on glibc
     */
    @Override
    @Contract(pure = true)
    public int eintr() {
        return EINTR;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #EAGAIN}, which is {@code 11} on glibc
     */
    @Override
    @Contract(pure = true)
    public int eagain() {
        return EAGAIN;
    }
}
