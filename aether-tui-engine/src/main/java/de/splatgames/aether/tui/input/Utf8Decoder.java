package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * The WHATWG "UTF-8 decoder" step, one byte at a time.
 *
 * <p>This exists because {@link InputDecoder} needs UTF-8 decoding in two shapes: byte by byte
 * for key input, where a character may be split across reads and an unexpected byte must go
 * back to the key parser (for example an ESC that starts an escape sequence), and as a whole
 * buffer for paste content. The JDK decoder cannot serve the first shape, and for encoded
 * surrogates such as {@code ED A0 80} it emits one replacement character where the Unicode best
 * practice emits three; one implementation of the standard algorithm keeps both paths
 * consistent.</p>
 *
 * <p>An instance is mutable and confined to the thread of its owner.</p>
 *
 * @author Erik Pförtner
 * @see InputDecoder
 * @since 0.1.0
 */
final class Utf8Decoder {

    /**
     * Result of {@link #accept(int)}: the byte was consumed and the character needs more bytes.
     *
     * <p>Negative, like the other two status values, so that every non-negative result is a
     * code point.</p>
     */
    static final int INCOMPLETE = -1;

    /**
     * Result of {@link #accept(int)}: the byte was consumed; it cannot start a character.
     *
     * <p>Only returned while no character is pending, so no earlier byte is lost.</p>
     */
    static final int ERROR = -2;

    /**
     * Result of {@link #accept(int)}: the byte was not consumed; it broke the pending character,
     * which is discarded.
     *
     * <p>The caller reports the discarded character as one error and feeds the same byte again,
     * because the byte may start a new character or be meaningful to the caller on its own.</p>
     */
    static final int ERROR_RESTORE = -3;

    /** The code point {@link #decode(byte[], int, int)} substitutes for every error: {@code U+FFFD}. */
    private static final int REPLACEMENT = 0xFFFD;

    /** The bits of the pending character collected so far; {@code 0} when nothing is pending. */
    private int codePoint;

    /** The number of continuation bytes of the pending character accepted so far. */
    private int bytesSeen;

    /**
     * The number of continuation bytes the pending character needs in total; {@code 0} when no
     * character is pending, which is the state test of {@link #isIncomplete()}.
     */
    private int bytesNeeded;

    /**
     * The smallest byte the next continuation byte may be; raised above {@code 0x80} after the
     * lead bytes {@code E0} and {@code F0} to reject overlong encodings.
     */
    private int lowerBoundary = 0x80;

    /**
     * The largest byte the next continuation byte may be; lowered below {@code 0xBF} after the
     * lead bytes {@code ED} and {@code F4} to reject surrogates and values above
     * {@code U+10FFFF}.
     */
    private int upperBoundary = 0xBF;

    /**
     * Creates a decoder with no pending character.
     *
     * <p>Package-private like the class: {@link InputDecoder} keeps one instance for key input,
     * and {@link #decode(byte[], int, int)} creates one per call.</p>
     */
    Utf8Decoder() {
    }

    /**
     * Feeds one byte.
     *
     * <p>The byte is taken as an {@code int} already masked with {@code & 0xFF}, so that a signed
     * Java {@code byte} passed by mistake fails loudly instead of decoding as a different value.
     * A complete code point is never a surrogate, never an overlong encoding and never above
     * {@code U+10FFFF}; it may be a control character, which the caller classifies.</p>
     *
     * @param unsignedByte the byte, {@code 0..255}
     * @return a complete code point ({@code 0..0x10FFFF}), {@link #INCOMPLETE}, {@link #ERROR} or
     *         {@link #ERROR_RESTORE}
     * @throws IllegalArgumentException if {@code unsignedByte} is outside {@code 0..255}
     */
    @Range(from = ERROR_RESTORE, to = 0x10FFFF)
    int accept(@Range(from = 0, to = 0xFF) final int unsignedByte) {
        if (unsignedByte < 0 || unsignedByte > 0xFF) {
            throw new IllegalArgumentException("unsignedByte must be in [0, 255]: " + unsignedByte);
        }
        if (this.bytesNeeded == 0) {
            if (unsignedByte <= 0x7F) {
                return unsignedByte;
            }
            if (unsignedByte >= 0xC2 && unsignedByte <= 0xDF) {
                this.bytesNeeded = 1;
                this.codePoint = unsignedByte & 0x1F;
            } else if (unsignedByte >= 0xE0 && unsignedByte <= 0xEF) {
                if (unsignedByte == 0xE0) {
                    this.lowerBoundary = 0xA0;
                }
                if (unsignedByte == 0xED) {
                    this.upperBoundary = 0x9F;
                }
                this.bytesNeeded = 2;
                this.codePoint = unsignedByte & 0x0F;
            } else if (unsignedByte >= 0xF0 && unsignedByte <= 0xF4) {
                if (unsignedByte == 0xF0) {
                    this.lowerBoundary = 0x90;
                }
                if (unsignedByte == 0xF4) {
                    this.upperBoundary = 0x8F;
                }
                this.bytesNeeded = 3;
                this.codePoint = unsignedByte & 0x07;
            } else {
                return ERROR;
            }
            return INCOMPLETE;
        }
        if (unsignedByte < this.lowerBoundary || unsignedByte > this.upperBoundary) {
            reset();
            return ERROR_RESTORE;
        }
        this.lowerBoundary = 0x80;
        this.upperBoundary = 0xBF;
        this.codePoint = (this.codePoint << 6) | (unsignedByte & 0x3F);
        this.bytesSeen++;
        if (this.bytesSeen != this.bytesNeeded) {
            return INCOMPLETE;
        }
        final int result = this.codePoint;
        reset();
        return result;
    }

    /**
     * Returns whether a character has been started but not completed.
     *
     * <p>Lets a caller that reaches the end of its input, or a timeout, decide whether a
     * truncated character must still be reported.</p>
     *
     * @return {@code true} while more bytes are needed, {@code false} when no character is
     *         pending
     */
    @Contract(pure = true)
    boolean isIncomplete() {
        return this.bytesNeeded != 0;
    }

    /**
     * Discards a started character and returns the decoder to its initial state.
     *
     * <p>Reports nothing: a caller that wants the discarded character to count as an error emits
     * the replacement itself. Calling it with nothing pending is harmless.</p>
     */
    void reset() {
        this.codePoint = 0;
        this.bytesSeen = 0;
        this.bytesNeeded = 0;
        this.lowerBoundary = 0x80;
        this.upperBoundary = 0xBF;
    }

    /**
     * Decodes a whole byte range, replacing every error with {@code U+FFFD} and a trailing
     * incomplete character with one {@code U+FFFD}.
     *
     * <p>Uses a fresh decoder, so the result does not depend on any other instance, and applies
     * exactly the per-byte rules of {@link #accept(int)}: a byte that breaks a pending character
     * yields one replacement and is then decoded again. Control characters, ESC included, are
     * kept as they are.</p>
     *
     * @param bytes  the bytes; must not be {@code null}; not modified and not retained
     * @param offset the first byte to decode; must not be negative
     * @param length the number of bytes to decode; must not be negative, may be zero
     * @return the decoded text, empty for an empty range; never {@code null}
     * @throws NullPointerException      if {@code bytes} is {@code null}
     * @throws IndexOutOfBoundsException if the range is outside {@code bytes}
     */
    @Contract(pure = true)
    @NotNull
    static String decode(@NotNull final byte[] bytes,
                         @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                         @Range(from = 0, to = Integer.MAX_VALUE) final int length) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.checkFromIndexSize(offset, length, bytes.length);
        final Utf8Decoder decoder = new Utf8Decoder();
        final StringBuilder text = new StringBuilder(length);
        int index = offset;
        final int end = offset + length;
        while (index < end) {
            final int result = decoder.accept(bytes[index] & 0xFF);
            if (result >= 0) {
                text.appendCodePoint(result);
            } else if (result == ERROR) {
                text.appendCodePoint(REPLACEMENT);
            } else if (result == ERROR_RESTORE) {
                text.appendCodePoint(REPLACEMENT);
                continue;
            }
            index++;
        }
        if (decoder.isIncomplete()) {
            text.appendCodePoint(REPLACEMENT);
        }
        return text.toString();
    }
}
