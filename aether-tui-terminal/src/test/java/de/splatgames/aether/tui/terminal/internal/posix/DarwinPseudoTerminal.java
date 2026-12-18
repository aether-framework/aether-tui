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
import java.time.Duration;
import java.util.Arrays;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * A Darwin pseudo terminal and native fixtures for the macOS tests.
 *
 * <p>{@link PseudoTerminal} is written against glibc constants and {@link LinuxTermios}, so the
 * Darwin tests get their own helper. The pair comes from Apple Libc {@code openpty}, which opens
 * both sides with {@code O_NOCTTY}: the slave never becomes the JVM's controlling terminal, so
 * changing its mode cannot stop the build with {@code SIGTTOU}. The slave plays the application's
 * terminal, the master plays the terminal emulator.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
final class DarwinPseudoTerminal implements AutoCloseable {

    // _IOW('t', 103, struct winsize) = 0x80000000 | 8 << 16 | 't' << 8 | 103. The long literal is
    // essential: (long) 0x80087467 sign-extends to 0xffffffff80087467, which the kernel's exact
    // unsigned long request switch does not recognize.
    private static final long TIOCSWINSZ = 0x80087467L;

    private final int masterFd;
    private final int slaveFd;
    private boolean masterClosed;
    private boolean slaveClosed;

    private DarwinPseudoTerminal(final int masterFd, final int slaveFd) {
        this.masterFd = masterFd;
        this.slaveFd = slaveFd;
    }

    @Contract("_, _ -> new")
    @NotNull
    static DarwinPseudoTerminal open(final int rows, final int columns) throws IOException {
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
            return new DarwinPseudoTerminal(master.get(JAVA_INT, 0), slave.get(JAVA_INT, 0));
        }
    }

    @Contract(pure = true)
    int masterFd() {
        return this.masterFd;
    }

    @Contract(pure = true)
    int slaveFd() {
        return this.slaveFd;
    }

    void writeToMaster(@NotNull final byte[] bytes) throws IOException {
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

    @NotNull
    byte[] readFromMaster(@Range(from = 0, to = Integer.MAX_VALUE) final int max,
                          @NotNull final Duration timeout) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final PosixAbi abi = DarwinTermios.INSTANCE;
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
            final MemorySegment buffer = arena.allocate(Math.max(1, max));
            final long n = Native.LIBC.read(state, this.masterFd, buffer, max);
            if (n == -1) {
                throw LibC.failure("read", this.masterFd, LibC.errno(state));
            }
            return Arrays.copyOf(buffer.toArray(JAVA_BYTE), (int) n);
        }
    }

    void resize(final int rows, final int columns) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment winsize = winsize(arena, rows, columns);
            if (Native.LIBC.ioctl(state, this.slaveFd, TIOCSWINSZ, winsize) == -1) {
                throw LibC.failure("ioctl(TIOCSWINSZ)", this.slaveFd, LibC.errno(state));
            }
        }
    }

    @NotNull
    byte[] slaveTermios() throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment termios = arena.allocate(DarwinTermios.INSTANCE.termiosLayout());
            if (Native.LIBC.tcgetattr(state, this.slaveFd, termios) == -1) {
                throw LibC.failure("tcgetattr", this.slaveFd, LibC.errno(state));
            }
            return termios.toArray(JAVA_BYTE);
        }
    }

    void closeMaster() {
        if (!this.masterClosed) {
            this.masterClosed = true;
            closeFd(this.masterFd);
        }
    }

    @Override
    public void close() {
        closeMaster();
        if (!this.slaveClosed) {
            this.slaveClosed = true;
            closeFd(this.slaveFd);
        }
    }

    @NotNull
    static int[] pipe() throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            final MemorySegment fds = arena.allocate(JAVA_INT, 2);
            if ((int) invoke(Native.PIPE, state, fds) == -1) {
                throw LibC.failure("pipe", -1, LibC.errno(state));
            }
            return new int[] {fds.getAtIndex(JAVA_INT, 0), fds.getAtIndex(JAVA_INT, 1)};
        }
    }

    static void closeFd(final int fd) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = Native.LIBC.allocateCallState(arena);
            if ((int) invoke(Native.CLOSE, state, fd) == -1) {
                throw new IllegalStateException(LibC.failure("close", fd, LibC.errno(state)).getMessage());
            }
        }
    }

    static void cfmakeraw(@NotNull final MemorySegment termios) {
        invoke(Native.CFMAKERAW, termios);
    }

    static long cfgetispeed(@NotNull final MemorySegment termios) {
        return (long) invoke(Native.CFGETISPEED, termios);
    }

    static long cfgetospeed(@NotNull final MemorySegment termios) {
        return (long) invoke(Native.CFGETOSPEED, termios);
    }

    static int cfsetispeed(@NotNull final MemorySegment termios, final long speed) {
        return (int) invoke(Native.CFSETISPEED, termios, speed);
    }

    static int cfsetospeed(@NotNull final MemorySegment termios, final long speed) {
        return (int) invoke(Native.CFSETOSPEED, termios, speed);
    }

    @NotNull
    private static MemorySegment winsize(@NotNull final Arena arena, final int rows, final int columns) {
        final MemorySegment winsize = arena.allocate(DarwinTermios.INSTANCE.winsizeLayout());
        winsize.set(JAVA_SHORT_UNALIGNED, 0, (short) rows);
        winsize.set(JAVA_SHORT_UNALIGNED, 2, (short) columns);
        return winsize;
    }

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

    // Linked on first use only: JUnit loads a class disabled by @EnabledOnOs as well, and nothing
    // may be linked against glibc on a Linux host, where these Darwin descriptors do not apply.
    private static final class Native {
        @NotNull
        static final LibC LIBC = new LibC(DarwinTermios.INSTANCE);
        @NotNull
        private static final Linker LINKER = Linker.nativeLinker();
        @NotNull
        private static final SymbolLookup LOOKUP = LINKER.defaultLookup();
        @NotNull
        private static final Linker.Option ERRNO = Linker.Option.captureCallState("errno");
        @NotNull
        static final MethodHandle OPENPTY = LINKER.downcallHandle(LOOKUP.findOrThrow("openpty"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS), ERRNO);
        @NotNull
        static final MethodHandle CLOSE = LINKER.downcallHandle(LOOKUP.findOrThrow("close"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT), ERRNO);
        @NotNull
        static final MethodHandle PIPE = LINKER.downcallHandle(LOOKUP.findOrThrow("pipe"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS), ERRNO);
        @NotNull
        static final MethodHandle CFMAKERAW = LINKER.downcallHandle(LOOKUP.findOrThrow("cfmakeraw"),
                FunctionDescriptor.ofVoid(ADDRESS));
        @NotNull
        static final MethodHandle CFGETISPEED = LINKER.downcallHandle(LOOKUP.findOrThrow("cfgetispeed"),
                FunctionDescriptor.of(JAVA_LONG, ADDRESS));
        @NotNull
        static final MethodHandle CFGETOSPEED = LINKER.downcallHandle(LOOKUP.findOrThrow("cfgetospeed"),
                FunctionDescriptor.of(JAVA_LONG, ADDRESS));
        @NotNull
        static final MethodHandle CFSETISPEED = LINKER.downcallHandle(LOOKUP.findOrThrow("cfsetispeed"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG));
        @NotNull
        static final MethodHandle CFSETOSPEED = LINKER.downcallHandle(LOOKUP.findOrThrow("cfsetospeed"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG));

        private Native() {
        }
    }
}
