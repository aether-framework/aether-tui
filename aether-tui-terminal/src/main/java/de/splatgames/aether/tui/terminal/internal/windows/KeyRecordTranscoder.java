package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.VisibleForTesting;

import java.lang.foreign.MemorySegment;
import java.util.Objects;

import static java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;

/**
 * Turns console {@code INPUT_RECORD}s into the UTF-8 bytes the terminal channel delivers.
 *
 * <p>{@code ReadConsoleInputW} yields key records carrying one UTF-16 code unit each, while the
 * channel contract is a byte stream. With VT input enabled the console enqueues every character
 * and every byte of a VT sequence as its own key-down record, so decoding is a per-record
 * transcoding step with two pieces of state: a high surrogate waiting for its low half, which may
 * arrive in the next batch of records, and encoded bytes that did not fit into the caller's
 * buffer.</p>
 *
 * <h2>Decoding Rules - Quick Reference</h2>
 * <ul>
 *   <li>records that are not {@code KEY_EVENT}s (mouse, window buffer size, menu, focus, unknown
 *       types) and key-up records are skipped; any non-zero {@code bKeyDown} means down;</li>
 *   <li>the one exception is a key-up record for {@code VK_MENU} (Alt) with
 *       {@code NUMLOCK_ON} set in {@code dwControlKeyState} and a non-zero {@code UnicodeChar}:
 *       the console delivers an Alt-Numpad composed character only on that release, so it is
 *       decoded as if it were a key-down with a repeat count of one;</li>
 *   <li>a {@code UnicodeChar} of {@code 0} is skipped, so modifier-only key records never inject
 *       NUL bytes;</li>
 *   <li>a BMP character is encoded as 1 to 3 UTF-8 bytes, {@code wRepeatCount} times, where a
 *       repeat count of {@code 0} counts as one;</li>
 *   <li>a high surrogate is held until the next character; a following low surrogate completes it
 *       to one 4-byte sequence, anything else first emits {@code EF BF BD} (U+FFFD) for the lone
 *       high surrogate; skipped records in between do not break the pair;</li>
 *   <li>a lone low surrogate emits {@code EF BF BD}; the repeat count is ignored for surrogates.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. The channel uses one instance only while holding its read lock, which hands
 * the state safely from one reading thread to the next.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * KeyRecordTranscoder transcoder = new KeyRecordTranscoder();
 * transcoder.decode(records, recordsRead);          // records from ReadConsoleInputW
 * byte[] buffer = new byte[64];
 * int n = transcoder.drain(buffer, 0, buffer.length);
 * }</pre>
 *
 * @author Erik Pförtner
 * @see WindowsRawByteChannel
 * @since 0.1.0
 */
@ApiStatus.Internal
final class KeyRecordTranscoder {

    /** The initial size of the pending byte buffer; enough for a burst of typed or pasted text. */
    private static final int INITIAL_CAPACITY = 256;

    /**
     * The largest array size requested; some JVMs reserve header words in an array, so sizes just
     * below {@link Integer#MAX_VALUE} can fail even with enough memory.
     */
    private static final int MAX_CAPACITY = Integer.MAX_VALUE - 8;

    /** The UTF-8 encoding of U+FFFD REPLACEMENT CHARACTER, emitted for an unpaired surrogate. */
    @NotNull
    private static final byte[] REPLACEMENT = {(byte) 0xEF, (byte) 0xBF, (byte) 0xBD};

    /**
     * The encoded bytes not yet drained, at indices {@link #start} (inclusive) to {@link #end}
     * (exclusive); grown by doubling when a decode does not fit.
     */
    @NotNull
    private byte[] pending = new byte[INITIAL_CAPACITY];

    /** The index of the oldest pending byte. */
    private int start;

    /** The index after the newest pending byte. */
    private int end;

    /**
     * The high surrogate waiting for its low half, or {@code 0} when none is held; {@code 0} is
     * never a surrogate, so it can mark absence.
     */
    private char heldHighSurrogate;

    /**
     * Creates a transcoder with no pending bytes and no held surrogate.
     */
    KeyRecordTranscoder() {
    }

    /**
     * Decodes {@code count} consecutive {@code INPUT_RECORD}s and appends their bytes to the pending
     * bytes.
     *
     * <p>Record {@code i} starts at byte {@code i * 20}. Members are read with unaligned access, so
     * {@code records} may be native memory or a heap array. The rules are listed in the class
     * documentation, including the Alt-Numpad exception for an otherwise-skipped key-up
     * record.</p>
     *
     * @param records the records; must not be {@code null}
     * @param count   the number of records to decode
     * @throws NullPointerException      if {@code records} is {@code null}
     * @throws IllegalArgumentException  if {@code count} is negative
     * @throws IndexOutOfBoundsException if {@code records} holds fewer than {@code count} records
     * @throws OutOfMemoryError          if the pending bytes would exceed the maximum array size
     */
    void decode(@NotNull final MemorySegment records, @Range(from = 0, to = Integer.MAX_VALUE) final int count) {
        Objects.requireNonNull(records, "records");
        if (count < 0) {
            throw new IllegalArgumentException("count must not be negative: " + count);
        }
        Objects.checkFromIndexSize(0L, count * WindowsConsole.INPUT_RECORD_SIZE, records.byteSize());
        for (int i = 0; i < count; i++) {
            final long base = i * WindowsConsole.INPUT_RECORD_SIZE;
            final int eventType = records.get(JAVA_SHORT_UNALIGNED, base + WindowsConsole.EVENT_TYPE_OFFSET) & 0xFFFF;
            if (eventType != WindowsConsole.KEY_EVENT) {
                continue;
            }
            final char unit = (char) records.get(JAVA_SHORT_UNALIGNED, base + WindowsConsole.UNICODE_CHAR_OFFSET);
            if (records.get(JAVA_INT_UNALIGNED, base + WindowsConsole.KEY_DOWN_OFFSET) == 0) {
                if (isAltNumpadRelease(records, base, unit)) {
                    decodeUnit(unit, 1);
                }
                continue;
            }
            if (unit == 0) {
                continue;
            }
            final int repeat = records.get(JAVA_SHORT_UNALIGNED, base + WindowsConsole.REPEAT_COUNT_OFFSET) & 0xFFFF;
            decodeUnit(unit, Math.max(1, repeat));
        }
    }

    /**
     * Tells whether a key-up record is the Alt release that carries an Alt-Numpad composed
     * character.
     *
     * <p>The console does not translate an Alt-Numpad code point (typed by holding Alt and typing
     * digits on the numeric keypad with Num Lock on) into a character on its own; the composed
     * character arrives only in the {@code UnicodeChar} of the key-up record for {@code VK_MENU},
     * with {@code NUMLOCK_ON} set in {@code dwControlKeyState}. Every other key-up record, and an
     * Alt release without a composed character, is not this case.</p>
     *
     * @param records the records passed to {@link #decode(MemorySegment, int)}; must not be
     *                {@code null}
     * @param base    the byte offset of the record being examined
     * @param unit    the {@code UnicodeChar} already read from the record at {@code base}
     * @return {@code true} if the record is an Alt-Numpad composition release with a non-zero unit
     */
    @Contract(pure = true)
    private static boolean isAltNumpadRelease(@NotNull final MemorySegment records, final long base,
                                              final char unit) {
        if (unit == 0) {
            return false;
        }
        final int virtualKey = records.get(JAVA_SHORT_UNALIGNED, base + WindowsConsole.VIRTUAL_KEY_CODE_OFFSET)
                & 0xFFFF;
        if (virtualKey != WindowsConsole.VK_MENU) {
            return false;
        }
        final int controlKeyState = records.get(JAVA_INT_UNALIGNED, base + WindowsConsole.CONTROL_KEY_STATE_OFFSET);
        return (controlKeyState & WindowsConsole.NUMLOCK_ON) != 0;
    }

    /**
     * Applies the surrogate and repeat rules to one delivered code unit.
     *
     * @param unit   the non-zero UTF-16 code unit of a key-down record
     * @param repeat how often the record repeats the unit, at least 1
     */
    private void decodeUnit(final char unit, final int repeat) {
        if (this.heldHighSurrogate != 0) {
            final char high = this.heldHighSurrogate;
            this.heldHighSurrogate = 0;
            if (Character.isLowSurrogate(unit)) {
                appendCodePoint(Character.toCodePoint(high, unit));
                return;
            }
            append(REPLACEMENT, REPLACEMENT.length);
        }
        if (Character.isHighSurrogate(unit)) {
            this.heldHighSurrogate = unit;
        } else if (Character.isLowSurrogate(unit)) {
            append(REPLACEMENT, REPLACEMENT.length);
        } else {
            final byte[] encoded = new byte[3];
            final int length = encodeBmp(unit, encoded);
            ensureRoom((long) length * repeat);
            for (int r = 0; r < repeat; r++) {
                append(encoded, length);
            }
        }
    }

    /**
     * Encodes a BMP code unit that is not a surrogate as UTF-8.
     *
     * @param unit   the code unit
     * @param target an array of at least 3 bytes receiving the encoding at index 0; must not be
     *               {@code null}
     * @return the number of bytes written, 1 to 3
     */
    private static int encodeBmp(final char unit, @NotNull final byte[] target) {
        if (unit < 0x80) {
            target[0] = (byte) unit;
            return 1;
        }
        if (unit < 0x800) {
            target[0] = (byte) (0xC0 | (unit >> 6));
            target[1] = (byte) (0x80 | (unit & 0x3F));
            return 2;
        }
        target[0] = (byte) (0xE0 | (unit >> 12));
        target[1] = (byte) (0x80 | ((unit >> 6) & 0x3F));
        target[2] = (byte) (0x80 | (unit & 0x3F));
        return 3;
    }

    /**
     * Appends the 4-byte UTF-8 encoding of a supplementary code point.
     *
     * @param codePoint a code point from U+10000 to U+10FFFF
     */
    private void appendCodePoint(final int codePoint) {
        final byte[] encoded = {
                (byte) (0xF0 | (codePoint >> 18)),
                (byte) (0x80 | ((codePoint >> 12) & 0x3F)),
                (byte) (0x80 | ((codePoint >> 6) & 0x3F)),
                (byte) (0x80 | (codePoint & 0x3F))
        };
        append(encoded, encoded.length);
    }

    /**
     * Appends the first bytes of an array to the pending bytes, growing the buffer if needed.
     *
     * @param bytes  the source; must not be {@code null}
     * @param length the number of leading bytes of {@code bytes} to append
     * @throws OutOfMemoryError if the pending bytes would exceed the maximum array size
     */
    private void append(@NotNull final byte[] bytes, final int length) {
        ensureRoom(length);
        System.arraycopy(bytes, 0, this.pending, this.end, length);
        this.end += length;
    }

    /**
     * Makes room for {@code extra} more bytes after {@link #end}.
     *
     * <p>First moves the pending bytes to the start of the buffer; only if that is not enough is a
     * larger array allocated, at least twice the current size. The size is computed in
     * {@code long} so that a large repeat count cannot overflow into a too small array.</p>
     *
     * @param extra the number of bytes about to be appended, not negative
     * @throws OutOfMemoryError if the pending bytes would exceed the maximum array size
     */
    private void ensureRoom(final long extra) {
        if (this.end + extra <= this.pending.length) {
            return;
        }
        final int size = this.end - this.start;
        final long needed = size + extra;
        if (needed > MAX_CAPACITY) {
            throw new OutOfMemoryError("pending console input exceeds the maximum array size: " + needed);
        }
        if (needed <= this.pending.length) {
            System.arraycopy(this.pending, this.start, this.pending, 0, size);
        } else {
            final int capacity = (int) Math.min(MAX_CAPACITY, Math.max(needed, 2L * this.pending.length));
            final byte[] grown = new byte[capacity];
            System.arraycopy(this.pending, this.start, grown, 0, size);
            this.pending = grown;
        }
        this.start = 0;
        this.end = size;
    }

    /**
     * Moves the oldest pending bytes into a caller's array.
     *
     * <p>Copies {@code min(length, pending)} bytes to {@code buffer[offset]} and removes them from
     * the pending bytes; bytes of {@code buffer} outside the returned range are left untouched.</p>
     *
     * @param buffer the array receiving the bytes; must not be {@code null}
     * @param offset the index in {@code buffer} of the first byte
     * @param length the maximum number of bytes to copy
     * @return the number of bytes copied, {@code 0} if nothing is pending or {@code length} is zero
     * @throws NullPointerException      if {@code buffer} is {@code null}
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} is negative or
     *                                   {@code offset + length > buffer.length}
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    int drain(@NotNull final byte[] buffer,
                                                      @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                                                      @Range(from = 0, to = Integer.MAX_VALUE) final int length) {
        Objects.requireNonNull(buffer, "buffer");
        Objects.checkFromIndexSize(offset, length, buffer.length);
        final int count = Math.min(length, this.end - this.start);
        System.arraycopy(this.pending, this.start, buffer, offset, count);
        this.start += count;
        if (this.start == this.end) {
            this.start = 0;
            this.end = 0;
        }
        return count;
    }

    /**
     * Tells whether decoded bytes are waiting to be drained.
     *
     * @return {@code true} if at least one byte is pending
     */
    @Contract(pure = true)
    boolean hasPending() {
        return this.end > this.start;
    }

    /**
     * Tells whether a high surrogate is held for the next record.
     *
     * @return {@code true} if a high surrogate waits for its low half
     */
    @VisibleForTesting
    @Contract(pure = true)
    boolean holdsHighSurrogate() {
        return this.heldHighSurrogate != 0;
    }
}
