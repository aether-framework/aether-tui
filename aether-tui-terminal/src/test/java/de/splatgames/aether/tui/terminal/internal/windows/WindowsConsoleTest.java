package de.splatgames.aether.tui.terminal.internal.windows;

import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.time.Duration;

import static java.lang.foreign.MemoryLayout.PathElement.groupElement;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link WindowsConsole} on any operating system: constant values against the Windows
 * headers, struct layouts and offsets, mode arithmetic, window size decoding on synthetic memory,
 * handle checks and timeout conversion.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class WindowsConsoleTest {

    private static void putWindow(@NotNull final MemorySegment info, final int left, final int top, final int right,
                                  final int bottom) {
        info.set(JAVA_SHORT_UNALIGNED, 10, (short) left);
        info.set(JAVA_SHORT_UNALIGNED, 12, (short) top);
        info.set(JAVA_SHORT_UNALIGNED, 14, (short) right);
        info.set(JAVA_SHORT_UNALIGNED, 16, (short) bottom);
    }

    @Test
    void inputFlagValues() {
        assertEquals(0x0001, WindowsConsole.ENABLE_PROCESSED_INPUT);
        assertEquals(0x0002, WindowsConsole.ENABLE_LINE_INPUT);
        assertEquals(0x0004, WindowsConsole.ENABLE_ECHO_INPUT);
        assertEquals(0x0008, WindowsConsole.ENABLE_WINDOW_INPUT);
        assertEquals(0x0010, WindowsConsole.ENABLE_MOUSE_INPUT);
        assertEquals(0x0040, WindowsConsole.ENABLE_QUICK_EDIT_MODE);
        assertEquals(0x0080, WindowsConsole.ENABLE_EXTENDED_FLAGS);
        assertEquals(0x0200, WindowsConsole.ENABLE_VIRTUAL_TERMINAL_INPUT);
    }

    @Test
    void outputFlagValues() {
        assertEquals(0x0001, WindowsConsole.ENABLE_PROCESSED_OUTPUT);
        assertEquals(0x0002, WindowsConsole.ENABLE_WRAP_AT_EOL_OUTPUT);
        assertEquals(0x0004, WindowsConsole.ENABLE_VIRTUAL_TERMINAL_PROCESSING);
        assertEquals(0x0008, WindowsConsole.DISABLE_NEWLINE_AUTO_RETURN);
    }

    @Test
    void eventTypeValues() {
        assertEquals((short) 0x0001, WindowsConsole.KEY_EVENT);
        assertEquals((short) 0x0002, WindowsConsole.MOUSE_EVENT);
        assertEquals((short) 0x0004, WindowsConsole.WINDOW_BUFFER_SIZE_EVENT);
        assertEquals((short) 0x0008, WindowsConsole.MENU_EVENT);
        assertEquals((short) 0x0010, WindowsConsole.FOCUS_EVENT);
    }

    @Test
    void waitAndCodePageValues() {
        assertEquals(0, WindowsConsole.WAIT_OBJECT_0);
        assertEquals(0x102, WindowsConsole.WAIT_TIMEOUT);
        assertEquals(-1, WindowsConsole.WAIT_FAILED);
        assertEquals(65001, WindowsConsole.CP_UTF8);
    }

    @Test
    void stdHandleValues() {
        assertEquals(-10, WindowsConsole.STD_INPUT_HANDLE);
        assertEquals(-11, WindowsConsole.STD_OUTPUT_HANDLE);
        assertEquals(4294967286L, Integer.toUnsignedLong(WindowsConsole.STD_INPUT_HANDLE));
        assertEquals(4294967285L, Integer.toUnsignedLong(WindowsConsole.STD_OUTPUT_HANDLE));
    }

    @Test
    void inputRecordLayout() {
        assertEquals(20, WindowsConsole.INPUT_RECORD.byteSize());
        assertEquals(20, WindowsConsole.INPUT_RECORD_SIZE);
        assertEquals(4, WindowsConsole.INPUT_RECORD.byteAlignment());
        assertEquals(0, WindowsConsole.EVENT_TYPE_OFFSET);
        assertEquals(4, WindowsConsole.KEY_DOWN_OFFSET);
        assertEquals(8, WindowsConsole.REPEAT_COUNT_OFFSET);
        assertEquals(10, WindowsConsole.VIRTUAL_KEY_CODE_OFFSET);
        assertEquals(14, WindowsConsole.UNICODE_CHAR_OFFSET);
        assertEquals(16, WindowsConsole.CONTROL_KEY_STATE_OFFSET);
        assertEquals(4, WindowsConsole.INPUT_RECORD.byteOffset(groupElement("Event")));
        assertEquals(12, WindowsConsole.INPUT_RECORD.byteOffset(
                groupElement("Event"), groupElement("KeyEvent"), groupElement("wVirtualScanCode")));
        assertEquals(4, WindowsConsole.INPUT_RECORD.byteOffset(
                groupElement("Event"), groupElement("WindowBufferSizeEvent"), groupElement("dwSize"),
                groupElement("X")));
        assertEquals(6, WindowsConsole.INPUT_RECORD.byteOffset(
                groupElement("Event"), groupElement("WindowBufferSizeEvent"), groupElement("dwSize"),
                groupElement("Y")));
    }

    @Test
    void screenBufferInfoLayout() {
        assertEquals(22, WindowsConsole.CONSOLE_SCREEN_BUFFER_INFO.byteSize());
        assertEquals(2, WindowsConsole.CONSOLE_SCREEN_BUFFER_INFO.byteAlignment());
        assertEquals(10, WindowsConsole.WINDOW_LEFT_OFFSET);
        assertEquals(12, WindowsConsole.WINDOW_TOP_OFFSET);
        assertEquals(14, WindowsConsole.WINDOW_RIGHT_OFFSET);
        assertEquals(16, WindowsConsole.WINDOW_BOTTOM_OFFSET);
        assertEquals(18, WindowsConsole.CONSOLE_SCREEN_BUFFER_INFO.byteOffset(groupElement("dwMaximumWindowSize")));
    }

    @Test
    void rawInputModeFromConsoleDefault() {
        assertEquals(0x3F0, WindowsConsole.rawInputMode(0x1F7));
    }

    @Test
    void rawInputModeFromZero() {
        assertEquals(0x200, WindowsConsole.rawInputMode(0));
    }

    @Test
    void rawInputModeClearsOnlyProcessedLineEcho() {
        assertEquals(0x200, WindowsConsole.rawInputMode(0x7));
    }

    @Test
    void rawInputModeKeepsOtherBits() {
        assertEquals(0x8000_03F8, WindowsConsole.rawInputMode(0x1F8 | 0x8000_0000));
    }

    @Test
    void rawInputModeIsIdempotent() {
        assertEquals(0x3F0, WindowsConsole.rawInputMode(WindowsConsole.rawInputMode(0x1F7)));
        assertEquals(0x200, WindowsConsole.rawInputMode(0x200));
    }

    @Test
    void isRawInputCases() {
        assertTrue(WindowsConsole.isRawInput(0x3F0));
        assertTrue(WindowsConsole.isRawInput(0x200));
        assertFalse(WindowsConsole.isRawInput(0x3F1));
        assertFalse(WindowsConsole.isRawInput(0x3F2));
        assertFalse(WindowsConsole.isRawInput(0x3F4));
        assertFalse(WindowsConsole.isRawInput(0x1F0));
    }

    @Test
    void vtOutputModeCases() {
        assertEquals(0x7, WindowsConsole.vtOutputMode(0x3));
        assertEquals(0x5, WindowsConsole.vtOutputMode(0x0));
        assertEquals(0x7, WindowsConsole.vtOutputMode(0x7));
        assertTrue(WindowsConsole.isVtOutput(0x7));
        assertTrue(WindowsConsole.isVtOutput(0x5));
        assertFalse(WindowsConsole.isVtOutput(0x3));
        assertFalse(WindowsConsole.isVtOutput(0x4));
        assertFalse(WindowsConsole.isVtOutput(0x1));
    }

    @Test
    void rawOutputModeCases() {
        assertEquals(0xF, WindowsConsole.rawOutputMode(0x7));
        assertEquals(0xF, WindowsConsole.rawOutputMode(0xF));
        assertTrue(WindowsConsole.isRawOutput(0xF));
        assertFalse(WindowsConsole.isRawOutput(0x7));
    }

    @Test
    void windowSizeUsesWindowNotBuffer() {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment info = arena.allocate(22, 2);
            info.set(JAVA_SHORT_UNALIGNED, 0, (short) 120);
            info.set(JAVA_SHORT_UNALIGNED, 2, (short) 9001);
            putWindow(info, 0, 270, 119, 299);
            assertEquals(new TerminalSize(30, 120), WindowsConsole.windowSize(info));
        }
    }

    @Test
    void windowSizeSingleCell() {
        final MemorySegment info = MemorySegment.ofArray(new byte[22]);
        putWindow(info, 5, 5, 5, 5);
        assertEquals(new TerminalSize(1, 1), WindowsConsole.windowSize(info));
    }

    @Test
    void windowSizeMaximumShorts() {
        final MemorySegment info = MemorySegment.ofArray(new byte[22]);
        putWindow(info, 0, 0, 32766, 32766);
        assertEquals(new TerminalSize(32767, 32767), WindowsConsole.windowSize(info));
    }

    @Test
    void windowSizeInvertedIsZero() {
        final MemorySegment info = MemorySegment.ofArray(new byte[22]);
        putWindow(info, 10, 20, 3, 4);
        final TerminalSize size = WindowsConsole.windowSize(info);
        assertEquals(new TerminalSize(0, 0), size);
        assertTrue(size.isEmpty());
    }

    @Test
    void windowSizeOnHeapSegment() {
        final MemorySegment info = MemorySegment.ofArray(new byte[22]);
        info.set(JAVA_SHORT_UNALIGNED, 0, (short) 120);
        info.set(JAVA_SHORT_UNALIGNED, 2, (short) 9001);
        putWindow(info, 0, 270, 119, 299);
        assertEquals(new TerminalSize(30, 120), WindowsConsole.windowSize(info));
    }

    @Test
    void windowSizeShortSegmentThrows() {
        assertThrows(IndexOutOfBoundsException.class,
                () -> WindowsConsole.windowSize(MemorySegment.ofArray(new byte[21])));
        assertEquals("info", assertThrows(NullPointerException.class,
                () -> WindowsConsole.windowSize(null)).getMessage());
    }

    @Test
    void isMissingHandleCases() {
        assertTrue(WindowsConsole.isMissingHandle(MemorySegment.NULL));
        assertTrue(WindowsConsole.isMissingHandle(MemorySegment.ofAddress(-1L)));
        assertFalse(WindowsConsole.isMissingHandle(MemorySegment.ofAddress(0x1234L)));
        assertThrows(NullPointerException.class, () -> WindowsConsole.isMissingHandle(null));
    }

    @Test
    void toWaitMillisZeroPolls() {
        assertEquals(0, WindowsConsole.toWaitMillis(Duration.ZERO));
    }

    @Test
    void toWaitMillisRoundsUp() {
        assertEquals(1, WindowsConsole.toWaitMillis(Duration.ofNanos(1)));
        assertEquals(1, WindowsConsole.toWaitMillis(Duration.ofNanos(999_999)));
        assertEquals(1, WindowsConsole.toWaitMillis(Duration.ofMillis(1)));
        assertEquals(2, WindowsConsole.toWaitMillis(Duration.ofMillis(1).plusNanos(1)));
    }

    @Test
    void toWaitMillisClampsWithoutOverflow() {
        assertEquals(Integer.MAX_VALUE, WindowsConsole.toWaitMillis(Duration.ofMillis(Integer.MAX_VALUE)));
        assertEquals(Integer.MAX_VALUE,
                WindowsConsole.toWaitMillis(Duration.ofMillis(Integer.MAX_VALUE).plusNanos(1)));
        assertEquals(Integer.MAX_VALUE, WindowsConsole.toWaitMillis(Duration.ofSeconds(Long.MAX_VALUE)));
        assertEquals(Integer.MAX_VALUE - 1, WindowsConsole.toWaitMillis(Duration.ofMillis(Integer.MAX_VALUE - 1)));
    }

    @Test
    void toWaitMillisRejectsNegativeAndNull() {
        assertEquals("timeout must not be negative: PT-0.001S", assertThrows(IllegalArgumentException.class,
                () -> WindowsConsole.toWaitMillis(Duration.ofMillis(-1))).getMessage());
        assertThrows(IllegalArgumentException.class, () -> WindowsConsole.toWaitMillis(Duration.ofNanos(-1)));
        assertEquals("timeout", assertThrows(NullPointerException.class,
                () -> WindowsConsole.toWaitMillis(null)).getMessage());
    }
}
