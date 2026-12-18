package de.splatgames.aether.tui.terminal.internal.windows;

import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.time.Duration;
import java.util.Objects;

import static java.lang.foreign.MemoryLayout.PathElement.groupElement;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * The Windows console facts the backend depends on: constants, struct layouts and the pure
 * arithmetic over them.
 *
 * <p>Everything here is plain data or a pure function, so it is tested on any operating system
 * without a single native call. Constant values are copied from the Windows SDK headers as
 * published by the mingw-w64 project ({@code consoleapi.h}, {@code wincontypes.h},
 * {@code winbase.h}, {@code winnt.h}, {@code winerror.h}, {@code winnls.h}) and cross-checked
 * against the Microsoft console documentation; each constant names its header. The struct
 * layouts follow the header member lists and the Windows x64 ABI (every scalar aligned to its
 * size, a struct aligned to its widest member); a C probe with the same member types printed the
 * sizes and offsets the tests pin.</p>
 *
 * <p>Windows x64 is little-endian and every struct member here is at most four bytes wide, so the
 * {@code JAVA_*} layouts in native byte order describe the memory exactly. {@code DWORD} and
 * {@code UINT} values are carried in a Java {@code int} with the same bits: a {@code DWORD} above
 * {@link Integer#MAX_VALUE} appears negative.</p>
 *
 * <h2>Contents</h2>
 * <ul>
 *   <li>standard handle selectors, console input and output mode flags, input event types, wait
 *       results, the UTF-8 code page and the key-state bits {@link #VK_MENU} decoding needs;</li>
 *   <li>{@link #CONSOLE_SCREEN_BUFFER_INFO} and {@link #INPUT_RECORD} with the byte offsets the
 *       backend reads;</li>
 *   <li>{@link #rawInputMode(int)}, {@link #vtOutputMode(int)} and {@link #rawOutputMode(int)} with
 *       their checks;</li>
 *   <li>{@link #windowSize(MemorySegment)}, {@link #isMissingHandle(MemorySegment)} and
 *       {@link #toWaitMillis(Duration)}.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; every member may be used from any thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * int raw = WindowsConsole.rawInputMode(0x1F7);          // 0x3F0
 * boolean ok = WindowsConsole.isRawInput(raw);           // true
 * try (Arena arena = Arena.ofConfined()) {
 *     MemorySegment info = arena.allocate(WindowsConsole.CONSOLE_SCREEN_BUFFER_INFO);
 *     // ... GetConsoleScreenBufferInfo(output, info) ...
 *     TerminalSize size = WindowsConsole.windowSize(info);
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Kernel32
 * @since 0.1.0
 */
@ApiStatus.Internal
final class WindowsConsole {

    /** {@code STD_INPUT_HANDLE}, {@code ((DWORD)-10)}; {@code winbase.h}. Passed as a 32-bit value. */
    static final int STD_INPUT_HANDLE = -10;

    /** {@code STD_OUTPUT_HANDLE}, {@code ((DWORD)-11)}; {@code winbase.h}. Passed as a 32-bit value. */
    static final int STD_OUTPUT_HANDLE = -11;

    /**
     * Input mode {@code ENABLE_PROCESSED_INPUT}, {@code 0x0001}; {@code consoleapi.h}. Ctrl+C is
     * handled by the system instead of reaching the input buffer.
     */
    static final int ENABLE_PROCESSED_INPUT = 0x0001;

    /** Input mode {@code ENABLE_LINE_INPUT}, {@code 0x0002}; {@code consoleapi.h}. Reads return complete lines. */
    static final int ENABLE_LINE_INPUT = 0x0002;

    /** Input mode {@code ENABLE_ECHO_INPUT}, {@code 0x0004}; {@code consoleapi.h}. Valid only with line input. */
    static final int ENABLE_ECHO_INPUT = 0x0004;

    /** Input mode {@code ENABLE_WINDOW_INPUT}, {@code 0x0008}; {@code consoleapi.h}. */
    static final int ENABLE_WINDOW_INPUT = 0x0008;

    /** Input mode {@code ENABLE_MOUSE_INPUT}, {@code 0x0010}; {@code consoleapi.h}. */
    static final int ENABLE_MOUSE_INPUT = 0x0010;

    /** Input mode {@code ENABLE_QUICK_EDIT_MODE}, {@code 0x0040}; {@code consoleapi.h}. */
    static final int ENABLE_QUICK_EDIT_MODE = 0x0040;

    /** Input mode {@code ENABLE_EXTENDED_FLAGS}, {@code 0x0080}; {@code consoleapi.h}. */
    static final int ENABLE_EXTENDED_FLAGS = 0x0080;

    /**
     * Input mode {@code ENABLE_VIRTUAL_TERMINAL_INPUT}, {@code 0x0200}; {@code consoleapi.h}. Keys
     * arrive as VT sequences.
     */
    static final int ENABLE_VIRTUAL_TERMINAL_INPUT = 0x0200;

    /** Output mode {@code ENABLE_PROCESSED_OUTPUT}, {@code 0x0001}; {@code consoleapi.h}. */
    static final int ENABLE_PROCESSED_OUTPUT = 0x0001;

    /** Output mode {@code ENABLE_WRAP_AT_EOL_OUTPUT}, {@code 0x0002}; {@code consoleapi.h}. */
    static final int ENABLE_WRAP_AT_EOL_OUTPUT = 0x0002;

    /** Output mode {@code ENABLE_VIRTUAL_TERMINAL_PROCESSING}, {@code 0x0004}; {@code consoleapi.h}. */
    static final int ENABLE_VIRTUAL_TERMINAL_PROCESSING = 0x0004;

    /**
     * Output mode {@code DISABLE_NEWLINE_AUTO_RETURN}, {@code 0x0008}; {@code consoleapi.h}. A line
     * feed keeps the column.
     */
    static final int DISABLE_NEWLINE_AUTO_RETURN = 0x0008;

    /** {@code INPUT_RECORD.EventType} {@code KEY_EVENT}, {@code 0x0001}; {@code wincontypes.h}. */
    static final short KEY_EVENT = 0x0001;

    /** {@code INPUT_RECORD.EventType} {@code MOUSE_EVENT}, {@code 0x0002}; {@code wincontypes.h}. */
    static final short MOUSE_EVENT = 0x0002;

    /** {@code INPUT_RECORD.EventType} {@code WINDOW_BUFFER_SIZE_EVENT}, {@code 0x0004}; {@code wincontypes.h}. */
    static final short WINDOW_BUFFER_SIZE_EVENT = 0x0004;

    /** {@code INPUT_RECORD.EventType} {@code MENU_EVENT}, {@code 0x0008}; {@code wincontypes.h}. */
    static final short MENU_EVENT = 0x0008;

    /** {@code INPUT_RECORD.EventType} {@code FOCUS_EVENT}, {@code 0x0010}; {@code wincontypes.h}. */
    static final short FOCUS_EVENT = 0x0010;

    /** {@code WAIT_OBJECT_0}, {@code STATUS_WAIT_0} = {@code 0x00000000}; {@code winbase.h}, {@code winnt.h}. */
    static final int WAIT_OBJECT_0 = 0x0000_0000;

    /** {@code WAIT_TIMEOUT}, {@code 258}; {@code winerror.h}. */
    static final int WAIT_TIMEOUT = 0x0000_0102;

    /** {@code WAIT_FAILED}, {@code ((DWORD)0xFFFFFFFF)}; {@code winbase.h}. */
    static final int WAIT_FAILED = 0xFFFF_FFFF;

    /** The code page {@code CP_UTF8}, {@code 65001}; {@code winnls.h}. */
    static final int CP_UTF8 = 65001;

    /** The virtual key code {@code VK_MENU} (Alt), {@code 0x12}; {@code winuser.h}. */
    static final int VK_MENU = 0x12;

    /**
     * {@code KEY_EVENT_RECORD.dwControlKeyState} flag {@code NUMLOCK_ON}, {@code 0x0020};
     * {@code wincontypes.h}. Set on the Alt key-up record that carries a Num Lock composed
     * character.
     */
    static final int NUMLOCK_ON = 0x0020;

    /**
     * {@code struct _COORD} from {@code wincontypes.h}: {@code SHORT X, Y}; 4 bytes, alignment 2.
     */
    @NotNull
    private static final StructLayout COORD = MemoryLayout.structLayout(
            JAVA_SHORT.withName("X"),
            JAVA_SHORT.withName("Y"));

    /**
     * {@code struct _SMALL_RECT} from {@code wincontypes.h}: {@code SHORT Left, Top, Right, Bottom};
     * 8 bytes, alignment 2.
     */
    @NotNull
    private static final StructLayout SMALL_RECT = MemoryLayout.structLayout(
            JAVA_SHORT.withName("Left"),
            JAVA_SHORT.withName("Top"),
            JAVA_SHORT.withName("Right"),
            JAVA_SHORT.withName("Bottom"));

    /**
     * {@code struct _CONSOLE_SCREEN_BUFFER_INFO} from {@code consoleapi2.h}: {@code dwSize} at 0,
     * {@code dwCursorPosition} at 4, {@code wAttributes} at 8, {@code srWindow} at 10,
     * {@code dwMaximumWindowSize} at 18; 22 bytes, alignment 2. All members are 16-bit, so no
     * padding occurs.
     */
    @NotNull
    static final StructLayout CONSOLE_SCREEN_BUFFER_INFO = MemoryLayout.structLayout(
            COORD.withName("dwSize"),
            COORD.withName("dwCursorPosition"),
            JAVA_SHORT.withName("wAttributes"),
            SMALL_RECT.withName("srWindow"),
            COORD.withName("dwMaximumWindowSize"));

    /**
     * {@code struct _INPUT_RECORD} from {@code wincontypes.h}: {@code WORD EventType} at 0, two
     * bytes of padding, the {@code Event} union at 4; 20 bytes, alignment 4.
     *
     * <p>The union is aligned to 4 by the {@code DWORD} and {@code BOOL} members of its variants.
     * The layout API does not insert padding itself and rejects the misaligned union without it, so
     * the padding is declared explicitly. Offsets inside {@code KEY_EVENT_RECORD}: {@code bKeyDown}
     * 0, {@code wRepeatCount} 4, {@code wVirtualKeyCode} 6, {@code wVirtualScanCode} 8,
     * {@code uChar} 10, {@code dwControlKeyState} 12; 16 bytes.</p>
     */
    @NotNull
    static final StructLayout INPUT_RECORD = MemoryLayout.structLayout(
            JAVA_SHORT.withName("EventType"),
            MemoryLayout.paddingLayout(2),
            MemoryLayout.unionLayout(
                    MemoryLayout.structLayout(
                            JAVA_INT.withName("bKeyDown"),
                            JAVA_SHORT.withName("wRepeatCount"),
                            JAVA_SHORT.withName("wVirtualKeyCode"),
                            JAVA_SHORT.withName("wVirtualScanCode"),
                            MemoryLayout.unionLayout(
                                    JAVA_SHORT.withName("UnicodeChar"),
                                    JAVA_BYTE.withName("AsciiChar")).withName("uChar"),
                            JAVA_INT.withName("dwControlKeyState")).withName("KeyEvent"),
                    MemoryLayout.structLayout(
                            COORD.withName("dwMousePosition"),
                            JAVA_INT.withName("dwButtonState"),
                            JAVA_INT.withName("dwControlKeyState"),
                            JAVA_INT.withName("dwEventFlags")).withName("MouseEvent"),
                    MemoryLayout.structLayout(
                            COORD.withName("dwSize")).withName("WindowBufferSizeEvent"),
                    MemoryLayout.structLayout(
                            JAVA_INT.withName("dwCommandId")).withName("MenuEvent"),
                    MemoryLayout.structLayout(
                            JAVA_INT.withName("bSetFocus")).withName("FocusEvent")).withName("Event"));

    /** The size of one {@code INPUT_RECORD} in bytes, 20. */
    static final long INPUT_RECORD_SIZE = INPUT_RECORD.byteSize();

    /** The offset of {@code EventType} in an {@code INPUT_RECORD}, 0. */
    static final long EVENT_TYPE_OFFSET = INPUT_RECORD.byteOffset(groupElement("EventType"));

    /** The offset of {@code Event.KeyEvent.bKeyDown} in an {@code INPUT_RECORD}, 4. */
    static final long KEY_DOWN_OFFSET = keyEventOffset("bKeyDown");

    /** The offset of {@code Event.KeyEvent.wRepeatCount} in an {@code INPUT_RECORD}, 8. */
    static final long REPEAT_COUNT_OFFSET = keyEventOffset("wRepeatCount");

    /** The offset of {@code Event.KeyEvent.wVirtualKeyCode} in an {@code INPUT_RECORD}, 10. */
    static final long VIRTUAL_KEY_CODE_OFFSET = keyEventOffset("wVirtualKeyCode");

    /** The offset of {@code Event.KeyEvent.uChar.UnicodeChar} in an {@code INPUT_RECORD}, 14. */
    static final long UNICODE_CHAR_OFFSET = INPUT_RECORD.byteOffset(
            groupElement("Event"), groupElement("KeyEvent"), groupElement("uChar"), groupElement("UnicodeChar"));

    /** The offset of {@code Event.KeyEvent.dwControlKeyState} in an {@code INPUT_RECORD}, 16. */
    static final long CONTROL_KEY_STATE_OFFSET = keyEventOffset("dwControlKeyState");

    /** The offset of {@code srWindow.Left} in a {@code CONSOLE_SCREEN_BUFFER_INFO}, 10. */
    static final long WINDOW_LEFT_OFFSET = windowOffset("Left");

    /** The offset of {@code srWindow.Top} in a {@code CONSOLE_SCREEN_BUFFER_INFO}, 12. */
    static final long WINDOW_TOP_OFFSET = windowOffset("Top");

    /** The offset of {@code srWindow.Right} in a {@code CONSOLE_SCREEN_BUFFER_INFO}, 14. */
    static final long WINDOW_RIGHT_OFFSET = windowOffset("Right");

    /** The offset of {@code srWindow.Bottom} in a {@code CONSOLE_SCREEN_BUFFER_INFO}, 16. */
    static final long WINDOW_BOTTOM_OFFSET = windowOffset("Bottom");

    /** The input mode bits raw mode clears: processed, line and echo input. */
    private static final int COOKED_INPUT_BITS = ENABLE_PROCESSED_INPUT | ENABLE_LINE_INPUT | ENABLE_ECHO_INPUT;

    /** The output mode bits virtual terminal output needs: processed output and VT processing. */
    private static final int VT_OUTPUT_BITS = ENABLE_PROCESSED_OUTPUT | ENABLE_VIRTUAL_TERMINAL_PROCESSING;

    /**
     * Prevents instantiation: this class only holds constants and pure functions.
     */
    private WindowsConsole() {
    }

    /**
     * Computes the offset of a {@code KEY_EVENT_RECORD} member inside an {@code INPUT_RECORD}.
     *
     * <p>Derived from the layout rather than written as a literal so that the offsets cannot drift
     * from the declared member list; the tests pin the resulting numbers.</p>
     *
     * @param member the header name of the member; must not be {@code null}
     * @return the byte offset from the start of the record
     */
    @Contract(pure = true)
    private static long keyEventOffset(@NotNull final String member) {
        return INPUT_RECORD.byteOffset(groupElement("Event"), groupElement("KeyEvent"), groupElement(member));
    }

    /**
     * Computes the offset of an {@code srWindow} member inside a {@code CONSOLE_SCREEN_BUFFER_INFO}.
     *
     * @param member the header name of the {@code SMALL_RECT} member; must not be {@code null}
     * @return the byte offset from the start of the struct
     */
    @Contract(pure = true)
    private static long windowOffset(@NotNull final String member) {
        return CONSOLE_SCREEN_BUFFER_INFO.byteOffset(groupElement("srWindow"), groupElement(member));
    }

    /**
     * Derives the raw console input mode from the mode captured before raw mode.
     *
     * <p>Clears processed, line and echo input together - the console rejects echo without line
     * input - and sets VT input, so keys arrive as the byte sequences an xterm sends and Ctrl+C
     * reaches the input buffer. Every other bit, including window, mouse, insert, quick edit,
     * extended flags, auto position and bits unknown here, is kept exactly as read: a mode written
     * without {@link #ENABLE_EXTENDED_FLAGS} must not change quick edit by accident, and mouse input
     * is left to the user's console configuration. The function is idempotent.</p>
     *
     * @param original the input mode read with {@code GetConsoleMode}
     * @return the mode to write for raw input
     */
    @Contract(pure = true)
    static int rawInputMode(final int original) {
        return (original & ~COOKED_INPUT_BITS) | ENABLE_VIRTUAL_TERMINAL_INPUT;
    }

    /**
     * Tells whether an input mode is raw in the sense of {@link #rawInputMode(int)}.
     *
     * @param mode an input mode read with {@code GetConsoleMode}
     * @return {@code true} if VT input is set and processed, line and echo input are all clear
     */
    @Contract(pure = true)
    static boolean isRawInput(final int mode) {
        return (mode & ENABLE_VIRTUAL_TERMINAL_INPUT) != 0 && (mode & COOKED_INPUT_BITS) == 0;
    }

    /**
     * Derives an output mode that interprets VT sequences from the current output mode.
     *
     * <p>Processed output is set together with VT processing because the console documentation
     * requires processed output whenever VT processing is used. All other bits are kept.</p>
     *
     * @param original the output mode read with {@code GetConsoleMode}
     * @return the mode with processed output and VT processing set
     */
    @Contract(pure = true)
    static int vtOutputMode(final int original) {
        return original | VT_OUTPUT_BITS;
    }

    /**
     * Tells whether an output mode interprets VT sequences.
     *
     * @param mode an output mode read with {@code GetConsoleMode}
     * @return {@code true} if processed output and VT processing are both set
     */
    @Contract(pure = true)
    static boolean isVtOutput(final int mode) {
        return (mode & VT_OUTPUT_BITS) == VT_OUTPUT_BITS;
    }

    /**
     * Derives the raw output mode from the current output mode.
     *
     * <p>Sets {@link #DISABLE_NEWLINE_AUTO_RETURN}: without it the console treats every line feed as
     * carriage return plus line feed, while raw mode promises that a line feed only moves down. All
     * other bits are kept.</p>
     *
     * @param current the output mode read with {@code GetConsoleMode}
     * @return the mode with {@link #DISABLE_NEWLINE_AUTO_RETURN} set
     */
    @Contract(pure = true)
    static int rawOutputMode(final int current) {
        return current | DISABLE_NEWLINE_AUTO_RETURN;
    }

    /**
     * Tells whether an output mode is raw in the sense of {@link #rawOutputMode(int)}.
     *
     * @param mode an output mode read with {@code GetConsoleMode}
     * @return {@code true} if {@link #DISABLE_NEWLINE_AUTO_RETURN} is set
     */
    @Contract(pure = true)
    static boolean isRawOutput(final int mode) {
        return (mode & DISABLE_NEWLINE_AUTO_RETURN) != 0;
    }

    /**
     * Decodes the visible window size from a {@code CONSOLE_SCREEN_BUFFER_INFO}.
     *
     * <p>The terminal size is the display window {@code srWindow}, not the screen buffer
     * {@code dwSize}: a classic console window keeps thousands of scrollback rows in its buffer
     * while showing a few dozen. The rectangle is inclusive, so the size is
     * {@code Bottom - Top + 1} rows and {@code Right - Left + 1} columns, computed in {@code int}
     * from the signed 16-bit members and clamped at zero so that an inverted rectangle yields an
     * empty size rather than an exception. The members are read with unaligned access, so the
     * segment may be native memory or a heap array.</p>
     *
     * @param info a segment holding at least a full {@code CONSOLE_SCREEN_BUFFER_INFO} (22 bytes);
     *             must not be {@code null}
     * @return a new size of the visible window
     * @throws NullPointerException      if {@code info} is {@code null}
     * @throws IndexOutOfBoundsException if {@code info} is shorter than 22 bytes
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static TerminalSize windowSize(@NotNull final MemorySegment info) {
        Objects.requireNonNull(info, "info");
        Objects.checkFromIndexSize(0L, CONSOLE_SCREEN_BUFFER_INFO.byteSize(), info.byteSize());
        final int left = info.get(JAVA_SHORT_UNALIGNED, WINDOW_LEFT_OFFSET);
        final int top = info.get(JAVA_SHORT_UNALIGNED, WINDOW_TOP_OFFSET);
        final int right = info.get(JAVA_SHORT_UNALIGNED, WINDOW_RIGHT_OFFSET);
        final int bottom = info.get(JAVA_SHORT_UNALIGNED, WINDOW_BOTTOM_OFFSET);
        return new TerminalSize(Math.max(0, bottom - top + 1), Math.max(0, right - left + 1));
    }

    /**
     * Tells whether a handle from {@code GetStdHandle} is unusable before any console call.
     *
     * <p>{@code GetStdHandle} returns {@code NULL} when the process has no standard handles (for
     * example a GUI launcher) and {@code INVALID_HANDLE_VALUE} ({@code (HANDLE)(LONG_PTR)-1}) on
     * failure. Passing either on would make the console call fail with a less useful error, or act
     * on the current process in the case of {@code -1}.</p>
     *
     * @param handle the handle value; must not be {@code null}
     * @return {@code true} if the address is {@code 0} or {@code -1}
     * @throws NullPointerException if {@code handle} is {@code null}
     */
    @Contract(pure = true)
    static boolean isMissingHandle(@NotNull final MemorySegment handle) {
        Objects.requireNonNull(handle, "handle");
        final long address = handle.address();
        return address == 0L || address == -1L;
    }

    /**
     * Converts a read timeout to the millisecond argument of {@code WaitForSingleObject}.
     *
     * <p>Rounds up, so that a positive timeout below one millisecond waits instead of spinning, and
     * clamps to {@link Integer#MAX_VALUE} before converting, because {@link Duration#toMillis()}
     * overflows for very large durations. The result is never {@code INFINITE}
     * ({@code 0xFFFFFFFF}), so every wait ends.</p>
     *
     * @param timeout a non-negative duration; must not be {@code null}
     * @return the timeout in whole milliseconds, rounded up, at most {@link Integer#MAX_VALUE}
     * @throws NullPointerException     if {@code timeout} is {@code null}
     * @throws IllegalArgumentException if {@code timeout} is negative
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    static int toWaitMillis(@NotNull final Duration timeout) {
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must not be negative: " + timeout);
        }
        if (timeout.compareTo(Duration.ofMillis(Integer.MAX_VALUE)) >= 0) {
            return Integer.MAX_VALUE;
        }
        final long millis = timeout.toMillis();
        final boolean hasRemainder = timeout.minusMillis(millis).isPositive();
        return (int) (hasRemainder ? millis + 1 : millis);
    }
}
