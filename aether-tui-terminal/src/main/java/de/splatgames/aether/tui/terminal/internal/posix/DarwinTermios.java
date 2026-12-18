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
import static java.lang.foreign.ValueLayout.JAVA_LONG_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * The terminal ABI of the Darwin C library on macOS, for both arm64 and x86_64.
 *
 * <p>Both macOS architectures run LP64 processes, and the Darwin headers declare
 * {@code struct termios}, {@code struct winsize} and {@code struct pollfd} without architecture
 * conditionals, so one layout serves both. The flag type {@code tcflag_t} and the speed type
 * {@code speed_t} are {@code unsigned long}, eight bytes wide, which makes the Darwin struct larger
 * than glibc's and puts the flags at eight-byte intervals.</p>
 *
 * <h2>How the Constants Were Derived</h2>
 * <p>Every value was read from Apple's published sources and not measured on a Mac: the xnu
 * headers {@code bsd/sys/termios.h} (types, struct, {@code NCCS}, control-character indices, flag
 * bits, {@code TCSANOW}), {@code bsd/sys/ttycom.h} and {@code bsd/sys/ioccom.h}
 * ({@code struct winsize} and the {@code TIOCGWINSZ} encoding), {@code bsd/sys/poll.h}
 * ({@code struct pollfd}, event bits, {@code nfds_t}) and {@code bsd/sys/errno.h}, and the Apple
 * Libc implementation of {@code cfmakeraw} in {@code gen/FreeBSD/termios.c}. Struct offsets follow
 * from those declarations by the C layout rules for an eight-byte, eight-aligned {@code long}. The
 * struct layouts are declared both as {@link MemoryLayout}s and as offset constants; a static
 * self-check compares the two and fails class initialization on a disagreement. The macOS test run
 * compares the layout and the raw-mode transformation with the running system's C library.</p>
 *
 * <h2>Differences from glibc</h2>
 * <ul>
 *   <li>the four flags and the two speeds are eight bytes wide instead of four;</li>
 *   <li>there is no {@code c_line} member, and {@code NCCS} is 20 instead of 32, so {@code VMIN}
 *       and {@code VTIME} sit at offsets 48 and 49;</li>
 *   <li>four padding bytes separate the control characters from {@code c_ispeed}, and the struct
 *       is 72 bytes;</li>
 *   <li>{@code cfmakeraw} additionally sets {@code IGNBRK} and {@code CREAD}, clears
 *       {@code IGNPAR}, {@code INPCK}, {@code IXOFF}, {@code IMAXBEL}, {@code ECHOE},
 *       {@code ECHOK}, {@code NOFLSH}, {@code TOSTOP} and {@code PENDIN}, and zeroes the upper half
 *       of {@code c_lflag};</li>
 *   <li>{@code nfds_t} is {@code unsigned int}, four bytes;</li>
 *   <li>{@code EAGAIN} is 35 and {@code TIOCGWINSZ} is {@code 0x40087468}.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless, immutable and thread-safe; use {@link #INSTANCE}.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * PosixAbi abi = DarwinTermios.INSTANCE;
 * byte[] bytes = new byte[(int) abi.termiosLayout().byteSize()];   // 72
 * MemorySegment termios = MemorySegment.ofArray(bytes);
 * abi.makeRaw(termios);
 * boolean raw = abi.isRaw(termios);   // true
 * }</pre>
 *
 * @author Erik Pförtner
 * @see PosixAbi
 * @see LinuxTermios
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class DarwinTermios implements PosixAbi {

    /**
     * The only instance.
     */
    @NotNull
    public static final DarwinTermios INSTANCE = new DarwinTermios();

    /**
     * {@code sizeof(struct termios)}: four eight-byte flags (32), 20 control characters (52), four
     * padding bytes (56) and two eight-byte speeds (72); derived from the xnu
     * {@code bsd/sys/termios.h} declaration ({@code unsigned long} members, LP64).
     */
    static final int TERMIOS_SIZE = 72;
    /**
     * {@code offsetof(struct termios, c_iflag)}: the first member; derived from the xnu
     * {@code bsd/sys/termios.h} declaration.
     */
    static final int OFFSET_IFLAG = 0;
    /**
     * {@code offsetof(struct termios, c_oflag)}: after one eight-byte {@code tcflag_t}; derived from
     * the xnu {@code bsd/sys/termios.h} declaration ({@code unsigned long} members, LP64).
     */
    static final int OFFSET_OFLAG = 8;
    /**
     * {@code offsetof(struct termios, c_cflag)}: after two eight-byte {@code tcflag_t}s; derived
     * from the xnu {@code bsd/sys/termios.h} declaration ({@code unsigned long} members, LP64).
     */
    static final int OFFSET_CFLAG = 16;
    /**
     * {@code offsetof(struct termios, c_lflag)}: after three eight-byte {@code tcflag_t}s; derived
     * from the xnu {@code bsd/sys/termios.h} declaration ({@code unsigned long} members, LP64).
     */
    static final int OFFSET_LFLAG = 24;
    /**
     * {@code offsetof(struct termios, c_cc)}: directly after the four flags, there is no
     * {@code c_line}; derived from the xnu {@code bsd/sys/termios.h} declaration.
     */
    static final int OFFSET_CC = 32;
    /** {@code NCCS}, the length of {@code c_cc}; from the xnu {@code bsd/sys/termios.h} macro. */
    static final int NCCS = 20;
    /**
     * {@code offsetof(struct termios, c_ispeed)}: 20 control characters end at 52, four padding
     * bytes align the eight-byte {@code speed_t}; derived from the xnu {@code bsd/sys/termios.h}
     * declaration ({@code unsigned long} members, LP64).
     */
    static final int OFFSET_ISPEED = 56;
    /**
     * {@code offsetof(struct termios, c_ospeed)}: after the eight-byte {@code c_ispeed}; derived from
     * the xnu {@code bsd/sys/termios.h} declaration ({@code unsigned long} members, LP64).
     */
    static final int OFFSET_OSPEED = 64;
    /** {@code VMIN} index into {@code c_cc}; from the xnu {@code bsd/sys/termios.h} macro. */
    static final int VMIN = 16;
    /** {@code VTIME} index into {@code c_cc}; from the xnu {@code bsd/sys/termios.h} macro. */
    static final int VTIME = 17;

    /**
     * The input flags Darwin {@code cfmakeraw} clears:
     * {@code IMAXBEL|IXOFF|INPCK|BRKINT|PARMRK|ISTRIP|INLCR|IGNCR|ICRNL|IXON|IGNPAR}, that is
     * {@code 0x2000|0x400|0x10|0x2|0x8|0x20|0x40|0x80|0x100|0x200|0x4}; bit values from the xnu
     * {@code bsd/sys/termios.h} macros, the list from Apple Libc {@code gen/FreeBSD/termios.c}.
     */
    static final long IFLAG_RAW_CLEAR = 0x27FEL;
    /**
     * The input flag Darwin {@code cfmakeraw} sets: {@code IGNBRK}; bit value from the xnu
     * {@code bsd/sys/termios.h} macro, the list from Apple Libc {@code gen/FreeBSD/termios.c}.
     */
    static final long IFLAG_RAW_SET = 0x1L;
    /**
     * The output flag Darwin {@code cfmakeraw} clears: {@code OPOST}; bit value from the xnu
     * {@code bsd/sys/termios.h} macro, the list from Apple Libc {@code gen/FreeBSD/termios.c}.
     */
    static final long OFLAG_RAW_CLEAR = 0x1L;
    /**
     * The control flags Darwin {@code cfmakeraw} clears: {@code CSIZE|PARENB}, that is
     * {@code 0x300|0x1000}; bit values from the xnu {@code bsd/sys/termios.h} macros, the list from
     * Apple Libc {@code gen/FreeBSD/termios.c}.
     */
    static final long CFLAG_RAW_CLEAR = 0x1300L;
    /**
     * The control flags Darwin {@code cfmakeraw} sets after clearing: {@code CS8|CREAD}, that is
     * {@code 0x300|0x800}; bit values from the xnu {@code bsd/sys/termios.h} macros, the list from
     * Apple Libc {@code gen/FreeBSD/termios.c}.
     */
    static final long CFLAG_RAW_SET = 0xB00L;
    /**
     * The local flags Darwin {@code cfmakeraw} clears:
     * {@code ECHO|ECHOE|ECHOK|ECHONL|ICANON|ISIG|IEXTEN|NOFLSH|TOSTOP|PENDIN}, that is
     * {@code 0x8|0x2|0x4|0x10|0x100|0x80|0x400|0x80000000|0x400000|0x20000000}; bit values from the
     * xnu {@code bsd/sys/termios.h} macros, the list from Apple Libc {@code gen/FreeBSD/termios.c}.
     */
    static final long LFLAG_RAW_CLEAR = 0xA040059EL;
    /**
     * The mask Darwin {@code cfmakeraw} actually applies to {@code c_lflag}: the 32-bit
     * {@code unsigned int} complement of {@link #LFLAG_RAW_CLEAR}, zero-extended to 64 bits.
     *
     * <p>{@code NOFLSH} is {@code 0x80000000}, which does not fit a C {@code int}, so the whole
     * or-expression in {@code cfmakeraw} has type {@code unsigned int}; its complement
     * {@code 0x5FBFFA61} is zero-extended when it is and-ed with the {@code unsigned long}
     * {@code c_lflag}, clearing the upper 32 bits as well.</p>
     */
    static final long LFLAG_RAW_KEEP = 0x5FBFFA61L;
    /**
     * The local flags {@link #isRaw(MemorySegment)} requires to be clear: {@link #LFLAG_RAW_CLEAR}
     * without {@code PENDIN} ({@code 0x20000000}), which the kernel merges into the stored flags
     * from its own state.
     */
    static final long LFLAG_RAW_CHECK = 0x8040059EL;
    /** {@code TCSANOW}; from the xnu {@code bsd/sys/termios.h} macro. */
    static final int TCSANOW = 0;

    /**
     * {@code TIOCGWINSZ}, {@code _IOR('t', 104, struct winsize)}:
     * {@code IOC_OUT 0x40000000 | (sizeof 8 << 16) | ('t' 0x74 << 8) | 104 (0x68)}; encoding from
     * the xnu {@code bsd/sys/ioccom.h} macros, request from {@code bsd/sys/ttycom.h}. The value is
     * an {@code unsigned long} and stays positive as a Java {@code long}.
     */
    static final long TIOCGWINSZ = 0x40087468L;
    /**
     * {@code sizeof(struct winsize)}: four {@code unsigned short} members; derived from the xnu
     * {@code bsd/sys/ttycom.h} declaration.
     */
    static final int WINSIZE_SIZE = 8;
    /**
     * {@code offsetof(struct winsize, ws_row)}: the first member; derived from the xnu
     * {@code bsd/sys/ttycom.h} declaration.
     */
    static final int OFFSET_WS_ROW = 0;
    /**
     * {@code offsetof(struct winsize, ws_col)}: after one {@code unsigned short}; derived from the
     * xnu {@code bsd/sys/ttycom.h} declaration.
     */
    static final int OFFSET_WS_COL = 2;

    /**
     * {@code sizeof(struct pollfd)}: an {@code int} and two {@code short}s; derived from the xnu
     * {@code bsd/sys/poll.h} declaration.
     */
    static final int POLLFD_SIZE = 8;
    /**
     * {@code offsetof(struct pollfd, fd)}: the first member; derived from the xnu
     * {@code bsd/sys/poll.h} declaration.
     */
    static final int OFFSET_POLL_FD = 0;
    /**
     * {@code offsetof(struct pollfd, events)}: after the {@code int} descriptor; derived from the
     * xnu {@code bsd/sys/poll.h} declaration.
     */
    static final int OFFSET_POLL_EVENTS = 4;
    /**
     * {@code offsetof(struct pollfd, revents)}: after the {@code short events}; derived from the xnu
     * {@code bsd/sys/poll.h} declaration.
     */
    static final int OFFSET_POLL_REVENTS = 6;
    /** {@code POLLIN}; from the xnu {@code bsd/sys/poll.h} macro. */
    static final int POLLIN = 0x1;
    /** {@code POLLOUT}; from the xnu {@code bsd/sys/poll.h} macro. */
    static final int POLLOUT = 0x4;
    /** {@code POLLERR}; from the xnu {@code bsd/sys/poll.h} macro. */
    static final int POLLERR = 0x8;
    /** {@code POLLHUP}; from the xnu {@code bsd/sys/poll.h} macro. */
    static final int POLLHUP = 0x10;
    /** {@code POLLNVAL}; from the xnu {@code bsd/sys/poll.h} macro. */
    static final int POLLNVAL = 0x20;

    /** {@code EINTR}; from the xnu {@code bsd/sys/errno.h} macro. */
    static final int EINTR = 4;
    /** {@code EAGAIN} (equal to {@code EWOULDBLOCK}); from the xnu {@code bsd/sys/errno.h} macro. */
    static final int EAGAIN = 35;

    /**
     * The layout of {@code struct termios}: four eight-byte {@code tcflag_t} flags, the
     * {@code NCCS} control characters, four padding bytes and the two eight-byte speeds. The names
     * match the C members so that the static self-check can look the offsets up.
     */
    @NotNull
    private static final StructLayout TERMIOS_LAYOUT = MemoryLayout.structLayout(
            JAVA_LONG.withName("c_iflag"),
            JAVA_LONG.withName("c_oflag"),
            JAVA_LONG.withName("c_cflag"),
            JAVA_LONG.withName("c_lflag"),
            MemoryLayout.sequenceLayout(NCCS, JAVA_BYTE).withName("c_cc"),
            MemoryLayout.paddingLayout(4),
            JAVA_LONG.withName("c_ispeed"),
            JAVA_LONG.withName("c_ospeed"));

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
    private DarwinTermios() {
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
     * Fails class initialization if a layout disagrees with a header-derived value.
     *
     * <p>Throwing from the static initializer makes a transcription mistake in either description
     * surface on first use instead of silently corrupting a native struct.</p>
     *
     * @param what     the name of the checked size or member, for the message; must not be
     *                 {@code null}
     * @param actual   the value computed from the {@link MemoryLayout}
     * @param expected the header-derived value from the offset constants
     * @throws IllegalStateException if {@code actual} differs from {@code expected}
     */
    private static void check(@NotNull final String what, final long actual, final long expected) {
        if (actual != expected) {
            throw new IllegalStateException(
                    "layout of " + what + " is " + actual + " but the header-derived value is " + expected);
        }
    }

    /**
     * Checks that a segment argument is present and large enough for the struct it must hold.
     *
     * <p>Every segment method calls this before reading or writing anything, so a rejected segment
     * is left untouched.</p>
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
     * <p>Darwin's layout is 72 bytes: the four eight-byte flags at offsets 0 to 24, the 20 control
     * characters from 32, four padding bytes at 52 and the two eight-byte speeds at 56 and 64.</p>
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
     * <p>Reproduces Apple Libc {@code cfmakeraw}: clears {@link #IFLAG_RAW_CLEAR} and sets
     * {@link #IFLAG_RAW_SET}, clears {@link #OFLAG_RAW_CLEAR}, clears {@link #CFLAG_RAW_CLEAR} and
     * sets {@link #CFLAG_RAW_SET}, keeps only {@link #LFLAG_RAW_KEEP} of the local flags, and sets
     * {@code VMIN} to 1 and {@code VTIME} to 0. The upper 32 bits of the input, output and control
     * flags are preserved while those of the local flags are cleared, exactly as the C integer
     * conversions in {@code cfmakeraw} do. The padding, the other control characters and the speeds
     * are not touched. The flags are read and written unaligned, so heap segments work.</p>
     *
     * @param termios the struct to modify; must not be {@code null}
     * @throws NullPointerException     if {@code termios} is {@code null}
     * @throws IllegalArgumentException if {@code termios} is smaller than 72 bytes
     */
    @Override
    public void makeRaw(@NotNull final MemorySegment termios) {
        requireSize(termios, "termios", TERMIOS_SIZE);
        final long iflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_IFLAG);
        final long oflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_OFLAG);
        final long cflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_CFLAG);
        final long lflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_LFLAG);
        termios.set(JAVA_LONG_UNALIGNED, OFFSET_IFLAG, (iflag & ~IFLAG_RAW_CLEAR) | IFLAG_RAW_SET);
        termios.set(JAVA_LONG_UNALIGNED, OFFSET_OFLAG, oflag & ~OFLAG_RAW_CLEAR);
        termios.set(JAVA_LONG_UNALIGNED, OFFSET_CFLAG, (cflag & ~CFLAG_RAW_CLEAR) | CFLAG_RAW_SET);
        // Not lflag & ~LFLAG_RAW_CLEAR: in C the mask is an unsigned int whose complement is
        // zero-extended, so cfmakeraw also clears the upper 32 bits of c_lflag.
        termios.set(JAVA_LONG_UNALIGNED, OFFSET_LFLAG, lflag & LFLAG_RAW_KEEP);
        termios.set(JAVA_BYTE, OFFSET_CC + VMIN, (byte) 1);
        termios.set(JAVA_BYTE, OFFSET_CC + VTIME, (byte) 0);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Requires every input flag of {@link #IFLAG_RAW_CLEAR} clear and {@code IGNBRK} set,
     * {@code OPOST} clear, a character size of {@code CS8} with {@code CREAD} set and
     * {@code PARENB} clear, every local flag of {@link #LFLAG_RAW_CHECK} clear, {@code VMIN} 1 and
     * {@code VTIME} 0. {@code PENDIN} and the upper 32 bits of the local flags are deliberately
     * ignored: the kernel merges its own {@code PENDIN} state into the flags it stores, so a
     * read-back can carry the bit although it was written clear, and neither has an effect while
     * {@code ICANON} is off. Every bit {@code cfmakeraw} does not touch is ignored as well.</p>
     *
     * @param termios the struct to inspect; must not be {@code null}
     * @return {@code true} if all raw-mode flags and control characters are in effect
     * @throws NullPointerException     if {@code termios} is {@code null}
     * @throws IllegalArgumentException if {@code termios} is smaller than 72 bytes
     */
    @Override
    @Contract(pure = true)
    public boolean isRaw(@NotNull final MemorySegment termios) {
        requireSize(termios, "termios", TERMIOS_SIZE);
        final long iflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_IFLAG);
        final long oflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_OFLAG);
        final long cflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_CFLAG);
        final long lflag = termios.get(JAVA_LONG_UNALIGNED, OFFSET_LFLAG);
        return (iflag & IFLAG_RAW_CLEAR) == 0
                && (iflag & IFLAG_RAW_SET) != 0
                && (oflag & OFLAG_RAW_CLEAR) == 0
                && (cflag & (CFLAG_RAW_CLEAR | CFLAG_RAW_SET)) == CFLAG_RAW_SET
                && (lflag & LFLAG_RAW_CHECK) == 0
                && termios.get(JAVA_BYTE, OFFSET_CC + VMIN) == 1
                && termios.get(JAVA_BYTE, OFFSET_CC + VTIME) == 0;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #TCSANOW}, which is {@code 0} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int tcsaNow() {
        return TCSANOW;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The value is positive: {@code ioctl} takes the request as an {@code unsigned long}, and the
     * 32-bit encoded request reaches it zero-extended.</p>
     *
     * @return {@link #TIOCGWINSZ}, which is {@code 0x40087468} on Darwin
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
     * @return {@link #POLLIN}, which is {@code 0x1} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int pollIn() {
        return POLLIN;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLOUT}, which is {@code 0x4} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int pollOut() {
        return POLLOUT;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLERR}, which is {@code 0x8} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int pollErr() {
        return POLLERR;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLHUP}, which is {@code 0x10} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int pollHup() {
        return POLLHUP;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #POLLNVAL}, which is {@code 0x20} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int pollNval() {
        return POLLNVAL;
    }

    /**
     * {@inheritDoc}
     *
     * <p>On Darwin {@code nfds_t} is {@code unsigned int}, four bytes, unlike glibc's eight;
     * {@link LibC} narrows the {@code long} count its callers pass to this width.</p>
     *
     * @return {@link java.lang.foreign.ValueLayout#JAVA_INT}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public ValueLayout nfdsLayout() {
        // typedef unsigned int nfds_t; from the xnu bsd/sys/poll.h declaration.
        return JAVA_INT;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #EINTR}, which is {@code 4} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int eintr() {
        return EINTR;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link #EAGAIN}, which is {@code 35} on Darwin
     */
    @Override
    @Contract(pure = true)
    public int eagain() {
        return EAGAIN;
    }
}
