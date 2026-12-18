package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.Objects;

import static java.lang.foreign.MemoryLayout.PathElement.groupElement;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED;

/**
 * Downcall bindings for the {@code kernel32.dll} console functions the Windows terminal backend
 * calls.
 *
 * <p>The methods mirror the Win32 functions: they return the raw result ({@code BOOL} as
 * {@code 0} for failure, {@code DWORD} results as a signed {@code int} with the same bits) and
 * never throw {@link IOException}. The caller decides what a failure means and reads
 * {@link #lastError(MemorySegment)} only after a failure result, because a successful call does
 * not necessarily reset the captured value.</p>
 *
 * <p>Every handle is linked with {@code Linker.Option.captureCallState("GetLastError")}, so each
 * method takes a call-state segment from {@link #allocateCallState(Arena)} as its first argument.
 * The JVM stores the thread's last error there immediately after the native call; a separate
 * {@code GetLastError} downcall would be unreliable because the JVM itself may make Win32 calls
 * in between. The symbols are looked up in {@code kernel32.dll} explicitly, because the linker's
 * default lookup on Windows covers the C runtime, not {@code kernel32.dll}. Handles are
 * {@code HANDLE} values, never dereferenced, so zero-length segments carry them.</p>
 *
 * <h2>Bindings</h2>
 * <ul>
 *   <li>{@link #getStdHandle(MemorySegment, int)} - the process's standard handles;</li>
 *   <li>{@link #getConsoleMode(MemorySegment, MemorySegment, MemorySegment)} and
 *       {@link #setConsoleMode(MemorySegment, MemorySegment, int)} - console modes;</li>
 *   <li>{@link #getConsoleScreenBufferInfo(MemorySegment, MemorySegment, MemorySegment)} - the
 *       window size;</li>
 *   <li>{@link #getConsoleOutputCp(MemorySegment)} and {@link #setConsoleOutputCp(MemorySegment, int)}
 *       - the output code page;</li>
 *   <li>{@link #waitForSingleObject(MemorySegment, MemorySegment, int)},
 *       {@link #getNumberOfConsoleInputEvents(MemorySegment, MemorySegment, MemorySegment)} and
 *       {@link #readConsoleInputW(MemorySegment, MemorySegment, MemorySegment, int, MemorySegment)} -
 *       timed input;</li>
 *   <li>{@link #writeFile(MemorySegment, MemorySegment, MemorySegment, int, MemorySegment)} -
 *       output.</li>
 * </ul>
 *
 * <h2>Platform</h2>
 * <p>The constructor only succeeds on Windows: elsewhere neither {@code kernel32.dll} nor the
 * {@code GetLastError} capture exists, and it throws {@link IllegalArgumentException}. The class
 * has no static state that depends on the platform, so loading it anywhere is safe.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Instances are immutable after construction and thread-safe. A call-state segment is
 * overwritten by every call that uses it, so concurrent calls must not share one. Linking is a
 * restricted operation: without native access granted ({@code --enable-native-access=ALL-UNNAMED})
 * the JVM warns, or throws {@link IllegalCallerException} when native access is denied.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * Kernel32 kernel32 = new Kernel32();
 * try (Arena arena = Arena.ofConfined()) {
 *     MemorySegment state = kernel32.allocateCallState(arena);
 *     MemorySegment input = kernel32.getStdHandle(state, WindowsConsole.STD_INPUT_HANDLE);
 *     MemorySegment mode = arena.allocate(ValueLayout.JAVA_INT);
 *     if (kernel32.getConsoleMode(state, input, mode) == 0) {
 *         throw Kernel32.failure("GetConsoleMode", "input", kernel32.lastError(state));
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see WindowsConsole
 * @since 0.1.0
 */
@ApiStatus.Internal
final class Kernel32 {

    /**
     * The layout of the call-state segment the linker fills; the platform decides which variables
     * it contains, so the layout is asked for rather than declared. Asking is valid on every
     * platform; only the {@code GetLastError} member is Windows-specific.
     */
    @NotNull
    private static final StructLayout CALL_STATE_LAYOUT = Linker.Option.captureStateLayout();

    /**
     * The byte offset of {@code GetLastError} inside {@link #CALL_STATE_LAYOUT}; an instance field
     * because the member exists only on Windows and a static lookup would fail class
     * initialization elsewhere.
     */
    private final long lastErrorOffset;

    /** {@code HANDLE GetStdHandle(DWORD nStdHandle)}, capturing the last error. */
    @NotNull
    private final MethodHandle getStdHandle;

    /** {@code BOOL GetConsoleMode(HANDLE hConsoleHandle, LPDWORD lpMode)}, capturing the last error. */
    @NotNull
    private final MethodHandle getConsoleMode;

    /** {@code BOOL SetConsoleMode(HANDLE hConsoleHandle, DWORD dwMode)}, capturing the last error. */
    @NotNull
    private final MethodHandle setConsoleMode;

    /**
     * {@code BOOL GetConsoleScreenBufferInfo(HANDLE, PCONSOLE_SCREEN_BUFFER_INFO)}, capturing the
     * last error.
     */
    @NotNull
    private final MethodHandle getConsoleScreenBufferInfo;

    /** {@code UINT GetConsoleOutputCP(void)}, capturing the last error. */
    @NotNull
    private final MethodHandle getConsoleOutputCp;

    /** {@code BOOL SetConsoleOutputCP(UINT wCodePageID)}, capturing the last error. */
    @NotNull
    private final MethodHandle setConsoleOutputCp;

    /** {@code DWORD WaitForSingleObject(HANDLE hHandle, DWORD dwMilliseconds)}, capturing the last error. */
    @NotNull
    private final MethodHandle waitForSingleObject;

    /**
     * {@code BOOL GetNumberOfConsoleInputEvents(HANDLE hConsoleInput, LPDWORD lpNumberOfEvents)},
     * capturing the last error.
     */
    @NotNull
    private final MethodHandle getNumberOfConsoleInputEvents;

    /**
     * {@code BOOL ReadConsoleInputW(HANDLE, PINPUT_RECORD, DWORD nLength, LPDWORD lpNumberOfEventsRead)},
     * capturing the last error.
     */
    @NotNull
    private final MethodHandle readConsoleInputW;

    /**
     * {@code BOOL WriteFile(HANDLE, LPCVOID, DWORD, LPDWORD lpNumberOfBytesWritten, LPOVERLAPPED)},
     * capturing the last error.
     */
    @NotNull
    private final MethodHandle writeFile;

    /**
     * Links every binding against {@code kernel32.dll}.
     *
     * <p>All symbols are looked up and linked eagerly, so a missing symbol or denied native access
     * surfaces here and not in the middle of a terminal operation. The library is looked up in the
     * global arena: {@code kernel32.dll} is loaded into every Windows process for its whole
     * lifetime anyway.</p>
     *
     * @throws IllegalArgumentException         if not running on Windows, where
     *                                          {@code kernel32.dll} cannot be opened and
     *                                          {@code GetLastError} cannot be captured
     * @throws java.util.NoSuchElementException if a symbol is missing from {@code kernel32.dll}
     * @throws IllegalCallerException           if native access is denied
     */
    Kernel32() {
        final Linker linker = Linker.nativeLinker();
        final Linker.Option lastError = Linker.Option.captureCallState("GetLastError");
        final SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
        this.lastErrorOffset = CALL_STATE_LAYOUT.byteOffset(groupElement("GetLastError"));

        this.getStdHandle = linker.downcallHandle(kernel32.findOrThrow("GetStdHandle"),
                FunctionDescriptor.of(ADDRESS, JAVA_INT), lastError);
        this.getConsoleMode = linker.downcallHandle(kernel32.findOrThrow("GetConsoleMode"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS), lastError);
        this.setConsoleMode = linker.downcallHandle(kernel32.findOrThrow("SetConsoleMode"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT), lastError);
        this.getConsoleScreenBufferInfo = linker.downcallHandle(kernel32.findOrThrow("GetConsoleScreenBufferInfo"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS), lastError);
        this.getConsoleOutputCp = linker.downcallHandle(kernel32.findOrThrow("GetConsoleOutputCP"),
                FunctionDescriptor.of(JAVA_INT), lastError);
        this.setConsoleOutputCp = linker.downcallHandle(kernel32.findOrThrow("SetConsoleOutputCP"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT), lastError);
        this.waitForSingleObject = linker.downcallHandle(kernel32.findOrThrow("WaitForSingleObject"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT), lastError);
        this.getNumberOfConsoleInputEvents = linker.downcallHandle(
                kernel32.findOrThrow("GetNumberOfConsoleInputEvents"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS), lastError);
        this.readConsoleInputW = linker.downcallHandle(kernel32.findOrThrow("ReadConsoleInputW"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS), lastError);
        this.writeFile = linker.downcallHandle(kernel32.findOrThrow("WriteFile"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS), lastError);
    }

    /**
     * Allocates a segment that receives the last error of a call.
     *
     * <p>One segment may be passed to any number of consecutive calls on one thread; each call
     * overwrites what the previous one captured. The segment is freed with its arena.</p>
     *
     * @param arena the arena that owns the segment; must not be {@code null}
     * @return a new call-state segment, as large as the platform's capture layout
     * @throws NullPointerException if {@code arena} is {@code null}
     */
    @Contract("_ -> new")
    @NotNull
    MemorySegment allocateCallState(@NotNull final Arena arena) {
        Objects.requireNonNull(arena, "arena");
        return arena.allocate(CALL_STATE_LAYOUT);
    }

    /**
     * Reads the last error captured by the most recent call that used a call-state segment.
     *
     * @param callState a segment from {@link #allocateCallState(Arena)}; must not be {@code null}
     * @return the captured {@code GetLastError} value
     * @throws NullPointerException if {@code callState} is {@code null}
     */
    @Contract(pure = true)
    int lastError(@NotNull final MemorySegment callState) {
        Objects.requireNonNull(callState, "callState");
        return callState.get(JAVA_INT_UNALIGNED, this.lastErrorOffset);
    }

    /**
     * Builds the exception for a failed console call.
     *
     * <p>The exception is returned, not thrown, so that callers can write {@code throw} at the call
     * site and the compiler sees the control flow end there.</p>
     *
     * @param call       the name of the failed Win32 function, for example {@code "SetConsoleMode"};
     *                   must not be {@code null}
     * @param handleName which console handle the call was made on, {@code "input"} or
     *                   {@code "output"}; must not be {@code null}
     * @param lastError  the captured {@code GetLastError} value
     * @return a new exception with the message
     *         {@code "<call> failed on the console <handleName> handle (GetLastError <lastError>)"}
     */
    @Contract(value = "_, _, _ -> new", pure = true)
    @NotNull
    static IOException failure(@NotNull final String call, @NotNull final String handleName,
                               final int lastError) {
        return new IOException(call + " failed on the console " + handleName + " handle (GetLastError "
                + lastError + ")");
    }

    /**
     * Calls {@code HANDLE GetStdHandle(DWORD nStdHandle)}.
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param stdHandle {@link WindowsConsole#STD_INPUT_HANDLE} or
     *                  {@link WindowsConsole#STD_OUTPUT_HANDLE}
     * @return the handle as a zero-length segment; its address is {@code 0} if the process has no
     *         such handle and {@code -1} ({@code INVALID_HANDLE_VALUE}) on failure
     */
    @NotNull
    MemorySegment getStdHandle(@NotNull final MemorySegment callState, final int stdHandle) {
        try {
            return (MemorySegment) this.getStdHandle.invokeExact(callState, stdHandle);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code BOOL GetConsoleMode(HANDLE hConsoleHandle, LPDWORD lpMode)}.
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param handle    a console input or output handle; must not be {@code null}
     * @param modeOut   a native segment of at least 4 bytes receiving the mode; must not be
     *                  {@code null}
     * @return non-zero on success, {@code 0} on failure, for example when the handle is not a
     *         console
     */
    int getConsoleMode(@NotNull final MemorySegment callState, @NotNull final MemorySegment handle,
                       @NotNull final MemorySegment modeOut) {
        try {
            return (int) this.getConsoleMode.invokeExact(callState, handle, modeOut);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code BOOL SetConsoleMode(HANDLE hConsoleHandle, DWORD dwMode)}.
     *
     * <p>On an input handle the console may store the mode even when it reports failure, so a
     * caller restores the previous mode after a failure as well.</p>
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param handle    a console input or output handle; must not be {@code null}
     * @param mode      the mode bits
     * @return non-zero on success, {@code 0} on failure
     */
    int setConsoleMode(@NotNull final MemorySegment callState, @NotNull final MemorySegment handle, final int mode) {
        try {
            return (int) this.setConsoleMode.invokeExact(callState, handle, mode);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code BOOL GetConsoleScreenBufferInfo(HANDLE, PCONSOLE_SCREEN_BUFFER_INFO)}.
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param handle    a console output handle; must not be {@code null}
     * @param info      a native segment of at least {@link WindowsConsole#CONSOLE_SCREEN_BUFFER_INFO}
     *                  bytes; must not be {@code null}
     * @return non-zero on success, {@code 0} on failure
     */
    int getConsoleScreenBufferInfo(@NotNull final MemorySegment callState, @NotNull final MemorySegment handle,
                                   @NotNull final MemorySegment info) {
        try {
            return (int) this.getConsoleScreenBufferInfo.invokeExact(callState, handle, info);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code UINT GetConsoleOutputCP(void)}.
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @return the output code page, or {@code 0} on failure
     */
    int getConsoleOutputCp(@NotNull final MemorySegment callState) {
        try {
            return (int) this.getConsoleOutputCp.invokeExact(callState);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code BOOL SetConsoleOutputCP(UINT wCodePageID)}.
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param codePage  the code page, for example {@link WindowsConsole#CP_UTF8}
     * @return non-zero on success, {@code 0} on failure
     */
    int setConsoleOutputCp(@NotNull final MemorySegment callState, final int codePage) {
        try {
            return (int) this.setConsoleOutputCp.invokeExact(callState, codePage);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code DWORD WaitForSingleObject(HANDLE hHandle, DWORD dwMilliseconds)}.
     *
     * <p>A console input handle is signaled while its input buffer holds at least one record of any
     * kind. The calling thread blocks for up to {@code millis} milliseconds; {@code 0} only checks.
     * Passing {@code -1} ({@code INFINITE}) would wait forever and is never done by this
     * backend.</p>
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param handle    the handle to wait on; must not be {@code null}
     * @param millis    the longest wait in milliseconds, as an unsigned 32-bit value
     * @return {@link WindowsConsole#WAIT_OBJECT_0} when signaled, {@link WindowsConsole#WAIT_TIMEOUT}
     *         after the timeout, {@link WindowsConsole#WAIT_FAILED} on failure
     */
    @Blocking
    int waitForSingleObject(@NotNull final MemorySegment callState, @NotNull final MemorySegment handle,
                            final int millis) {
        try {
            return (int) this.waitForSingleObject.invokeExact(callState, handle, millis);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code BOOL GetNumberOfConsoleInputEvents(HANDLE hConsoleInput, LPDWORD lpNumberOfEvents)}.
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param handle    a console input handle; must not be {@code null}
     * @param countOut  a native segment of at least 4 bytes receiving the number of unread records
     *                  of every kind; must not be {@code null}
     * @return non-zero on success, {@code 0} on failure
     */
    int getNumberOfConsoleInputEvents(@NotNull final MemorySegment callState, @NotNull final MemorySegment handle,
                                      @NotNull final MemorySegment countOut) {
        try {
            return (int) this.getNumberOfConsoleInputEvents.invokeExact(callState, handle, countOut);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code BOOL ReadConsoleInputW(HANDLE, PINPUT_RECORD, DWORD nLength, LPDWORD lpNumberOfEventsRead)}.
     *
     * <p>Reads up to {@code length} records and removes them from the input buffer. On an empty
     * buffer the calling thread blocks until at least one record arrives, so callers check the
     * number of available records first.</p>
     *
     * @param callState the call-state segment receiving the last error; must not be {@code null}
     * @param handle    a console input handle; must not be {@code null}
     * @param records   a native segment of at least {@code length} {@link WindowsConsole#INPUT_RECORD}s;
     *                  must not be {@code null}
     * @param length    the capacity of {@code records} in records
     * @param readOut   a native segment of at least 4 bytes receiving the number of records read;
     *                  must not be {@code null}
     * @return non-zero on success, {@code 0} on failure
     */
    @Blocking
    int readConsoleInputW(@NotNull final MemorySegment callState, @NotNull final MemorySegment handle,
                          @NotNull final MemorySegment records, final int length,
                          @NotNull final MemorySegment readOut) {
        try {
            return (int) this.readConsoleInputW.invokeExact(callState, handle, records, length, readOut);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Calls {@code BOOL WriteFile(HANDLE, LPCVOID, DWORD, LPDWORD, LPOVERLAPPED)} synchronously,
     * with a {@code NULL} {@code lpOverlapped}.
     *
     * <p>On a console the calling thread blocks while output is suspended, for example while the
     * user selects text.</p>
     *
     * @param callState  the call-state segment receiving the last error; must not be {@code null}
     * @param handle     the output handle; must not be {@code null}
     * @param bytes      a native segment holding at least {@code count} bytes; must not be
     *                   {@code null}
     * @param count      the number of bytes to write, as an unsigned 32-bit value
     * @param writtenOut a native segment of at least 4 bytes receiving the number of bytes written;
     *                   required because {@code lpOverlapped} is {@code NULL}; must not be
     *                   {@code null}
     * @return non-zero on success, {@code 0} on failure
     */
    @Blocking
    int writeFile(@NotNull final MemorySegment callState, @NotNull final MemorySegment handle,
                  @NotNull final MemorySegment bytes, final int count, @NotNull final MemorySegment writtenOut) {
        try {
            return (int) this.writeFile.invokeExact(callState, handle, bytes, count, writtenOut, MemorySegment.NULL);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    /**
     * Rethrows what a downcall's {@link MethodHandle#invokeExact} threw.
     *
     * <p>{@code MethodHandle.invokeExact} is declared to throw {@link Throwable} although a downcall
     * throws nothing checked. Unchecked throwables pass through unchanged; anything else would be a
     * JVM contract violation and is wrapped rather than swallowed. The declared return type lets
     * callers write {@code throw rethrow(t)}; the method itself never returns.</p>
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
