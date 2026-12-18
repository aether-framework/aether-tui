package de.splatgames.aether.tui.terminal.internal.posix;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Objects;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Downcall bindings for the C library functions the POSIX terminal backend calls.
 *
 * <p>All handles, the {@code errno} capture and the checked-exception plumbing of
 * {@link MethodHandle#invokeExact} live in this one class, shared by the provider, the raw-mode
 * handle and the channel. The methods deliberately mirror the C functions: they return the raw C
 * result and never throw {@link IOException}. The caller decides what a failure means and reads
 * {@link #errno(MemorySegment)} only after the failure result that call's own documentation
 * names ({@code -1} for every binding except {@link #isatty(MemorySegment, int)}, which reports
 * failure as {@code 0}), because the captured value is not reset by a successful call and is
 * then stale.</p>
 *
 * <p>Every handle is linked with {@code Linker.Option.captureCallState("errno")}, so each method
 * takes a call-state segment from {@link #allocateCallState(Arena)} as its first argument; the
 * JVM stores {@code errno} there immediately after the native call, before Java code can
 * overwrite it. {@code ioctl} is variadic in C and is linked with
 * {@code Linker.Option.firstVariadicArg(2)}: a platform that passes variadic arguments differently
 * from fixed ones would otherwise receive the argument in the wrong place.</p>
 *
 * <h2>Bindings</h2>
 * <ul>
 *   <li>{@link #isatty(MemorySegment, int)} - is a descriptor a terminal;</li>
 *   <li>{@link #tcgetattr(MemorySegment, int, MemorySegment)} and
 *       {@link #tcsetattr(MemorySegment, int, int, MemorySegment)} - read and write the input
 *       mode;</li>
 *   <li>{@link #ioctl(MemorySegment, int, long, MemorySegment)} - query the window size;</li>
 *   <li>{@link #poll(MemorySegment, MemorySegment, long, int)} - wait for readiness;</li>
 *   <li>{@link #read(MemorySegment, int, MemorySegment, long)} and
 *       {@link #write(MemorySegment, int, MemorySegment, long)} - move bytes.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Instances are immutable after construction and thread-safe. A call-state segment is
 * overwritten by every call that uses it, so concurrent calls must not share one. Linking is a
 * restricted operation: without native access granted
 * ({@code --enable-native-access=ALL-UNNAMED}) the JVM warns, or throws
 * {@link IllegalCallerException} when native access is denied.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * LibC libc = new LibC(LinuxTermios.INSTANCE);
 * try (Arena arena = Arena.ofConfined()) {
 *     MemorySegment state = libc.allocateCallState(arena);
 *     if (libc.isatty(state, 0) != 1) {
 *         throw LibC.failure("isatty", 0, LibC.errno(state));
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see PosixAbi
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class LibC {

    /**
     * The layout of the call-state segment the linker fills; the platform decides which
     * variables it contains, so the layout is asked for rather than declared.
     */
    @NotNull
    private static final StructLayout CALL_STATE_LAYOUT = Linker.Option.captureStateLayout();

    /**
     * The byte offset of {@code errno} inside {@link #CALL_STATE_LAYOUT}, computed once so that
     * {@link #errno(MemorySegment)} is a single memory read.
     */
    private static final long ERRNO_OFFSET =
            CALL_STATE_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("errno"));

    /** The downcall handle of {@code int isatty(int)}, capturing {@code errno}. */
    @NotNull
    private final MethodHandle isatty;

    /** The downcall handle of {@code int tcgetattr(int, struct termios *)}, capturing {@code errno}. */
    @NotNull
    private final MethodHandle tcgetattr;

    /**
     * The downcall handle of {@code int tcsetattr(int, int, const struct termios *)}, capturing
     * {@code errno}.
     */
    @NotNull
    private final MethodHandle tcsetattr;

    /**
     * The downcall handle of {@code int ioctl(int, unsigned long, ...)} with one variadic pointer
     * argument, capturing {@code errno}.
     */
    @NotNull
    private final MethodHandle ioctl;

    /**
     * The downcall handle of {@code int poll(struct pollfd *, nfds_t, int)}, capturing
     * {@code errno}, adapted so that {@code nfds} is always passed as a Java {@code long}.
     */
    @NotNull
    private final MethodHandle poll;

    /** The downcall handle of {@code ssize_t read(int, void *, size_t)}, capturing {@code errno}. */
    @NotNull
    private final MethodHandle read;

    /** The downcall handle of {@code ssize_t write(int, const void *, size_t)}, capturing {@code errno}. */
    @NotNull
    private final MethodHandle write;

    /**
     * Links every binding against the process's default C library.
     *
     * <p>All symbols are looked up and linked eagerly, so a missing symbol or denied native access
     * surfaces here and not in the middle of a terminal operation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * LibC libc = new LibC(LinuxTermios.INSTANCE);
     * }</pre>
     *
     * @param abi the platform facts, used for the width of {@code nfds_t}; must not be
     *            {@code null}
     * @throws NullPointerException             if {@code abi} is {@code null}
     * @throws java.util.NoSuchElementException if a symbol is missing from the C library
     * @throws IllegalCallerException           if native access is denied
     */
    public LibC(@NotNull final PosixAbi abi) {
        Objects.requireNonNull(abi, "abi");
        final Linker linker = Linker.nativeLinker();
        final SymbolLookup libc = linker.defaultLookup();
        final Linker.Option errno = Linker.Option.captureCallState("errno");

        this.isatty = linker.downcallHandle(libc.findOrThrow("isatty"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT), errno);
        this.tcgetattr = linker.downcallHandle(libc.findOrThrow("tcgetattr"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS), errno);
        this.tcsetattr = linker.downcallHandle(libc.findOrThrow("tcsetattr"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS), errno);
        this.ioctl = linker.downcallHandle(libc.findOrThrow("ioctl"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_LONG, ADDRESS),
                errno, Linker.Option.firstVariadicArg(2));
        final MethodHandle nativePoll = linker.downcallHandle(libc.findOrThrow("poll"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, abi.nfdsLayout(), JAVA_INT), errno);
        // nfds_t differs in width between C libraries; callers always pass a long.
        this.poll = MethodHandles.explicitCastArguments(nativePoll, MethodType.methodType(
                int.class, MemorySegment.class, MemorySegment.class, long.class, int.class));
        this.read = linker.downcallHandle(libc.findOrThrow("read"),
                FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG), errno);
        this.write = linker.downcallHandle(libc.findOrThrow("write"),
                FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG), errno);
    }

    /**
     * Allocates a segment that receives the {@code errno} of a call.
     *
     * <p>One segment may be passed to any number of consecutive calls; each call overwrites what
     * the previous one captured. The segment is freed with its arena.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (Arena arena = Arena.ofConfined()) {
     *     MemorySegment state = libc.allocateCallState(arena);
     *     // pass state to every call made inside this arena
     * }
     * }</pre>
     *
     * @param arena the arena that owns the segment; must not be {@code null}
     * @return a new call-state segment, as large as the platform's capture layout
     * @throws NullPointerException if {@code arena} is {@code null}
     */
    @Contract("_ -> new")
    @NotNull
    public MemorySegment allocateCallState(@NotNull final Arena arena) {
        Objects.requireNonNull(arena, "arena");
        return arena.allocate(CALL_STATE_LAYOUT);
    }

    /**
     * Reads the {@code errno} captured by the last call that used a call-state segment.
     *
     * <p>Meaningful only when that call reported failure, as documented on the call itself:
     * {@code -1} for every binding except {@link #isatty(MemorySegment, int)}, which reports
     * failure as {@code 0}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (libc.tcgetattr(state, fd, termios) == -1) {
     *     int errno = LibC.errno(state);
     * }
     * }</pre>
     *
     * @param callState a segment from {@link #allocateCallState(Arena)}; must not be {@code null}
     * @return the captured error number
     * @throws NullPointerException if {@code callState} is {@code null}
     */
    @Contract(pure = true)
    public static int errno(@NotNull final MemorySegment callState) {
        Objects.requireNonNull(callState, "callState");
        return callState.get(JAVA_INT_UNALIGNED, ERRNO_OFFSET);
    }

    /**
     * Calls {@code int isatty(int fd)}.
     *
     * @param callState the call-state segment receiving {@code errno}; must not be {@code null}
     * @param fd        the file descriptor to test
     * @return {@code 1} if {@code fd} is a terminal, otherwise {@code 0} (with {@code errno} set)
     */
    public int isatty(@NotNull final MemorySegment callState, final int fd) {
        try {
            return (int) this.isatty.invokeExact(callState, fd);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code int tcgetattr(int fd, struct termios *termios)}.
     *
     * @param callState the call-state segment receiving {@code errno}; must not be {@code null}
     * @param fd        the terminal file descriptor
     * @param termios   a native segment of at least {@link PosixAbi#termiosLayout()} bytes; must not
     *                  be {@code null}
     * @return {@code 0} on success, {@code -1} on failure
     */
    public int tcgetattr(@NotNull final MemorySegment callState, final int fd, @NotNull final MemorySegment termios) {
        try {
            return (int) this.tcgetattr.invokeExact(callState, fd, termios);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code int tcsetattr(int fd, int optionalActions, const struct termios *termios)}.
     *
     * <p>A {@code 0} result means at least one requested change was applied, not necessarily all
     * of them; verify by reading the settings back.</p>
     *
     * @param callState       the call-state segment receiving {@code errno}; must not be
     *                        {@code null}
     * @param fd              the terminal file descriptor
     * @param optionalActions when the change takes effect, for example {@link PosixAbi#tcsaNow()}
     * @param termios         a native segment holding the settings; must not be {@code null}
     * @return {@code 0} on success, {@code -1} on failure
     */
    public int tcsetattr(@NotNull final MemorySegment callState, final int fd, final int optionalActions,
                         @NotNull final MemorySegment termios) {
        try {
            return (int) this.tcsetattr.invokeExact(callState, fd, optionalActions, termios);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code int ioctl(int fd, unsigned long request, void *argument)}.
     *
     * @param callState the call-state segment receiving {@code errno}; must not be {@code null}
     * @param fd        the file descriptor
     * @param request   the request number, for example {@link PosixAbi#tiocgwinsz()}
     * @param argument  a native segment the request reads or fills; must not be {@code null}
     * @return the request-specific result, {@code -1} on failure
     */
    public int ioctl(@NotNull final MemorySegment callState, final int fd, final long request,
                     @NotNull final MemorySegment argument) {
        try {
            return (int) this.ioctl.invokeExact(callState, fd, request, argument);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code int poll(struct pollfd *fds, nfds_t nfds, int timeout)}.
     *
     * <p>The calling thread blocks in the kernel for up to {@code timeoutMillis}, or until a
     * descriptor becomes ready or a signal interrupts the wait.</p>
     *
     * @param callState     the call-state segment receiving {@code errno}; must not be {@code null}
     * @param fds           a native array of {@code nfds} {@link PosixAbi#pollfdLayout()} structs;
     *                      must not be {@code null}
     * @param nfds          the number of structs
     * @param timeoutMillis the longest wait in milliseconds; {@code 0} returns immediately,
     *                      {@code -1} waits indefinitely
     * @return the number of structs with non-zero returned events, {@code 0} on timeout,
     *         {@code -1} on failure
     */
    @Blocking
    public int poll(@NotNull final MemorySegment callState, @NotNull final MemorySegment fds, final long nfds,
                    final int timeoutMillis) {
        try {
            return (int) this.poll.invokeExact(callState, fds, nfds, timeoutMillis);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code ssize_t read(int fd, void *buffer, size_t count)}.
     *
     * <p>On a blocking descriptor with no input available the calling thread blocks until input
     * arrives.</p>
     *
     * @param callState the call-state segment receiving {@code errno}; must not be {@code null}
     * @param fd        the file descriptor
     * @param buffer    a native segment of at least {@code count} bytes; must not be {@code null}
     * @param count     the maximum number of bytes to read
     * @return the number of bytes read, {@code 0} at end of file, {@code -1} on failure
     */
    @Blocking
    public long read(@NotNull final MemorySegment callState, final int fd, @NotNull final MemorySegment buffer,
                     final long count) {
        try {
            return (long) this.read.invokeExact(callState, fd, buffer, count);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code ssize_t write(int fd, const void *buffer, size_t count)}.
     *
     * <p>On a blocking descriptor whose output buffer is full the calling thread blocks until
     * there is room.</p>
     *
     * @param callState the call-state segment receiving {@code errno}; must not be {@code null}
     * @param fd        the file descriptor
     * @param buffer    a native segment holding at least {@code count} bytes; must not be
     *                  {@code null}
     * @param count     the number of bytes to write
     * @return the number of bytes written, possibly fewer than {@code count}; {@code -1} on failure
     */
    @Blocking
    public long write(@NotNull final MemorySegment callState, final int fd, @NotNull final MemorySegment buffer,
                      final long count) {
        try {
            return (long) this.write.invokeExact(callState, fd, buffer, count);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Builds the exception for a failed call.
     *
     * <p>The exception is returned, not thrown, so that callers can write {@code throw} at the
     * call site and the compiler sees the control flow end there.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (libc.tcsetattr(state, fd, abi.tcsaNow(), termios) == -1) {
     *     throw LibC.failure("tcsetattr", fd, LibC.errno(state));
     * }
     * }</pre>
     *
     * @param call  the name of the failed call, for example {@code "tcgetattr"}; must not be
     *              {@code null}
     * @param fd    the file descriptor the call was made on
     * @param errno the error number the call reported
     * @return a new exception with the message
     *         {@code "<call> failed on file descriptor <fd> (errno <errno>)"}
     */
    @Contract(value = "_, _, _ -> new", pure = true)
    @NotNull
    public static IOException failure(@NotNull final String call, final int fd, final int errno) {
        return new IOException(call + " failed on file descriptor " + fd + " (errno " + errno + ")");
    }

    /**
     * Rethrows what a downcall's {@link MethodHandle#invokeExact} threw.
     *
     * <p>{@code MethodHandle.invokeExact} is declared to throw {@link Throwable} although a
     * downcall throws nothing checked. Unchecked throwables pass through unchanged; anything else
     * would be a JVM contract violation and is wrapped rather than swallowed. The declared return
     * type lets callers write {@code throw rethrow(t)}, so the compiler knows the method ends
     * there; the method itself never returns.</p>
     *
     * @param t the throwable caught around {@code invokeExact}; must not be {@code null}
     * @return never returns normally
     * @throws RuntimeException      {@code t} itself, if it is a {@link RuntimeException}
     * @throws Error                 {@code t} itself, if it is an {@link Error}
     * @throws IllegalStateException wrapping {@code t}, if it is a checked exception
     */
    @Contract("_ -> fail")
    @NotNull
    private static RuntimeException rethrow(@NotNull final Throwable t) {
        if (t instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (t instanceof Error error) {
            throw error;
        }
        throw new IllegalStateException("downcall threw a checked exception", t);
    }
}
