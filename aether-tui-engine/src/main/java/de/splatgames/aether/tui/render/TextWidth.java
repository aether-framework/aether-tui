package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.VisibleForTesting;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Measures how many terminal columns text occupies.
 *
 * <p>A terminal does not show one column per {@code char}: a Chinese ideograph or an emoji
 * takes two columns, a combining accent takes none and merges with the character before it,
 * and a flag is two code points drawn as one glyph. {@link ScreenBuffer} places text with
 * exactly the rules of this class, so any code that positions text next to or after other text
 * - alignment, a text input's cursor, truncation - must measure with this class too, or it
 * disagrees with what the buffer actually wrote.</p>
 *
 * <h2>The Width Rules</h2>
 * <ul>
 *   <li>{@link #ofCodePoint(int)} - the width of one code point: {@code 0}, {@code 1} or
 *       {@code 2}. Control characters, surrogates and the separators U+2028 and U+2029 are
 *       {@code 1}, because the buffer draws them as the replacement character U+FFFD.</li>
 *   <li>{@link #of(CharSequence)} - the width of a text: the text is split into grapheme
 *       clusters (user-perceived characters), each cluster is as wide as the sum of its code
 *       points but at most {@code 2}, and the cluster widths are added up. Only the first
 *       {@link Cell#MAX_SYMBOL_CODE_POINTS} code points of a cluster are kept and measured; the
 *       rest of an over-long cluster is dropped, exactly as the buffer drops it.</li>
 * </ul>
 *
 * <p>The tables follow the GNU C library's {@code wcwidth} in the {@code C.UTF-8} locale, plus
 * every code point Java classifies as an emoji with emoji presentation (except regional
 * indicators, which are narrow on their own). East-Asian ambiguous characters such as box
 * drawing are narrow.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>Text consisting only of printable ASCII is measured without segmentation. Other text is
 * segmented with a fresh {@link BreakIterator} per call, which allocates; measure a string once
 * per frame rather than once per character.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; every method may be called from any thread.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * String label = "漢字 OK";
 * int columns = TextWidth.of(label);            // 7
 * ScreenBuffer buffer = new ScreenBuffer(20, 1);
 * int left = (buffer.width() - columns) / 2;   // center the label
 * int end = buffer.putString(left, 0, label, Style.DEFAULT);
 * // end == left + columns
 * }</pre>
 *
 * @author Erik Pförtner
 * @see ScreenBuffer#putString(int, int, String, Style)
 * @see Cell#width()
 * @since 0.1.0
 */
public final class TextWidth {

    /**
     * U+FFFD REPLACEMENT CHARACTER, drawn in place of every control character and unpaired
     * surrogate so that such input stays visible without ever reaching the terminal.
     */
    private static final char REPLACEMENT = '\uFFFD';

    /**
     * U+2028 LINE SEPARATOR, the only code point of the category
     * {@link Character#LINE_SEPARATOR}.
     */
    private static final int LINE_SEPARATOR = 0x2028;

    /**
     * U+2029 PARAGRAPH SEPARATOR, the only code point of the category
     * {@link Character#PARAGRAPH_SEPARATOR}.
     */
    private static final int PARAGRAPH_SEPARATOR = 0x2029;

    /**
     * Inclusive [start, end] code point ranges of width 2, sorted. Derived by enumerating glibc
     * 2.36 wcwidth() in the C.UTF-8 locale over every code point and collecting the ranges that
     * return 2.
     *
     * <p>Stored flat as start, end, start, end, ... so that {@link #isWide(int)} can binary
     * search it without allocating pair objects. Never modified.</p>
     */
    @NotNull
    private static final int[] WIDE = {
            0x1100, 0x115F, 0x231A, 0x231B, 0x2329, 0x232A, 0x23E9, 0x23EC, 0x23F0, 0x23F0, 0x23F3, 0x23F3,
            0x25FD, 0x25FE, 0x2614, 0x2615, 0x2648, 0x2653, 0x267F, 0x267F, 0x2693, 0x2693, 0x26A1, 0x26A1,
            0x26AA, 0x26AB, 0x26BD, 0x26BE, 0x26C4, 0x26C5, 0x26CE, 0x26CE, 0x26D4, 0x26D4, 0x26EA, 0x26EA,
            0x26F2, 0x26F3, 0x26F5, 0x26F5, 0x26FA, 0x26FA, 0x26FD, 0x26FD, 0x2705, 0x2705, 0x270A, 0x270B,
            0x2728, 0x2728, 0x274C, 0x274C, 0x274E, 0x274E, 0x2753, 0x2755, 0x2757, 0x2757, 0x2795, 0x2797,
            0x27B0, 0x27B0, 0x27BF, 0x27BF, 0x2B1B, 0x2B1C, 0x2B50, 0x2B50, 0x2B55, 0x2B55, 0x2E80, 0x2E99,
            0x2E9B, 0x2EF3, 0x2F00, 0x2FD5, 0x2FF0, 0x2FFB, 0x3000, 0x3029, 0x302E, 0x303E, 0x3041, 0x3096,
            0x309B, 0x30FF, 0x3105, 0x312F, 0x3131, 0x318E, 0x3190, 0x31E3, 0x31F0, 0x321E, 0x3220, 0xA48C,
            0xA490, 0xA4C6, 0xA960, 0xA97C, 0xAC00, 0xD7A3, 0xF900, 0xFA6D, 0xFA70, 0xFAD9, 0xFE10, 0xFE19,
            0xFE30, 0xFE52, 0xFE54, 0xFE66, 0xFE68, 0xFE6B, 0xFF01, 0xFF60, 0xFFE0, 0xFFE6, 0x16FE0, 0x16FE3,
            0x16FF0, 0x16FF1, 0x17000, 0x187F7, 0x18800, 0x18CD5, 0x18D00, 0x18D08, 0x1AFF0, 0x1AFF3, 0x1AFF5, 0x1AFFB,
            0x1AFFD, 0x1AFFE, 0x1B000, 0x1B122, 0x1B150, 0x1B152, 0x1B164, 0x1B167, 0x1B170, 0x1B2FB, 0x1F004, 0x1F004,
            0x1F0CF, 0x1F0CF, 0x1F18E, 0x1F18E, 0x1F191, 0x1F19A, 0x1F200, 0x1F202, 0x1F210, 0x1F23B, 0x1F240, 0x1F248,
            0x1F250, 0x1F251, 0x1F260, 0x1F265, 0x1F300, 0x1F320, 0x1F32D, 0x1F335, 0x1F337, 0x1F37C, 0x1F37E, 0x1F393,
            0x1F3A0, 0x1F3CA, 0x1F3CF, 0x1F3D3, 0x1F3E0, 0x1F3F0, 0x1F3F4, 0x1F3F4, 0x1F3F8, 0x1F43E, 0x1F440, 0x1F440,
            0x1F442, 0x1F4FC, 0x1F4FF, 0x1F53D, 0x1F54B, 0x1F54E, 0x1F550, 0x1F567, 0x1F57A, 0x1F57A, 0x1F595, 0x1F596,
            0x1F5A4, 0x1F5A4, 0x1F5FB, 0x1F64F, 0x1F680, 0x1F6C5, 0x1F6CC, 0x1F6CC, 0x1F6D0, 0x1F6D2, 0x1F6D5, 0x1F6D7,
            0x1F6DD, 0x1F6DF, 0x1F6EB, 0x1F6EC, 0x1F6F4, 0x1F6FC, 0x1F7E0, 0x1F7EB, 0x1F7F0, 0x1F7F0, 0x1F90C, 0x1F93A,
            0x1F93C, 0x1F945, 0x1F947, 0x1F9FF, 0x1FA70, 0x1FA74, 0x1FA78, 0x1FA7C, 0x1FA80, 0x1FA86, 0x1FA90, 0x1FAAC,
            0x1FAB0, 0x1FABA, 0x1FAC0, 0x1FAC5, 0x1FAD0, 0x1FAD9, 0x1FAE0, 0x1FAE7, 0x1FAF0, 0x1FAF6, 0x20000, 0x2A6DF,
            0x2A700, 0x2B738, 0x2B740, 0x2B81D, 0x2B820, 0x2CEA1, 0x2CEB0, 0x2EBE0, 0x2F800, 0x2FA1D, 0x30000, 0x3134A
    };

    /**
     * Prevents instantiation; {@code TextWidth} only has static methods.
     */
    private TextWidth() {
    }

    /**
     * Returns the number of columns a single code point occupies.
     *
     * <p>The rules are applied in this order:</p>
     * <ol>
     *   <li>{@code 1} for control characters, surrogate code points, U+2028 LINE SEPARATOR and
     *       U+2029 PARAGRAPH SEPARATOR - the buffer never sends them to the terminal but draws
     *       U+FFFD instead;</li>
     *   <li>{@code 0} for non-spacing marks, enclosing marks and format characters (such as
     *       U+0301, U+200B, U+200D, U+FE0F), except the visible format characters U+00AD,
     *       U+0600..U+0605, U+06DD, U+070F, U+0890..U+0891, U+08E2, U+110BD and U+110CD, and for
     *       the Hangul medial vowels and final consonants U+1160..U+11FF and
     *       U+D7B0..U+D7FF;</li>
     *   <li>{@code 2} for East Asian wide and fullwidth characters and emoji with emoji
     *       presentation, except regional indicators U+1F1E6..U+1F1FF;</li>
     *   <li>{@code 1} for everything else, including unassigned and private-use code points and
     *       East-Asian ambiguous characters such as U+2500.</li>
     * </ol>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextWidth.ofCodePoint('a');      // 1
     * TextWidth.ofCodePoint(0x6F22);   // 2 (漢)
     * TextWidth.ofCodePoint(0x0301);   // 0 (combining acute accent)
     * TextWidth.ofCodePoint(0x1F600);  // 2 (grinning face)
     * }</pre>
     *
     * @param codePoint the code point to measure, {@code 0..0x10FFFF}
     * @return {@code 0}, {@code 1} or {@code 2}
     * @throws IllegalArgumentException if {@code codePoint} is not a valid Unicode code point
     */
    @Contract(pure = true)
    @Range(from = 0, to = 2)
    public static int ofCodePoint(@Range(from = 0, to = 0x10FFFF) final int codePoint) {
        if (!Character.isValidCodePoint(codePoint)) {
            throw new IllegalArgumentException("not a valid code point: " + codePoint);
        }
        final int type = Character.getType(codePoint);
        if (isReplaced(codePoint, type)) {
            return 1;
        }
        if (isZeroWidth(codePoint, type)) {
            return 0;
        }
        if (isWide(codePoint)
                || (Character.isEmojiPresentation(codePoint) && !(codePoint >= 0x1F1E6 && codePoint <= 0x1F1FF))) {
            return 2;
        }
        return 1;
    }

    /**
     * Returns the number of columns a text occupies when written into a {@link ScreenBuffer}.
     *
     * <p>Control characters, unpaired surrogates and the separators U+2028 and U+2029 count as one
     * column each, because the buffer replaces them with U+FFFD before segmenting (so
     * {@code "\r\n"} is two columns). The text is then split into grapheme clusters; each cluster
     * contributes the sum of the widths of its first {@link Cell#MAX_SYMBOL_CODE_POINTS} code
     * points, capped at {@code 2}. Zero-width clusters, such as a combining mark with nothing to
     * combine with, contribute nothing.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TextWidth.of("");                  // 0
     * TextWidth.of("e" + "\u0301");      // 1: e followed by a combining acute accent
     * TextWidth.of("漢字");               // 4
     * TextWidth.of("\u2764\uFE0F");      // 1: heart followed by variation selector 16
     * TextWidth.of(new String(Character.toChars(0x1F1E9))
     *         + new String(Character.toChars(0x1F1EA))); // 2: one flag, two regional indicators
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the length of the text; printable ASCII takes a fast path without
     * allocation beyond the scan.</p>
     *
     * @param text the text to measure; must not be {@code null}
     * @return the number of columns, never negative; equal to the number of columns
     *         {@link ScreenBuffer#putString(int, int, String, Style)} advances for the same text
     * @throws NullPointerException if {@code text} is {@code null}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public static int of(@NotNull final CharSequence text) {
        Objects.requireNonNull(text, "text");
        if (isPrintableAscii(text)) {
            return text.length();
        }
        int width = 0;
        for (final String cluster : clusters(text)) {
            width += clusterWidth(cluster);
        }
        return width;
    }

    /**
     * Replaces every control character, every unpaired surrogate, U+2028 LINE SEPARATOR and
     * U+2029 PARAGRAPH SEPARATOR with U+FFFD.
     *
     * <p>The two separators are not control characters by their category, but a terminal does
     * not agree on a width for them: some draw nothing and move the rest of the row left.</p>
     *
     * <p>Replacing before segmentation matters: {@code "\r\n"} is a single grapheme cluster,
     * but must become two replacement cells.</p>
     *
     * <p>Only {@link #clusters(CharSequence)} calls this method in production; it is
     * package-private so that the replacement can be tested on its own.</p>
     *
     * @param text the text; must not be {@code null}
     * @return the text's string form, unchanged (the same {@code String} instance if
     *         {@code text} is a {@code String}) if nothing needed replacing; never {@code null}
     * @throws NullPointerException if {@code text} is {@code null}
     */
    @VisibleForTesting
    @Contract(pure = true)
    @NotNull
    static String sanitize(@NotNull final CharSequence text) {
        Objects.requireNonNull(text, "text");
        final String string = text.toString();
        StringBuilder out = null;
        int i = 0;
        while (i < string.length()) {
            final int codePoint = string.codePointAt(i);
            final int length = Character.charCount(codePoint);
            final boolean replace = isReplaced(codePoint, Character.getType(codePoint));
            if (replace && out == null) {
                out = new StringBuilder(string.length());
                out.append(string, 0, i);
            }
            if (out != null) {
                if (replace) {
                    out.append(REPLACEMENT);
                } else {
                    out.appendCodePoint(codePoint);
                }
            }
            i += length;
        }
        return out == null ? string : out.toString();
    }

    /**
     * Sanitizes the text and splits it into extended grapheme clusters.
     *
     * <p>A new {@link BreakIterator} is created per call because instances are not
     * thread-safe. A cluster of more than {@link Cell#MAX_SYMBOL_CODE_POINTS} code points is cut
     * to its first {@code MAX_SYMBOL_CODE_POINTS} code points, so that every returned cluster fits
     * into one {@link Cell}.</p>
     *
     * <p>Package-private because {@link Cell} and {@link ScreenBuffer} must segment text with
     * exactly the rules used for measuring it.</p>
     *
     * @param text the text; must not be {@code null}
     * @return a new, modifiable list of the clusters in order, each of at most
     *         {@link Cell#MAX_SYMBOL_CODE_POINTS} code points; empty for empty text; never
     *         {@code null}
     * @throws NullPointerException if {@code text} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static List<String> clusters(@NotNull final CharSequence text) {
        final String string = sanitize(text);
        final List<String> result = new ArrayList<>(string.length());
        if (isPrintableAscii(string)) {
            for (int i = 0; i < string.length(); i++) {
                result.add(String.valueOf(string.charAt(i)));
            }
            return result;
        }
        final BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
        iterator.setText(string);
        int start = iterator.first();
        for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
            result.add(string.substring(start, limitClusterEnd(string, start, end)));
        }
        return result;
    }

    /**
     * Returns the end of the part of a cluster that is kept: the cluster's end, or the index after
     * its {@link Cell#MAX_SYMBOL_CODE_POINTS}-th code point if it has more.
     *
     * <p>Without the limit one cluster - a letter followed by thousands of combining marks - would
     * end up in a single cell and be written to the terminal in every frame that changes it.</p>
     *
     * @param string the text the cluster belongs to; must not be {@code null}
     * @param start  the index of the cluster's first {@code char}
     * @param end    the index after the cluster's last {@code char}
     * @return an index in {@code (start, end]} at a code point boundary
     */
    @Contract(pure = true)
    private static int limitClusterEnd(@NotNull final String string, final int start, final int end) {
        if (end - start <= Cell.MAX_SYMBOL_CODE_POINTS) {
            return end;
        }
        // offsetByCodePoints would scan to the limit too; this stops at end for a short cluster.
        int index = start;
        int codePoints = 0;
        while (index < end && codePoints < Cell.MAX_SYMBOL_CODE_POINTS) {
            index += Character.charCount(string.codePointAt(index));
            codePoints++;
        }
        return index;
    }

    /**
     * Returns the width of one grapheme cluster: the sum of the widths of its first
     * {@link Cell#MAX_SYMBOL_CODE_POINTS} code points, at most 2.
     *
     * <p>Package-private because {@link Cell} and {@link ScreenBuffer} measure clusters they have
     * already segmented; the scan stops as soon as the cap is reached.</p>
     *
     * @param cluster one grapheme cluster; must not be {@code null}
     * @return {@code 0}, {@code 1} or {@code 2}
     * @throws NullPointerException if {@code cluster} is {@code null}
     */
    @Contract(pure = true)
    @Range(from = 0, to = 2)
    static int clusterWidth(@NotNull final String cluster) {
        int width = 0;
        int i = 0;
        int codePoints = 0;
        while (i < cluster.length() && width < 2 && codePoints < Cell.MAX_SYMBOL_CODE_POINTS) {
            final int codePoint = cluster.codePointAt(i);
            width += ofCodePoint(codePoint);
            i += Character.charCount(codePoint);
            codePoints++;
        }
        return Math.min(2, width);
    }

    /**
     * Returns whether the buffer draws a code point as U+FFFD instead of sending it.
     *
     * <p>Kept in one place so that measuring, sanitizing and the validation of {@link Cell} agree
     * on the set.</p>
     *
     * @param codePoint the code point
     * @param type      its general category, as returned by {@link Character#getType(int)}
     * @return {@code true} for control characters, surrogates, U+2028 and U+2029
     */
    @Contract(pure = true)
    static boolean isReplaced(final int codePoint, final int type) {
        return type == Character.CONTROL || type == Character.SURROGATE
                || codePoint == LINE_SEPARATOR || codePoint == PARAGRAPH_SEPARATOR;
    }

    /**
     * Returns whether a code point that is neither a control character nor a surrogate occupies
     * no column.
     *
     * <p>The general category is passed in rather than looked up again because
     * {@link #ofCodePoint(int)} has already computed it.</p>
     *
     * @param codePoint the valid code point to classify
     * @param type      the code point's general category, as returned by
     *                  {@link Character#getType(int)}
     * @return {@code true} for non-spacing marks, enclosing marks and format characters other
     *         than the visible format characters, and for the Hangul medial vowels and final
     *         consonants
     */
    @Contract(pure = true)
    private static boolean isZeroWidth(@Range(from = 0, to = 0x10FFFF) final int codePoint, final int type) {
        if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || type == Character.FORMAT) {
            return !isVisibleFormatCharacter(codePoint);
        }
        return (codePoint >= 0x1160 && codePoint <= 0x11FF) || (codePoint >= 0xD7B0 && codePoint <= 0xD7FF);
    }

    /**
     * Returns whether a format character is drawn with a visible glyph and therefore takes one
     * column.
     *
     * <p>These are the exceptions glibc's {@code wcwidth} makes to the rule that format
     * characters have width zero: the soft hyphen and the prepended concatenation marks.</p>
     *
     * @param codePoint the code point to check
     * @return {@code true} for U+00AD, U+0600..U+0605, U+06DD, U+070F, U+0890..U+0891, U+08E2,
     *         U+110BD and U+110CD
     */
    @Contract(pure = true)
    private static boolean isVisibleFormatCharacter(@Range(from = 0, to = 0x10FFFF) final int codePoint) {
        return codePoint == 0x00AD
                || (codePoint >= 0x0600 && codePoint <= 0x0605)
                || codePoint == 0x06DD
                || codePoint == 0x070F
                || codePoint == 0x0890 || codePoint == 0x0891
                || codePoint == 0x08E2
                || codePoint == 0x110BD
                || codePoint == 0x110CD;
    }

    /**
     * Returns whether a code point lies in one of the {@link #WIDE} ranges.
     *
     * @param codePoint the code point to look up
     * @return {@code true} if some range in {@link #WIDE} contains {@code codePoint}
     */
    @Contract(pure = true)
    private static boolean isWide(@Range(from = 0, to = 0x10FFFF) final int codePoint) {
        // Binary search over the pair starts; the insertion point locates the candidate range.
        int low = 0;
        int high = WIDE.length / 2 - 1;
        while (low <= high) {
            final int mid = (low + high) >>> 1;
            final int start = WIDE[mid * 2];
            final int end = WIDE[mid * 2 + 1];
            if (codePoint < start) {
                high = mid - 1;
            } else if (codePoint > end) {
                low = mid + 1;
            } else {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns whether a text consists only of the printable ASCII characters U+0020..U+007E.
     *
     * <p>Such text needs neither sanitizing nor grapheme segmentation: every character is its own
     * cluster of width one. Checking this first keeps the common case free of a
     * {@link BreakIterator}.</p>
     *
     * @param text the text to scan; must not be {@code null}
     * @return {@code true} if every character is printable ASCII, including for empty text
     */
    @Contract(pure = true)
    private static boolean isPrintableAscii(@NotNull final CharSequence text) {
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }
}
