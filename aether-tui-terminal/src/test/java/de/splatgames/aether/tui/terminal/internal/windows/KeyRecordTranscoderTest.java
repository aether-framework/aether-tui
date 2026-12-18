package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link KeyRecordTranscoder} on synthetic {@code INPUT_RECORD} memory, both native and
 * heap-backed: record filtering, UTF-8 encoding, surrogate pairs within and across batches, repeat
 * counts, partial draining and the argument checks.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class KeyRecordTranscoderTest {

    @NotNull
    private static byte[] drainAll(@NotNull final KeyRecordTranscoder transcoder) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] chunk = new byte[4096];
        int n;
        while ((n = transcoder.drain(chunk, 0, chunk.length)) > 0) {
            out.write(chunk, 0, n);
        }
        return out.toByteArray();
    }

    @NotNull
    private static byte[] decodeHeap(@NotNull final char... units) {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys(units), units.length);
        return drainAll(transcoder);
    }

    @NotNull
    private static byte[] bytes(@NotNull final int... values) {
        final byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    @Test
    void asciiKeyDown() {
        assertArrayEquals(bytes(0x61), decodeHeap('a'));
    }

    @Test
    void asciiKeyDownOnNativeMemory() {
        try (Arena arena = Arena.ofConfined()) {
            final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
            transcoder.decode(InputRecords.keys(arena, 'a', 'b'), 2);
            assertArrayEquals(bytes(0x61, 0x62), drainAll(transcoder));
        }
    }

    @Test
    void escapeSequence() {
        assertArrayEquals(bytes(0x1B, 0x5B, 0x41), decodeHeap('\u001B', '[', 'A'));
    }

    @Test
    void ctrlC() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, true, 1, 0x43, '\u0003', 0x0008);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertArrayEquals(bytes(0x03), drainAll(transcoder));
    }

    @Test
    void carriageReturnAndDelete() {
        assertArrayEquals(bytes(0x0D, 0x7F), decodeHeap('\r', '\u007F'));
    }

    @Test
    void keyUpIgnored() {
        final MemorySegment records = InputRecords.heap(2);
        InputRecords.putKey(records, 0, false, 1, 0x41, 'a', 0);
        InputRecords.putKey(records, 1, true, 1, 0x42, 'b', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 2);
        assertArrayEquals(bytes(0x62), drainAll(transcoder));
    }

    @Test
    void altNumpadReleaseDeliversComposedCharacter() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, false, 1, 0x12, 'é', 0x0020);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertArrayEquals(bytes(0xC3, 0xA9), drainAll(transcoder));
    }

    @Test
    void altReleaseWithoutNumLockIsIgnored() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, false, 1, 0x12, 'é', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void numLockReleaseOfOtherKeyIsIgnored() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, false, 1, 0x41, 'é', 0x0020);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void altNumpadReleaseWithNulUnitIsIgnored() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, false, 1, 0x12, '\u0000', 0x0020);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void nulIgnored() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('\u0000'), 1);
        assertFalse(transcoder.hasPending());
        assertArrayEquals(bytes(0x61, 0x62), decodeHeap('a', '\u0000', 'b'));
    }

    @Test
    void nonKeyEventsIgnored() {
        final MemorySegment records = InputRecords.heap(6);
        InputRecords.putKey(records, 0, true, 1, 0, 'x', 0);
        InputRecords.putEventType(records, 0, (short) 0x0002);
        InputRecords.putWindowBufferSize(records, 1, (short) 120, (short) 9001);
        InputRecords.putKey(records, 2, true, 1, 0, 'y', 0);
        InputRecords.putEventType(records, 2, (short) 0x0008);
        InputRecords.putKey(records, 3, true, 1, 0, 'z', 0);
        InputRecords.putEventType(records, 3, (short) 0x0010);
        InputRecords.putKey(records, 4, true, 1, 0, 'w', 0);
        InputRecords.putEventType(records, 4, (short) 0x0020);
        InputRecords.putKey(records, 5, true, 1, 0, 'k', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 6);
        assertArrayEquals(bytes(0x6B), drainAll(transcoder));
    }

    @Test
    void eventTypeHighBitIsNotKeyEvent() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, true, 1, 0, 'x', 0);
        InputRecords.putEventType(records, 0, (short) 0x8001);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void bKeyDownNonOneCountsAsDown() {
        final MemorySegment records = InputRecords.heap(2);
        InputRecords.putKeyDown(records, 0, 2, 1, 0, 'a', 0);
        InputRecords.putKeyDown(records, 1, -1, 1, 0, 'b', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 2);
        assertArrayEquals(bytes(0x61, 0x62), drainAll(transcoder));
    }

    @Test
    void twoByteChar() {
        assertArrayEquals(bytes(0xC3, 0xA9), decodeHeap('\u00E9'));
    }

    @Test
    void threeByteChar() {
        assertArrayEquals(bytes(0xE2, 0x82, 0xAC), decodeHeap('\u20AC'));
    }

    @Test
    void boundaryChars() {
        assertArrayEquals(bytes(0x7F, 0xC2, 0x80, 0xDF, 0xBF, 0xE0, 0xA0, 0x80),
                decodeHeap('\u007F', '\u0080', '\u07FF', '\u0800'));
    }

    @Test
    void bmpMaxChar() {
        assertArrayEquals(bytes(0xEF, 0xBF, 0xBD), decodeHeap('\uFFFD'));
        assertArrayEquals(bytes(0xEF, 0xBF, 0xBF), decodeHeap('\uFFFF'));
    }

    @Test
    void surrogatePair() {
        assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80), decodeHeap('\uD83D', '\uDE00'));
    }

    @Test
    void surrogatePairSplitAcrossDecodes() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a', '\uD83D'), 2);
        assertArrayEquals(bytes(0x61), drainAll(transcoder));
        assertTrue(transcoder.holdsHighSurrogate());
        assertFalse(transcoder.hasPending());
        transcoder.decode(InputRecords.heapKeys('\uDE00'), 1);
        assertFalse(transcoder.holdsHighSurrogate());
        assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80), drainAll(transcoder));
    }

    @Test
    void highThenBmp() {
        assertArrayEquals(bytes(0xEF, 0xBF, 0xBD, 0x61), decodeHeap('\uD83D', 'a'));
    }

    @Test
    void loneLow() {
        assertArrayEquals(bytes(0xEF, 0xBF, 0xBD), decodeHeap('\uDE00'));
    }

    @Test
    void highHighLow() {
        assertArrayEquals(bytes(0xEF, 0xBF, 0xBD, 0xF0, 0x9F, 0x98, 0x80), decodeHeap('\uD83D', '\uD83D', '\uDE00'));
    }

    @Test
    void highKeyUpLow() {
        final MemorySegment records = InputRecords.heap(3);
        InputRecords.putKey(records, 0, true, 1, 0, '\uD83D', 0);
        InputRecords.putKey(records, 1, false, 1, 0, '\uD83D', 0);
        InputRecords.putKey(records, 2, true, 1, 0, '\uDE00', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 3);
        assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80), drainAll(transcoder));
    }

    @Test
    void highWindowEventLow() {
        final MemorySegment records = InputRecords.heap(3);
        InputRecords.putKey(records, 0, true, 1, 0, '\uD83D', 0);
        InputRecords.putWindowBufferSize(records, 1, (short) 80, (short) 24);
        InputRecords.putKey(records, 2, true, 1, 0, '\uDE00', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 3);
        assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80), drainAll(transcoder));
    }

    @Test
    void repeatCountThree() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, true, 3, 0, '\u00E9', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertArrayEquals(bytes(0xC3, 0xA9, 0xC3, 0xA9, 0xC3, 0xA9), drainAll(transcoder));
    }

    @Test
    void repeatCountZeroIsOne() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, true, 0, 0, 'a', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        assertArrayEquals(bytes(0x61), drainAll(transcoder));
    }

    @Test
    void repeatCount65535() {
        final MemorySegment records = InputRecords.heap(1);
        InputRecords.putKey(records, 0, true, 0xFFFF, 0, 'x', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 1);
        final byte[] chunk = new byte[4096];
        int total = 0;
        int calls = 0;
        int n;
        while ((n = transcoder.drain(chunk, 0, chunk.length)) > 0) {
            for (int i = 0; i < n; i++) {
                assertEquals((byte) 0x78, chunk[i]);
            }
            total += n;
            calls++;
        }
        assertEquals(65535, total);
        assertEquals(16, calls);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void repeatIgnoredForSurrogates() {
        final MemorySegment records = InputRecords.heap(3);
        InputRecords.putKey(records, 0, true, 5, 0, '\uD83D', 0);
        InputRecords.putKey(records, 1, true, 5, 0, '\uDE00', 0);
        InputRecords.putKey(records, 2, true, 4, 0, '\uDE00', 0);
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(records, 3);
        assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80, 0xEF, 0xBF, 0xBD), drainAll(transcoder));
    }

    @Test
    void drainPartialThreeByteChar() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('\u20AC'), 1);
        final byte[] one = new byte[1];
        assertEquals(1, transcoder.drain(one, 0, 1));
        assertEquals((byte) 0xE2, one[0]);
        assertTrue(transcoder.hasPending());
        assertEquals(1, transcoder.drain(one, 0, 1));
        assertEquals((byte) 0x82, one[0]);
        assertEquals(1, transcoder.drain(one, 0, 1));
        assertEquals((byte) 0xAC, one[0]);
        assertFalse(transcoder.hasPending());
        assertEquals(0, transcoder.drain(one, 0, 1));
    }

    @Test
    void drainHonorsOffsetAndLeavesRestUntouched() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a', 'b', 'c'), 3);
        final byte[] buffer = {9, 9, 9, 9, 9, 9};
        assertEquals(2, transcoder.drain(buffer, 2, 2));
        assertArrayEquals(bytes(9, 9, 0x61, 0x62, 9, 9), buffer);
        assertEquals(1, transcoder.drain(buffer, 5, 1));
        assertArrayEquals(bytes(9, 9, 0x61, 0x62, 9, 0x63), buffer);
    }

    @Test
    void drainEmptyReturnsZero() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        final byte[] buffer = {7, 7};
        assertEquals(0, transcoder.drain(buffer, 0, 2));
        assertArrayEquals(bytes(7, 7), buffer);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void drainZeroLength() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a'), 1);
        assertEquals(0, transcoder.drain(new byte[4], 4, 0));
        assertTrue(transcoder.hasPending());
    }

    @Test
    void drainRangeChecks() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a'), 1);
        final byte[] buffer = new byte[4];
        assertThrows(IndexOutOfBoundsException.class, () -> transcoder.drain(buffer, -1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> transcoder.drain(buffer, 0, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> transcoder.drain(buffer, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> transcoder.drain(buffer, 5, 0));
        assertTrue(transcoder.hasPending());
    }

    @Test
    void drainNullBuffer() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        assertEquals("buffer", assertThrows(NullPointerException.class,
                () -> transcoder.drain(null, 0, 0)).getMessage());
    }

    @Test
    void decodeCountZero() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a'), 0);
        transcoder.decode(MemorySegment.ofArray(new byte[0]), 0);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void decodeNegativeCountThrows() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        assertEquals("count must not be negative: -1", assertThrows(IllegalArgumentException.class,
                () -> transcoder.decode(InputRecords.heapKeys('a'), -1)).getMessage());
    }

    @Test
    void decodeCountBeyondSegmentThrows() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        assertThrows(IndexOutOfBoundsException.class, () -> transcoder.decode(InputRecords.heapKeys('a'), 2));
        assertThrows(IndexOutOfBoundsException.class,
                () -> transcoder.decode(MemorySegment.ofArray(new byte[39]), 2));
        assertThrows(IndexOutOfBoundsException.class,
                () -> transcoder.decode(MemorySegment.ofArray(new byte[20]), Integer.MAX_VALUE));
        assertFalse(transcoder.hasPending());
    }

    @Test
    void decodeNullRecords() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        assertEquals("records", assertThrows(NullPointerException.class,
                () -> transcoder.decode(null, 0)).getMessage());
    }

    @Test
    void pendingGrowsBeyondInitialCapacity() {
        final char[] units = new char[1000];
        Arrays.fill(units, '\u20AC');
        final byte[] decoded = decodeHeap(units);
        assertEquals(3000, decoded.length);
        for (int i = 0; i < decoded.length; i += 3) {
            assertEquals((byte) 0xE2, decoded[i]);
            assertEquals((byte) 0x82, decoded[i + 1]);
            assertEquals((byte) 0xAC, decoded[i + 2]);
        }
    }

    @Test
    void interleavedDecodeAndDrainKeepsOrder() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        final char[] first = new char[200];
        Arrays.fill(first, 'a');
        transcoder.decode(InputRecords.heapKeys(first), first.length);
        final byte[] buffer = new byte[150];
        assertEquals(150, transcoder.drain(buffer, 0, 150));
        final char[] second = new char[300];
        Arrays.fill(second, 'b');
        transcoder.decode(InputRecords.heapKeys(second), second.length);
        final byte[] rest = drainAll(transcoder);
        assertEquals(350, rest.length);
        for (int i = 0; i < 50; i++) {
            assertEquals((byte) 0x61, rest[i]);
        }
        for (int i = 50; i < 350; i++) {
            assertEquals((byte) 0x62, rest[i]);
        }
    }
}
