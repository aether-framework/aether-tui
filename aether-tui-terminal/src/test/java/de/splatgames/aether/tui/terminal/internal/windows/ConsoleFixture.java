package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * The attached Windows console, opened independently of the code under test through
 * {@code CONIN$} and {@code CONOUT$}, so tests can observe and set console modes, the output code
 * page, the input buffer and screen contents.
 *
 * <p>{@code CONIN$}/{@code CONOUT$} are used instead of {@code GetStdHandle} because a forked test
 * JVM gets pipes as standard handles while it may still own a (window-less) console. Its own
 * {@code kernel32.dll} bindings are linked lazily in a nested holder class, so the fixture class
 * can be loaded on any platform and {@link #available()} returns {@code false} off Windows without
 * linking anything. {@link #close()} puts back the input mode, output mode and code page captured
 * in {@link #open()}, discards pending input and closes both handles.</p>
 */
@ApiStatus.Internal
final class ConsoleFixture implements AutoCloseable {

    private static final int GENERIC_READ = 0x8000_0000;
    private static final int GENERIC_WRITE = 0x4000_0000;
    private static final int FILE_SHARE_READ = 0x0000_0001;
    private static final int FILE_SHARE_WRITE = 0x0000_0002;
    private static final int OPEN_EXISTING = 3;

    @NotNull
    private final Kernel32 kernel32;
    @NotNull
    private final MemorySegment input;
    @NotNull
    private final MemorySegment output;
    private final int originalInputMode;
    private final int originalOutputMode;
    private final int originalCodePage;
    private boolean inputInvalidated;
    private boolean outputInvalidated;

    private ConsoleFixture(@NotNull final Kernel32 kernel32, @NotNull final MemorySegment input,
                           @NotNull final MemorySegment output) {
        this.kernel32 = kernel32;
        this.input = input;
        this.output = output;
        this.originalInputMode = modeOf(input);
        this.originalOutputMode = modeOf(output);
        this.originalCodePage = codePage();
    }

    static boolean available() {
        if (!System.getProperty("os.name", "").startsWith("Windows")) {
            return false;
        }
        final MemorySegment in = Bindings.createFile("CONIN$");
        final MemorySegment out = Bindings.createFile("CONOUT$");
        try {
            return !WindowsConsole.isMissingHandle(in) && !WindowsConsole.isMissingHandle(out)
                    && Bindings.tryMode(in) && Bindings.tryMode(out);
        } finally {
            Bindings.closeHandle(in);
            Bindings.closeHandle(out);
        }
    }

    @NotNull
    static ConsoleFixture open() {
        final MemorySegment in = Bindings.createFile("CONIN$");
        final MemorySegment out = Bindings.createFile("CONOUT$");
        if (WindowsConsole.isMissingHandle(in) || WindowsConsole.isMissingHandle(out)) {
            Bindings.closeHandle(in);
            Bindings.closeHandle(out);
            throw new IllegalStateException("CONIN$ or CONOUT$ could not be opened");
        }
        try {
            return new ConsoleFixture(new Kernel32(), in, out);
        } catch (RuntimeException failure) {
            Bindings.closeHandle(in);
            Bindings.closeHandle(out);
            throw failure;
        }
    }

    @Contract(pure = true)
    @NotNull
    Kernel32 kernel32() {
        return this.kernel32;
    }

    @Contract(pure = true)
    @NotNull
    MemorySegment input() {
        return this.input;
    }

    @Contract(pure = true)
    @NotNull
    MemorySegment output() {
        return this.output;
    }

    int inputMode() {
        return modeOf(this.input);
    }

    void setInputMode(final int mode) {
        setModeOf(this.input, mode);
    }

    int outputMode() {
        return modeOf(this.output);
    }

    void setOutputMode(final int mode) {
        setModeOf(this.output, mode);
    }

    int codePage() {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            final int codePage = this.kernel32.getConsoleOutputCp(state);
            if (codePage == 0) {
                throw new IllegalStateException("GetConsoleOutputCP failed: " + this.kernel32.lastError(state));
            }
            return codePage;
        }
    }

    void setCodePage(final int codePage) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            if (this.kernel32.setConsoleOutputCp(state, codePage) == 0) {
                throw new IllegalStateException("SetConsoleOutputCP failed: " + this.kernel32.lastError(state));
            }
        }
    }

    int pendingEvents() {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            final MemorySegment count = arena.allocate(JAVA_INT);
            if (this.kernel32.getNumberOfConsoleInputEvents(state, this.input, count) == 0) {
                throw new IllegalStateException("GetNumberOfConsoleInputEvents failed: "
                        + this.kernel32.lastError(state));
            }
            return count.get(JAVA_INT, 0);
        }
    }

    void flush() {
        if (Bindings.call(Bindings.FLUSH_CONSOLE_INPUT_BUFFER, this.input) == 0) {
            throw new IllegalStateException("FlushConsoleInputBuffer failed");
        }
    }

    // All records go into one WriteConsoleInputW call: single-record writes may be coalesced by
    // the console into one record with a repeat count.
    void inject(@NotNull final MemorySegment records, final int count) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment nativeRecords = arena.allocate(20L * count, 4);
            MemorySegment.copy(records, 0, nativeRecords, 0, 20L * count);
            final MemorySegment written = arena.allocate(JAVA_INT);
            if (Bindings.writeConsoleInput(this.input, nativeRecords, count, written) == 0) {
                throw new IllegalStateException("WriteConsoleInputW failed");
            }
            if (written.get(JAVA_INT, 0) != count) {
                throw new IllegalStateException(
                        "WriteConsoleInputW wrote " + written.get(JAVA_INT, 0) + " of " + count);
            }
        }
    }

    @NotNull
    Cursor cursor() {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment info = screenBufferInfo(arena);
            return new Cursor(info.get(JAVA_SHORT_UNALIGNED, 4), info.get(JAVA_SHORT_UNALIGNED, 6));
        }
    }

    int windowRows() {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment info = screenBufferInfo(arena);
            return info.get(JAVA_SHORT_UNALIGNED, 16) - info.get(JAVA_SHORT_UNALIGNED, 12) + 1;
        }
    }

    int windowColumns() {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment info = screenBufferInfo(arena);
            return info.get(JAVA_SHORT_UNALIGNED, 14) - info.get(JAVA_SHORT_UNALIGNED, 10) + 1;
        }
    }

    @NotNull
    String readScreen(final int x, final int y, final int n) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment chars = arena.allocate(JAVA_CHAR, n);
            final MemorySegment coord = arena.allocate(Bindings.COORD);
            coord.set(JAVA_SHORT, 0, (short) x);
            coord.set(JAVA_SHORT, 2, (short) y);
            final MemorySegment read = arena.allocate(JAVA_INT);
            if (Bindings.readConsoleOutputCharacter(this.output, chars, n, coord, read) == 0) {
                throw new IllegalStateException("ReadConsoleOutputCharacterW failed");
            }
            return new String(chars.toArray(JAVA_CHAR), 0, read.get(JAVA_INT, 0));
        }
    }

    // Closes one handle directly, without restoring its mode, leaving the field holding a now
    // invalid handle value: any later Win32 call on it fails with ERROR_INVALID_HANDLE. Used to
    // force a real SetConsoleMode/SetConsoleOutputCP failure so restore-on-failure code paths run
    // against the real console instead of only against handles that always succeed. A fixture used
    // this way must not have close() called on it afterward; the test closes the surviving handle
    // itself with closeSurvivingHandles(). The invalidated flag lets closeSurvivingHandles() tell
    // which handles are still open, so it never closes an already-freed handle value a second
    // time: Windows can hand that same value to an unrelated handle created in between, and a
    // second CloseHandle on it would close that unrelated object instead of failing harmlessly.
    void invalidateInputHandle() {
        Bindings.closeHandle(this.input);
        this.inputInvalidated = true;
    }

    void invalidateOutputHandle() {
        Bindings.closeHandle(this.output);
        this.outputInvalidated = true;
    }

    // Closes whichever of the two handles was not already invalidated by the methods above; the
    // counterpart to invalidateInputHandle()/invalidateOutputHandle() for a fixture whose regular
    // close() can no longer run its mode restores. Never closes a handle already invalidated.
    void closeSurvivingHandles() {
        if (!this.inputInvalidated) {
            Bindings.closeHandle(this.input);
        }
        if (!this.outputInvalidated) {
            Bindings.closeHandle(this.output);
        }
    }

    @Override
    public void close() {
        try {
            setInputMode(this.originalInputMode);
            setOutputMode(this.originalOutputMode);
            setCodePage(this.originalCodePage);
            flush();
        } finally {
            Bindings.closeHandle(this.input);
            Bindings.closeHandle(this.output);
        }
    }

    @NotNull
    private MemorySegment screenBufferInfo(@NotNull final Arena arena) {
        final MemorySegment state = this.kernel32.allocateCallState(arena);
        final MemorySegment info = arena.allocate(22, 2);
        if (this.kernel32.getConsoleScreenBufferInfo(state, this.output, info) == 0) {
            throw new IllegalStateException("GetConsoleScreenBufferInfo failed: " + this.kernel32.lastError(state));
        }
        return info;
    }

    private int modeOf(@NotNull final MemorySegment handle) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            final MemorySegment mode = arena.allocate(JAVA_INT);
            if (this.kernel32.getConsoleMode(state, handle, mode) == 0) {
                throw new IllegalStateException("GetConsoleMode failed: " + this.kernel32.lastError(state));
            }
            return mode.get(JAVA_INT, 0);
        }
    }

    private void setModeOf(@NotNull final MemorySegment handle, final int mode) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = this.kernel32.allocateCallState(arena);
            if (this.kernel32.setConsoleMode(state, handle, mode) == 0) {
                throw new IllegalStateException("SetConsoleMode(0x" + Integer.toHexString(mode) + ") failed: "
                        + this.kernel32.lastError(state));
            }
        }
    }

    record Cursor(int x, int y) {
    }

    // Linked on first use only, so that loading ConsoleFixture on a non-Windows JVM links nothing.
    private static final class Bindings {

        @NotNull
        private static final StructLayout COORD = MemoryLayout.structLayout(
                JAVA_SHORT.withName("X"), JAVA_SHORT.withName("Y"));

        @NotNull
        private static final Linker LINKER = Linker.nativeLinker();

        @NotNull
        private static final SymbolLookup KERNEL32 =
                SymbolLookup.libraryLookup("kernel32.dll", Arena.global());

        @NotNull
        private static final MethodHandle CREATE_FILE_W = LINKER.downcallHandle(
                KERNEL32.findOrThrow("CreateFileW"),
                FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS));

        @NotNull
        private static final MethodHandle CLOSE_HANDLE = LINKER.downcallHandle(
                KERNEL32.findOrThrow("CloseHandle"), FunctionDescriptor.of(JAVA_INT, ADDRESS));

        @NotNull
        private static final MethodHandle FLUSH_CONSOLE_INPUT_BUFFER = LINKER.downcallHandle(
                KERNEL32.findOrThrow("FlushConsoleInputBuffer"), FunctionDescriptor.of(JAVA_INT, ADDRESS));

        @NotNull
        private static final MethodHandle GET_CONSOLE_MODE = LINKER.downcallHandle(
                KERNEL32.findOrThrow("GetConsoleMode"), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

        @NotNull
        private static final MethodHandle WRITE_CONSOLE_INPUT_W = LINKER.downcallHandle(
                KERNEL32.findOrThrow("WriteConsoleInputW"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS));

        @NotNull
        private static final MethodHandle READ_CONSOLE_OUTPUT_CHARACTER_W = LINKER.downcallHandle(
                KERNEL32.findOrThrow("ReadConsoleOutputCharacterW"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, COORD, ADDRESS));

        private Bindings() {
        }

        @NotNull
        static MemorySegment createFile(@NotNull final String name) {
            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment path = arena.allocateFrom(name, StandardCharsets.UTF_16LE);
                return (MemorySegment) CREATE_FILE_W.invokeExact(path, GENERIC_READ | GENERIC_WRITE,
                        FILE_SHARE_READ | FILE_SHARE_WRITE, MemorySegment.NULL, OPEN_EXISTING, 0,
                        MemorySegment.NULL);
            } catch (Throwable t) {
                throw propagate(t);
            }
        }

        static void closeHandle(@NotNull final MemorySegment handle) {
            if (!WindowsConsole.isMissingHandle(handle)) {
                call(CLOSE_HANDLE, handle);
            }
        }

        static boolean tryMode(@NotNull final MemorySegment handle) {
            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment mode = arena.allocate(JAVA_INT);
                return (int) GET_CONSOLE_MODE.invokeExact(handle, mode) != 0;
            } catch (Throwable t) {
                throw propagate(t);
            }
        }

        static int call(@NotNull final MethodHandle handleFunction, @NotNull final MemorySegment handle) {
            try {
                return (int) handleFunction.invokeExact(handle);
            } catch (Throwable t) {
                throw propagate(t);
            }
        }

        static int writeConsoleInput(@NotNull final MemorySegment handle, @NotNull final MemorySegment records,
                                     final int count, @NotNull final MemorySegment written) {
            try {
                return (int) WRITE_CONSOLE_INPUT_W.invokeExact(handle, records, count, written);
            } catch (Throwable t) {
                throw propagate(t);
            }
        }

        static int readConsoleOutputCharacter(@NotNull final MemorySegment handle, @NotNull final MemorySegment chars,
                                              final int length, @NotNull final MemorySegment coord,
                                              @NotNull final MemorySegment read) {
            try {
                return (int) READ_CONSOLE_OUTPUT_CHARACTER_W.invokeExact(handle, chars, length, coord, read);
            } catch (Throwable t) {
                throw propagate(t);
            }
        }

        @NotNull
        private static RuntimeException propagate(@NotNull final Throwable t) {
            if (t instanceof RuntimeException runtime) {
                return runtime;
            }
            if (t instanceof Error error) {
                throw error;
            }
            return new IllegalStateException(t);
        }
    }
}
