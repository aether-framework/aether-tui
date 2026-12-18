package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.junit.jupiter.api.Test;

import java.nio.channels.ClosedChannelException;
import java.time.Duration;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of the argument and state checks {@link WindowsRawByteChannel#read(byte[], int, int, Duration)}
 * and {@link WindowsRawByteChannel#write(byte[], int, int)} make before any console call: the check
 * order, the closed flag, an empty request and bytes pending from an earlier read.
 *
 * <p>These checks never touch {@code kernel32.dll}, so they run on every platform, unlike the rest
 * of the channel which needs a real Windows console.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class WindowsRawByteChannelArgumentsTest {

    @Test
    void checkReadArgumentsOrdersBufferBeforeTimeout() {
        assertEquals("buffer", assertThrows(NullPointerException.class,
                () -> WindowsRawByteChannel.checkReadArguments(null, -1, -1, null)).getMessage());
        assertEquals("timeout", assertThrows(NullPointerException.class,
                () -> WindowsRawByteChannel.checkReadArguments(new byte[4], -1, -1, null)).getMessage());
    }

    @Test
    void checkReadArgumentsOrdersRangeBeforeNegativeTimeout() {
        final Duration negative = Duration.ofMillis(-1);
        assertThrows(IndexOutOfBoundsException.class,
                () -> WindowsRawByteChannel.checkReadArguments(new byte[4], 3, 2, negative));
        assertEquals("timeout must not be negative: PT-0.001S", assertThrows(IllegalArgumentException.class,
                () -> WindowsRawByteChannel.checkReadArguments(new byte[4], 0, 4, negative)).getMessage());
    }

    @Test
    void checkReadArgumentsAcceptsAZeroTimeout() {
        WindowsRawByteChannel.checkReadArguments(new byte[4], 0, 4, Duration.ZERO);
    }

    @Test
    void earlyReadResultReturnsMinusOneWhenClosedEvenWithPendingBytes() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a'), 1);
        assertTrue(transcoder.hasPending());
        final OptionalInt result = WindowsRawByteChannel.earlyReadResult(true, new byte[4], 0, 4, transcoder);
        assertEquals(OptionalInt.of(-1), result);
        assertTrue(transcoder.hasPending(), "closed must win before pending bytes are drained");
    }

    @Test
    void earlyReadResultReturnsZeroForAnEmptyRequestEvenWithPendingBytes() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a'), 1);
        final OptionalInt result = WindowsRawByteChannel.earlyReadResult(false, new byte[4], 0, 0, transcoder);
        assertEquals(OptionalInt.of(0), result);
        assertTrue(transcoder.hasPending(), "a zero-length request must not drain pending bytes");
    }

    @Test
    void earlyReadResultDrainsPendingBytesWithoutAConsoleCall() {
        final KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
        transcoder.decode(InputRecords.heapKeys('a'), 1);
        final byte[] buffer = new byte[4];
        final OptionalInt result = WindowsRawByteChannel.earlyReadResult(false, buffer, 0, 4, transcoder);
        assertEquals(OptionalInt.of(1), result);
        assertArrayEquals(new byte[] {'a', 0, 0, 0}, buffer);
        assertFalse(transcoder.hasPending());
    }

    @Test
    void earlyReadResultIsEmptyWhenAConsoleCallIsNeeded() {
        final OptionalInt result = WindowsRawByteChannel.earlyReadResult(false, new byte[4], 0, 4,
                new KeyRecordTranscoder());
        assertEquals(OptionalInt.empty(), result);
    }

    @Test
    void checkWriteArgumentsOrdersBufferBeforeRange() {
        assertEquals("buffer", assertThrows(NullPointerException.class,
                () -> WindowsRawByteChannel.checkWriteArguments(null, 0, 0)).getMessage());
        assertThrows(IndexOutOfBoundsException.class,
                () -> WindowsRawByteChannel.checkWriteArguments(new byte[4], -1, 1));
        assertThrows(IndexOutOfBoundsException.class,
                () -> WindowsRawByteChannel.checkWriteArguments(new byte[4], 0, -1));
        assertThrows(IndexOutOfBoundsException.class,
                () -> WindowsRawByteChannel.checkWriteArguments(new byte[4], 3, 2));
    }

    @Test
    void checkWritableRejectsAClosedChannel() {
        assertThrows(ClosedChannelException.class, () -> WindowsRawByteChannel.checkWritable(true));
    }

    @Test
    void checkWritableAcceptsAnOpenChannel() throws ClosedChannelException {
        WindowsRawByteChannel.checkWritable(false);
    }
}
