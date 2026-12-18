package de.splatgames.aether.tui.terminal.internal.posix;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * A kernel pseudo terminal for tests, so that the backend runs against a real terminal device
 * without a controlling terminal and without touching the developer's terminal.
 *
 * <p>The pair comes from glibc {@code openpty}, which opens the slave with {@code O_NOCTTY}: it
 * never becomes the JVM's controlling terminal, so changing its mode cannot stop the build with
 * {@code SIGTTOU}. The slave side plays the application's terminal; the master side plays the
 * terminal emulator (typing is a write to the master, the screen is a read from the master).</p>
 *
 * <p>Native helpers are linked lazily in a nested holder class, so {@link #supported()} can be
 * called on any platform to skip a test before anything is linked.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe except that one thread may drain the master while another writes to the
 * slave.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * assumeTrue(PseudoTerminal.supported());
 * try (PseudoTerminal pty = PseudoTerminal.open(24, 80)) {
 *     pty.writeToMaster(new byte[] {'a'});
 *     byte[] echoed = pty.readFromMaster(16, Duration.ofSeconds(1));
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class PseudoTerminal implements AutoCloseable {

    /** {@code TIOCSWINSZ}; measured against glibc 2.36 headers (x86_64). */
    private static final long TIOCSWINSZ = 0x5414L;
    /** {@code O_RDWR | O_CLOEXEC}; measured against glibc 2.36 headers (x86_64). */
    private static final int O_RDWR_CLOEXEC = 0x80002;
    /** {@code O_RDONLY | O_CLOEXEC}; measured against glibc 2.36 headers (x86_64). */
    private static final int O_RDONLY_CLOEXEC = 0x80000;
    /**
     * {@code F_GETFL}; measured against glibc 2.36 headers (x86_64); aarch64 uses the same generic
     * headers.
     */
    private static final int F_GETFL = 3;
    /**
     * {@code F_SETFL}; measured against glibc 2.36 headers (x86_64); aarch64 uses the same generic
     * headers.
     */
    private static final int F_SETFL = 4;
    /**
     * {@code O_NONBLOCK}; measured against glibc 2.36 headers (x86_64); aarch64 uses the same
     * generic headers.
     */
    private static final int O_NONBLOCK = 0x800;

    /** The master descriptor, the terminal emulator's side. */
    private final int masterFd;
    /** The slave descriptor, the application's terminal. */
    private final int slaveFd;
    /** Whether the master was closed, so that {@link #close()} does not close it twice. */
    private boolean masterClosed;
    /** Whether the slave was closed, so that a second {@link #close()} does nothing. */
    private boolean slaveClosed;

    /**
     * Wraps a pair opened by {@link #open(int, int)}.
     *
     * @param masterFd the master descriptor
     * @param slaveFd  the slave descriptor
     */
    private PseudoTerminal(final int masterFd, final int slaveFd) {
        this.masterFd = masterFd;
        this.slaveFd = slaveFd;
    }

    /**
     * Tells whether the native helpers work on this platform.
     *
     * @return {@code true} on Linux amd64 and aarch64
     */
    @Contract(pure = true)
    public static boolean supported() {
        final String arch = System.getProperty("os.arch");
        return "Linux".equals(System.getProperty("os.name"))
                && ("amd64".equals(arch) || "aarch64".equals(arch));
    }

    /**
     * Opens a new pseudo terminal pair with the given window size.
     *
     * @param rows    the initial rows, stored as an unsigned short
     * @param columns the initial columns, stored as an unsigned short
     * @return the open pair, which the caller closes
     * @throws IOException if {@code openpty} fails
     */
    @Contract("_, _ -> new")
    @NotNull
    public static PseudoTerminal open(final int rows, final int columns) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment master = arena.allocate(JAVA_INT);
            final MemorySegment slave = arena.allocate(JAVA_INT);
            final MemorySegment winsize = winsize(arena, rows, columns);
            final int rc = (int) invoke(Native.OPENPTY, state, master, slave,
                    MemorySegment.NULL, MemorySegment.NULL, winsize);
            if (rc == -1) {
                throw LibC.failure("openpty", -1, LibC.errno(state));
            }
            return new PseudoTerminal(master.get(JAVA_INT, 0), slave.get(JAVA_INT, 0));
        }
    }

    /**
     * Returns the master descriptor, which plays the terminal emulator.
     *
     * @return the master file descriptor, also after it was closed
     */
    @Contract(pure = true)
    public int masterFd() {
        return this.masterFd;
    }

    /**
     * Returns the slave descriptor, which plays the application's terminal.
     *
     * @return the slave file descriptor, also after it was closed
     */
    @Contract(pure = true)
    public int slaveFd() {
        return this.slaveFd;
    }

    /**
     * Writes all bytes to the master, as if they were typed.
     *
     * @param bytes the bytes; must not be {@code null}
     * @throws IOException if {@code write} fails or makes no progress
     */
    public void writeToMaster(@NotNull final byte[] bytes) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment segment = arena.allocate(Math.max(1, bytes.length));
            MemorySegment.copy(bytes, 0, segment, JAVA_BYTE, 0, bytes.length);
            long written = 0;
            while (written < bytes.length) {
                final long n = Native.LIBC.write(state, this.masterFd, segment.asSlice(written),
                        bytes.length - written);
                if (n == -1) {
                    throw LibC.failure("write", this.masterFd, LibC.errno(state));
                }
                if (n == 0) {
                    throw new IOException("write(" + this.masterFd + ") made no progress");
                }
                written += n;
            }
        }
    }

    /**
     * Reads what the slave side has output, waiting at most {@code timeout} for the first byte.
     *
     * <p>Performs at most one {@code poll} and one {@code read}, so fewer than {@code max} bytes
     * may be returned although more are on their way.</p>
     *
     * @param max     the most bytes to return
     * @param timeout the longest wait, rounded up to whole milliseconds and capped at
     *                {@code Integer.MAX_VALUE} milliseconds; must not be {@code null}
     * @return a new array with the bytes read; empty if nothing arrived in time
     * @throws IOException if {@code poll} or {@code read} fails
     */
    @NotNull
    public byte[] readFromMaster(@Range(from = 0, to = Integer.MAX_VALUE) final int max,
                                 @NotNull final Duration timeout) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final PosixAbi abi = LinuxTermios.INSTANCE;
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment pollfd = arena.allocate(abi.pollfdLayout());
            abi.setPollFd(pollfd, this.masterFd, abi.pollIn());
            final int ready = Native.LIBC.poll(state, pollfd, 1, PosixRawByteChannel.toPollTimeout(timeout));
            if (ready == -1) {
                throw LibC.failure("poll", this.masterFd, LibC.errno(state));
            }
            if (ready == 0 || (abi.readRevents(pollfd) & abi.pollIn()) == 0) {
                return new byte[0];
            }
            final MemorySegment buffer = arena.allocate(max);
            final long n = Native.LIBC.read(state, this.masterFd, buffer, max);
            if (n == -1) {
                throw LibC.failure("read", this.masterFd, LibC.errno(state));
            }
            return Arrays.copyOf(buffer.toArray(JAVA_BYTE), (int) n);
        }
    }

    /**
     * Changes the window size, as a terminal emulator does when its window is resized.
     *
     * @param rows    the new rows, stored as an unsigned short
     * @param columns the new columns, stored as an unsigned short
     * @throws IOException if {@code ioctl(TIOCSWINSZ)} fails
     */
    public void resize(final int rows, final int columns) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment winsize = winsize(arena, rows, columns);
            if (Native.LIBC.ioctl(state, this.masterFd, TIOCSWINSZ, winsize) == -1) {
                throw LibC.failure("ioctl(TIOCSWINSZ)", this.masterFd, LibC.errno(state));
            }
        }
    }

    /**
     * Returns a copy of the slave's current {@code struct termios}.
     *
     * @return a new array with the 60 bytes of the struct
     * @throws IOException if {@code tcgetattr} fails
     */
    @NotNull
    public byte[] slaveTermios() throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment termios = arena.allocate(LinuxTermios.INSTANCE.termiosLayout());
            if (Native.LIBC.tcgetattr(state, this.slaveFd, termios) == -1) {
                throw LibC.failure("tcgetattr", this.slaveFd, LibC.errno(state));
            }
            return termios.toArray(JAVA_BYTE);
        }
    }

    /**
     * Puts the slave file descriptor into non-blocking mode, as another process sharing the same
     * open file description might.
     *
     * @throws IOException if either {@code fcntl} call fails
     */
    public void setSlaveNonBlocking() throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final int flags = (int) invoke(Native.FCNTL_GET, state, this.slaveFd, F_GETFL);
            if (flags == -1) {
                throw LibC.failure("fcntl(F_GETFL)", this.slaveFd, LibC.errno(state));
            }
            if ((int) invoke(Native.FCNTL_SET, state, this.slaveFd, F_SETFL, flags | O_NONBLOCK) == -1) {
                throw LibC.failure("fcntl(F_SETFL)", this.slaveFd, LibC.errno(state));
            }
        }
    }

    /**
     * Closes the master, which hangs up the slave. Does nothing if the master is already closed.
     *
     * @throws IllegalStateException if {@code close} fails
     */
    public void closeMaster() {
        if (!this.masterClosed) {
            this.masterClosed = true;
            closeFd(this.masterFd);
        }
    }

    /**
     * Closes the master and then the slave, each at most once, so a second call does nothing.
     *
     * @throws IllegalStateException if {@code close} fails on either descriptor
     */
    @Override
    public void close() {
        closeMaster();
        if (!this.slaveClosed) {
            this.slaveClosed = true;
            closeFd(this.slaveFd);
        }
    }

    /**
     * Opens {@code /dev/null} for reading and writing: a valid descriptor that is not a terminal.
     *
     * @return the file descriptor
     * @throws IOException if {@code open} fails
     */
    public static int openDevNull() throws IOException {
        return openFile("/dev/null", O_RDWR_CLOEXEC);
    }

    /**
     * Opens a regular file for reading.
     *
     * @param path the file; must not be {@code null}
     * @return the file descriptor
     * @throws IOException if {@code open} fails
     */
    public static int openReadOnly(@NotNull final Path path) throws IOException {
        return openFile(path.toString(), O_RDONLY_CLOEXEC);
    }

    /**
     * Opens a path with {@code open(2)}; the flags always include {@code O_CLOEXEC}, so the
     * descriptor does not leak into processes the test JVM starts.
     *
     * @param path  the path; must not be {@code null}
     * @param flags the {@code open} flags
     * @return the file descriptor
     * @throws IOException if {@code open} fails; the message names the path and the error number
     */
    private static int openFile(@NotNull final String path, final int flags) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final int fd = (int) invoke(Native.OPEN, state, arena.allocateFrom(path), flags);
            if (fd == -1) {
                throw LibC.failure("open(" + path + ")", -1, LibC.errno(state));
            }
            return fd;
        }
    }

    /**
     * Closes a file descriptor.
     *
     * <p>A failure is thrown unchecked, so the method can be called from {@code finally} blocks and
     * from {@link #close()} without a {@code throws} clause.</p>
     *
     * @param fd the descriptor
     * @throws IllegalStateException if {@code close} fails; the message names the descriptor and the
     *                               error number
     */
    public static void closeFd(final int fd) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            if ((int) invoke(Native.CLOSE, state, fd) == -1) {
                throw new IllegalStateException(
                        LibC.failure("close", fd, LibC.errno(state)).getMessage());
            }
        }
    }

    /**
     * Applies the real glibc {@code cfmakeraw} to a native {@code struct termios}.
     *
     * @param termios a native segment of 60 bytes; must not be {@code null}
     */
    public static void cfmakeraw(@NotNull final MemorySegment termios) {
        invoke(Native.CFMAKERAW, termios);
    }

    /**
     * Allocates a {@code struct winsize} holding a window size, leaving the pixel sizes zero.
     *
     * @param arena   the arena that owns the struct; must not be {@code null}
     * @param rows    the rows, stored as an unsigned short
     * @param columns the columns, stored as an unsigned short
     * @return a new native {@code struct winsize}
     */
    @NotNull
    private static MemorySegment winsize(@NotNull final Arena arena, final int rows, final int columns) {
        final MemorySegment winsize = arena.allocate(LinuxTermios.INSTANCE.winsizeLayout());
        winsize.set(JAVA_SHORT_UNALIGNED, 0, (short) rows);
        winsize.set(JAVA_SHORT_UNALIGNED, 2, (short) columns);
        return winsize;
    }

    /**
     * Invokes a downcall handle with boxed arguments and rethrows what it throws unchecked.
     *
     * @param handle    the handle to invoke; must not be {@code null}
     * @param arguments the arguments, in handle parameter order; must not be {@code null}
     * @return the boxed result, or {@code null} for a {@code void} handle
     * @throws IllegalStateException wrapping a checked throwable
     */
    @Nullable
    private static Object invoke(@NotNull final MethodHandle handle,
                                 @NotNull final Object... arguments) {
        try {
            return handle.invokeWithArguments(arguments);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /**
     * The native bindings of the helper, linked on first use, so that {@link #supported()} works on
     * any platform.
     *
     * @author Erik Pförtner
     */
    @ApiStatus.Internal
    private static final class Native {
        /** The production bindings, reused for {@code write}, {@code read}, {@code poll}, {@code ioctl}. */
        @NotNull
        static final LibC LIBC = new LibC(LinuxTermios.INSTANCE);
        /** The native linker of the running platform. */
        @NotNull
        private static final Linker LINKER = Linker.nativeLinker();
        /** The default lookup, which finds the C library symbols. */
        @NotNull
        private static final SymbolLookup LOOKUP = LINKER.defaultLookup();
        /** The linker option that captures {@code errno} into a call-state segment. */
        @NotNull
        private static final Linker.Option ERRNO = Linker.Option.captureCallState("errno");
        /** {@code int openpty(int *, int *, char *, const struct termios *, const struct winsize *)}. */
        @NotNull
        static final MethodHandle OPENPTY = LINKER.downcallHandle(LOOKUP.findOrThrow("openpty"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS), ERRNO);
        /** {@code int open(const char *, int, ...)}, linked without the variadic mode argument. */
        @NotNull
        static final MethodHandle OPEN = LINKER.downcallHandle(LOOKUP.findOrThrow("open"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT), ERRNO, Linker.Option.firstVariadicArg(2));
        /** {@code int close(int)}. */
        @NotNull
        static final MethodHandle CLOSE = LINKER.downcallHandle(LOOKUP.findOrThrow("close"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT), ERRNO);
        /** {@code void cfmakeraw(struct termios *)}, which reports no error. */
        @NotNull
        static final MethodHandle CFMAKERAW = LINKER.downcallHandle(LOOKUP.findOrThrow("cfmakeraw"),
                FunctionDescriptor.ofVoid(ADDRESS));
        /** {@code int fcntl(int, int, ...)} without a variadic argument, for {@code F_GETFL}. */
        @NotNull
        static final MethodHandle FCNTL_GET = LINKER.downcallHandle(LOOKUP.findOrThrow("fcntl"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT), ERRNO, Linker.Option.firstVariadicArg(2));
        /** {@code int fcntl(int, int, ...)} with one {@code int} variadic argument, for {@code F_SETFL}. */
        @NotNull
        static final MethodHandle FCNTL_SET = LINKER.downcallHandle(LOOKUP.findOrThrow("fcntl"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT), ERRNO,
                Linker.Option.firstVariadicArg(2));

        /** Not instantiated; the class only holds the handles. */
        private Native() {
        }
    }
}
