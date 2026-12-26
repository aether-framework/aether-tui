package de.splatgames.aether.tui.widgets.internal;

import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.text.BreakIterator;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/**
 * An index of one line of text by grapheme cluster: where each cluster starts in the string and in
 * which display column it starts on screen.
 *
 * <p>A widget that edits or truncates a single line cannot work in {@code char}s or code points: a
 * user-perceived character may be several code points (an accented letter, a flag, an emoji
 * family), and it may be zero, one or two terminal columns wide. {@code GraphemeLine} splits the
 * text into extended grapheme clusters exactly as {@link ScreenBuffer} does and measures every
 * cluster with {@link TextWidth}, so a cursor column, a scroll offset or a truncation point computed
 * from it agrees with what the buffer draws.</p>
 *
 * <h2>Positions</h2>
 * <p>Clusters are numbered {@code 0} to {@link #clusterCount()} {@code - 1}. The number
 * {@code clusterCount()} itself is the <em>end position</em>, after the last cluster; it is valid
 * wherever a position between clusters is meant:</p>
 * <ul>
 *   <li>{@link #start(int)}, {@link #column(int)} - the UTF-16 index and the display column where a
 *       cluster starts; for the end position the length of the text and {@link #totalWidth()};</li>
 *   <li>{@link #width(int)}, {@link #cluster(int)}, {@link #isWhitespace(int)} - properties of one
 *       cluster; the end position is not a cluster and is rejected;</li>
 *   <li>{@link #floorCluster(int)}, {@link #ceilCluster(int)} - the position at or before, or at or
 *       after, a UTF-16 index, for moving an arbitrary index onto a cluster boundary;</li>
 *   <li>{@link #ceilColumn(int)} - the first position starting at or after a display column, for
 *       scrolling and truncation.</li>
 * </ul>
 *
 * <h2>Accepted Text</h2>
 * <p>{@link #of(String)} rejects control characters and unpaired surrogates: the buffer draws each
 * of them as a replacement character, which would make the per-cluster widths disagree with the
 * drawn text. {@link #sanitize(CharSequence)} turns arbitrary input - a paste, a file name - into
 * accepted single-line text first.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>{@link #of(String)} is linear in the length of the text. Text consisting only of printable
 * ASCII is indexed without segmentation; other text is segmented with one {@link BreakIterator}.
 * Every query afterwards is constant time, except {@link #floorCluster(int)},
 * {@link #ceilCluster(int)} and {@link #ceilColumn(int)}, which are binary searches. A line is
 * immutable, so an edit builds a new line: {@link #replace(int, int, String)} segments only the text
 * around the edit again and copies the rest of the index, so an edit in a long line does not
 * segment the whole line.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; an instance may be shared between threads, and the static methods may be called
 * from any thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * // Truncate a list item to the columns available, never cutting a wide character in half.
 * static String truncate(String item, int columns) {
 *     GraphemeLine line = GraphemeLine.of(GraphemeLine.sanitize(item));
 *     int end = line.ceilColumn(columns);
 *     if (line.column(end) > columns) {
 *         end--;                                   // the cluster at 'end' would not fit
 *     }
 *     return line.text().substring(0, line.start(end));
 * }
 *
 * truncate("漢字 ok", 3);   // "漢" - the second ideograph would need columns 2 and 3
 * }</pre>
 *
 * @author Erik Pförtner
 * @see TextWidth
 * @see ScreenBuffer#putString(int, int, String, de.splatgames.aether.tui.render.Style)
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class GraphemeLine {

    /**
     * The number of characters after the edit that the first window of {@link #replace(int, int,
     * String)} segments; it only matters for speed, never for the result.
     */
    private static final int RESYNC_SLACK = 64;

    /**
     * The indexed text; never contains a control character or an unpaired surrogate.
     */
    @NotNull
    private final String text;

    /**
     * The UTF-16 start index of every cluster, plus the length of the text as the last element.
     *
     * <p>Length {@code clusterCount + 1}, starting at {@code 0} and strictly increasing. Never leaves
     * this object, so the line stays immutable.</p>
     */
    @NotNull
    private final int[] starts;

    /**
     * The display column of every cluster, plus the total width as the last element.
     *
     * <p>Length {@code clusterCount + 1}, starting at {@code 0} and non-decreasing; equal
     * neighbors mark a zero-width cluster. Never leaves this object.</p>
     */
    @NotNull
    private final int[] columns;

    /**
     * Creates a line from an already computed index.
     *
     * <p>Private because only {@link #of(String)} can guarantee that the arrays describe the text;
     * the arrays are taken over without copying since nobody else holds them.</p>
     *
     * @param text    the indexed text; must not be {@code null}
     * @param starts  the cluster start indices followed by the text length; must not be {@code null}
     * @param columns the cluster columns followed by the total width; must not be {@code null}, same
     *                length as {@code starts}
     */
    private GraphemeLine(@NotNull final String text, @NotNull final int[] starts, @NotNull final int[] columns) {
        this.text = text;
        this.starts = starts;
        this.columns = columns;
    }

    /**
     * Turns arbitrary text into text a single line can hold and {@link #of(String)} accepts.
     *
     * <p>The code points are processed from left to right:</p>
     * <ul>
     *   <li>the pair {@code "\r\n"} becomes one space;</li>
     *   <li>each of {@code '\r'}, {@code '\n'}, U+0085 NEXT LINE, U+2028 LINE SEPARATOR, U+2029
     *       PARAGRAPH SEPARATOR and {@code '\t'} becomes one space;</li>
     *   <li>every other code point of type {@link Character#CONTROL} - {@code ESC}, {@code DEL}, the
     *       C1 controls - is removed;</li>
     *   <li>every unpaired surrogate becomes U+FFFD REPLACEMENT CHARACTER;</li>
     *   <li>everything else is kept unchanged, including format characters such as the zero-width
     *       joiner and variation selectors, which are part of emoji sequences.</li>
     * </ul>
     * <p>Removing {@code ESC} removes only that character: the printable remainder of an escape
     * sequence stays as text, visibly, and can no longer reach a terminal as a command.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine.sanitize("one\r\ntwo\tthree");       // "one two three"
     * GraphemeLine.sanitize("\033[31mred");        // "[31mred": only ESC is removed
     * GraphemeLine.sanitize("ok");                      // "ok"
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the length of the text. Text that needs no change is returned as its string form
     * without building a copy.</p>
     *
     * @param text the text to sanitize; must not be {@code null}, may be empty
     * @return the sanitized text, which contains no code point of type {@link Character#CONTROL} or
     *         {@link Character#SURROGATE}; empty for empty input; never {@code null}
     * @throws NullPointerException if {@code text} is {@code null}; the message is {@code "text"}
     */
    @Contract(pure = true)
    @NotNull
    public static String sanitize(@NotNull final CharSequence text) {
        Objects.requireNonNull(text, "text");
        final String string = text.toString();
        if (isAccepted(string)) {
            return string;
        }
        final StringBuilder out = new StringBuilder(string.length());
        int index = 0;
        while (index < string.length()) {
            final int codePoint = string.codePointAt(index);
            final int next = index + Character.charCount(codePoint);
            if (codePoint == '\r' && next < string.length() && string.charAt(next) == '\n') {
                out.append(' ');
                index = next + 1;
                continue;
            }
            if (isLineBreakOrTab(codePoint)) {
                out.append(' ');
            } else if (Character.getType(codePoint) == Character.SURROGATE) {
                out.append('\uFFFD');
            } else if (Character.getType(codePoint) != Character.CONTROL) {
                out.appendCodePoint(codePoint);
            }
            index = next;
        }
        return out.toString();
    }

    /**
     * Indexes a line of text.
     *
     * <p>The text is split into extended grapheme clusters with the same segmentation
     * {@link ScreenBuffer} uses, and every cluster is measured with {@link TextWidth}. A text of
     * printable ASCII only is indexed as one cluster per character without segmentation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("e\u0301漢x");   // e with a combining acute accent
     * line.clusterCount();   // 3: the accented e, "漢", "x"
     * line.start(2);         // 3
     * line.column(2);        // 3: the accented e is one column, "漢" two
     * line.totalWidth();     // 4
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>The rejection message names the UTF-16 index of the first offending character, for example
     * {@code "text contains a control character or unpaired surrogate at index 2"} for
     * {@code "ab\n"}. Pass untrusted text through {@link #sanitize(CharSequence)} first.</p>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the length of the text; allocates two {@code int} arrays of
     * {@code clusterCount() + 1} elements.</p>
     *
     * @param text the text to index; must not be {@code null}, may be empty, must not contain a
     *             control character or an unpaired surrogate
     * @return a new line; never {@code null}
     * @throws NullPointerException     if {@code text} is {@code null}; the message is {@code "text"}
     * @throws IllegalArgumentException if {@code text} contains a code point of type
     *                                  {@link Character#CONTROL} or an unpaired surrogate
     * @throws ArithmeticException      if the total display width of {@code text} exceeds
     *                                  {@link Integer#MAX_VALUE}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static GraphemeLine of(@NotNull final String text) {
        Objects.requireNonNull(text, "text");
        final int length = text.length();
        if (isPrintableAscii(text)) {
            final int[] identity = new int[length + 1];
            Arrays.setAll(identity, index -> index);
            return new GraphemeLine(text, identity, identity.clone());
        }
        requireAccepted(text);
        final int[] starts = new int[length + 1];
        final int[] columns = new int[length + 1];
        final BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
        iterator.setText(text);
        int count = 0;
        int start = iterator.first();
        for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
            starts[count] = start;
            columns[count + 1] = Math.addExact(columns[count], clusterWidth(text, start, end));
            count++;
        }
        starts[count] = length;
        return new GraphemeLine(text, Arrays.copyOf(starts, count + 1), Arrays.copyOf(columns, count + 1));
    }

    /**
     * Returns the line with the text between two cluster boundaries replaced, re-indexing only the
     * text around the edit.
     *
     * <p>The result is the same as {@code GraphemeLine.of(text().substring(0, from) + insertion
     * + text().substring(to))}. Instead of segmenting that whole text, the method starts at the
     * cluster before the edit and segments forward until a cluster boundary of the new text falls
     * on a cluster boundary of the old text after the edit; from there on the old index is
     * copied, shifted by the change in length and width. A boundary depends only on the text
     * before it and the character after it, so the boundaries before the edit stay, and once old
     * and new text break at the same place behind the edit they break alike from there on.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("ab");
     * GraphemeLine edited = line.replace(1, 1, "\u0301");   // a combining accent after "a"
     * edited.clusterCount();   // 2: the accented a, "b"
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Segments the inserted text and the clusters next to the edit, usually a few characters
     * either side; a cluster that touches the edit is segmented in full, however long it is. The
     * rest costs one copy of the text and of the two index arrays.</p>
     *
     * @param from      the UTF-16 index where the replaced text starts; a cluster boundary
     * @param to        the UTF-16 index after the replaced text; a cluster boundary, not before
     *                  {@code from}
     * @param insertion the text to insert; must not be {@code null}, may be empty, must be accepted
     *                  by {@link #of(String)}
     * @return the edited line; this line if nothing changes; never {@code null}
     * @throws NullPointerException     if {@code insertion} is {@code null}; the message is
     *                                  {@code "insertion"}
     * @throws IllegalArgumentException if {@code from} or {@code to} is not a cluster boundary, if
     *                                  {@code to} is before {@code from}, or if {@code insertion}
     *                                  contains a code point {@link #of(String)} rejects
     * @throws ArithmeticException      if the total display width of the result exceeds
     *                                  {@link Integer#MAX_VALUE}
     * @since 0.1.1
     */
    @Contract(pure = true)
    @NotNull
    public GraphemeLine replace(@Range(from = 0, to = Integer.MAX_VALUE) final int from,
                                @Range(from = 0, to = Integer.MAX_VALUE) final int to,
                                @NotNull final String insertion) {
        Objects.requireNonNull(insertion, "insertion");
        final int fromCluster = Arrays.binarySearch(this.starts, from);
        final int toCluster = Arrays.binarySearch(this.starts, to);
        if (fromCluster < 0 || toCluster < 0 || toCluster < fromCluster) {
            throw new IllegalArgumentException("not a pair of cluster boundaries: " + from + ", " + to);
        }
        if (!isPrintableAscii(insertion)) {
            requireAccepted(insertion);
        }
        if (from == to && insertion.isEmpty()) {
            return this;
        }
        final String newText = this.text.substring(0, from) + insertion + this.text.substring(to);
        final int delta = insertion.length() - (to - from);
        final int insertionEnd = from + insertion.length();
        final int restartCluster = Math.max(0, fromCluster - 1);
        final int restart = this.starts[restartCluster];
        final int oldCount = this.starts.length - 1;
        // New clusters from the restart point; slot i holds the start of new cluster i and, in the
        // columns array, the column where it starts relative to the restart point.
        int[] newStarts = new int[0];
        int[] newColumns = new int[0];
        int newCount = 0;
        int syncCluster = -1;
        int window = (int) Math.min(newText.length(), (long) insertionEnd + RESYNC_SLACK);
        while (true) {
            final String part = newText.substring(restart, window);
            final boolean whole = window == newText.length();
            newStarts = new int[part.length() + 1];
            newColumns = new int[part.length() + 1];
            newCount = 0;
            syncCluster = -1;
            if (part.isEmpty()) {
                // Everything from the restart point to the end was deleted.
                syncCluster = oldCount;
                break;
            }
            final BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
            iterator.setText(part);
            int start = iterator.first();
            for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
                if (end == part.length() && !whole) {
                    // The end of a window is no boundary of the text.
                    break;
                }
                newStarts[newCount] = restart + start;
                newColumns[newCount + 1] = Math.addExact(newColumns[newCount], clusterWidth(part, start, end));
                newCount++;
                final int boundary = restart + end;
                if (boundary >= insertionEnd) {
                    final int old = Arrays.binarySearch(this.starts, toCluster, oldCount + 1, boundary - delta);
                    if (old >= 0) {
                        syncCluster = old;
                        break;
                    }
                }
            }
            if (syncCluster >= 0) {
                break;
            }
            if (whole) {
                // Unreachable: the end of the new text maps to the end of the old text, a boundary.
                throw new IllegalStateException("no common boundary after the edit");
            }
            window = (int) Math.min(newText.length(), restart + 2L * (window - restart));
        }
        final int tail = oldCount + 1 - syncCluster;
        final int count = restartCluster + newCount + tail;
        final int[] starts = new int[count];
        final int[] columns = new int[count];
        System.arraycopy(this.starts, 0, starts, 0, restartCluster);
        System.arraycopy(this.columns, 0, columns, 0, restartCluster + 1);
        final int base = this.columns[restartCluster];
        for (int cluster = 0; cluster < newCount; cluster++) {
            starts[restartCluster + cluster] = newStarts[cluster];
            columns[restartCluster + cluster] = Math.addExact(base, newColumns[cluster]);
        }
        final int syncColumn = Math.addExact(base, newColumns[newCount]);
        final int shift = syncColumn - this.columns[syncCluster];
        for (int index = 0; index < tail; index++) {
            starts[restartCluster + newCount + index] = this.starts[syncCluster + index] + delta;
            columns[restartCluster + newCount + index] = Math.addExact(this.columns[syncCluster + index], shift);
        }
        return new GraphemeLine(newText, starts, columns);
    }

    /**
     * Returns the indexed text.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine.of("abc").text();   // "abc"
     * }</pre>
     *
     * @return the text passed to {@link #of(String)}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String text() {
        return this.text;
    }

    /**
     * Returns the number of grapheme clusters.
     *
     * <p>The same number is the end position accepted by {@link #start(int)}, {@link #column(int)}
     * and returned by the searches.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine.of("").clusterCount();          // 0
     * GraphemeLine.of("e\u0301x").clusterCount();   // 2
     * }</pre>
     *
     * @return the number of clusters, never negative
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int clusterCount() {
        return this.starts.length - 1;
    }

    /**
     * Returns the UTF-16 index in {@link #text()} at which a cluster starts.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("😀x");   // the emoji is a surrogate pair
     * line.start(1);   // 2
     * line.start(2);   // 3, the end position: the length of the text
     * }</pre>
     *
     * @param cluster the cluster number, or {@link #clusterCount()} for the end position
     * @return the start index; {@code text().length()} for the end position
     * @throws IndexOutOfBoundsException if {@code cluster} is negative or greater than
     *                                   {@link #clusterCount()}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int start(@Range(from = 0, to = Integer.MAX_VALUE) final int cluster) {
        return this.starts[Objects.checkIndex(cluster, this.starts.length)];
    }

    /**
     * Returns the display column at which a cluster starts, counted from the start of the line.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("漢字x");
     * line.column(1);   // 2
     * line.column(3);   // 5, the end position: the total width
     * }</pre>
     *
     * @param cluster the cluster number, or {@link #clusterCount()} for the end position
     * @return the column; {@link #totalWidth()} for the end position
     * @throws IndexOutOfBoundsException if {@code cluster} is negative or greater than
     *                                   {@link #clusterCount()}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int column(@Range(from = 0, to = Integer.MAX_VALUE) final int cluster) {
        return this.columns[Objects.checkIndex(cluster, this.columns.length)];
    }

    /**
     * Returns the display width of a cluster.
     *
     * <p>A zero-width cluster - a combining mark without a base, a zero-width space - is not drawn by
     * {@link ScreenBuffer} and does not advance the column.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("a漢\u200B");   // ends with a zero-width space
     * line.width(0);   // 1
     * line.width(1);   // 2
     * line.width(2);   // 0
     * }</pre>
     *
     * @param cluster the cluster number, {@code 0 <= cluster < clusterCount()}
     * @return {@code column(cluster + 1) - column(cluster)}: {@code 0}, {@code 1} or {@code 2}
     * @throws IndexOutOfBoundsException if {@code cluster} is negative or not less than
     *                                   {@link #clusterCount()}
     */
    @Contract(pure = true)
    @Range(from = 0, to = 2)
    public int width(@Range(from = 0, to = Integer.MAX_VALUE) final int cluster) {
        Objects.checkIndex(cluster, clusterCount());
        return this.columns[cluster + 1] - this.columns[cluster];
    }

    /**
     * Returns the display width of the whole line.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine.of("").totalWidth();       // 0
     * GraphemeLine.of("ab漢").totalWidth();   // 4
     * }</pre>
     *
     * @return the sum of all cluster widths; equal to {@code TextWidth.of(text())}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int totalWidth() {
        return this.columns[this.columns.length - 1];
    }

    /**
     * Returns the text of one cluster.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("xe\u0301");
     * line.cluster(1);   // "e\u0301", both code points
     * }</pre>
     *
     * @param cluster the cluster number, {@code 0 <= cluster < clusterCount()}
     * @return the substring of {@link #text()} from {@code start(cluster)} to
     *         {@code start(cluster + 1)}; never {@code null}, never empty
     * @throws IndexOutOfBoundsException if {@code cluster} is negative or not less than
     *                                   {@link #clusterCount()}
     */
    @Contract(pure = true)
    @NotNull
    public String cluster(@Range(from = 0, to = Integer.MAX_VALUE) final int cluster) {
        Objects.checkIndex(cluster, clusterCount());
        return this.text.substring(this.starts[cluster], this.starts[cluster + 1]);
    }

    /**
     * Returns whether a cluster is white space, for word-wise cursor movement.
     *
     * <p>The first code point of the cluster decides: it is white space if
     * {@link Character#isWhitespace(int)} or {@link Character#isSpaceChar(int)} holds, so both the
     * ideographic space U+3000 and the no-break space U+00A0 count.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("a b");
     * line.isWhitespace(0);   // false
     * line.isWhitespace(1);   // true
     * }</pre>
     *
     * @param cluster the cluster number, {@code 0 <= cluster < clusterCount()}
     * @return {@code true} if the cluster's first code point is white space or a space character
     * @throws IndexOutOfBoundsException if {@code cluster} is negative or not less than
     *                                   {@link #clusterCount()}
     */
    @Contract(pure = true)
    public boolean isWhitespace(@Range(from = 0, to = Integer.MAX_VALUE) final int cluster) {
        Objects.checkIndex(cluster, clusterCount());
        final int codePoint = this.text.codePointAt(this.starts[cluster]);
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    /**
     * Returns the last position that starts at or before a UTF-16 index.
     *
     * <p>An index on a cluster boundary maps to the cluster starting there; an index inside a
     * cluster - for example between the two halves of a surrogate pair - maps to the cluster
     * containing it.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("😀x");
     * line.floorCluster(1);   // 0: index 1 lies inside the emoji
     * line.floorCluster(3);   // 2: the end position
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Binary search; logarithmic in {@link #clusterCount()}.</p>
     *
     * @param index the UTF-16 index, {@code 0 <= index <= text().length()}
     * @return the largest position {@code k} in {@code [0, clusterCount()]} with
     *         {@code start(k) <= index}
     * @throws IndexOutOfBoundsException if {@code index} is negative or greater than the length of
     *                                   the text
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int floorCluster(@Range(from = 0, to = Integer.MAX_VALUE) final int index) {
        Objects.checkIndex(index, this.text.length() + 1);
        final int found = Arrays.binarySearch(this.starts, index);
        return found >= 0 ? found : -found - 2;
    }

    /**
     * Returns the first position that starts at or after a UTF-16 index.
     *
     * <p>An index on a cluster boundary maps to the cluster starting there; an index inside a
     * cluster maps to the next cluster, or to the end position.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("😀x");
     * line.ceilCluster(1);   // 1: the cluster after the emoji
     * line.ceilCluster(0);   // 0
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Binary search; logarithmic in {@link #clusterCount()}.</p>
     *
     * @param index the UTF-16 index, {@code 0 <= index <= text().length()}
     * @return the smallest position {@code k} in {@code [0, clusterCount()]} with
     *         {@code start(k) >= index}
     * @throws IndexOutOfBoundsException if {@code index} is negative or greater than the length of
     *                                   the text
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int ceilCluster(@Range(from = 0, to = Integer.MAX_VALUE) final int index) {
        Objects.checkIndex(index, this.text.length() + 1);
        final int found = Arrays.binarySearch(this.starts, index);
        return found >= 0 ? found : -found - 1;
    }

    /**
     * Returns the first position whose display column is at or after a column.
     *
     * <p>A column inside a wide cluster maps to the cluster after it. Where several positions share
     * a column because of zero-width clusters, the smallest one is returned.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * GraphemeLine line = GraphemeLine.of("漢字x");   // columns 0, 2, 4, end 5
     * line.ceilColumn(2);   // 1
     * line.ceilColumn(3);   // 2: column 3 is the right half of "字"
     * line.ceilColumn(9);   // 3: beyond the total width, the end position
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Binary search; logarithmic in {@link #clusterCount()}.</p>
     *
     * @param column the display column; must not be negative
     * @return the smallest position {@code k} in {@code [0, clusterCount()]} with
     *         {@code column(k) >= column}, or {@link #clusterCount()} if {@code column} exceeds
     *         {@link #totalWidth()}
     * @throws IllegalArgumentException if {@code column} is negative; the message is
     *                                  {@code "column must not be negative: <column>"}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int ceilColumn(@Range(from = 0, to = Integer.MAX_VALUE) final int column) {
        if (column < 0) {
            throw new IllegalArgumentException("column must not be negative: " + column);
        }
        int low = 0;
        int high = this.columns.length - 1;
        if (column > this.columns[high]) {
            return high;
        }
        // Lower-bound search: equal columns are possible, and the smallest position must win.
        while (low < high) {
            final int middle = (low + high) >>> 1;
            if (this.columns[middle] >= column) {
                high = middle;
            } else {
                low = middle + 1;
            }
        }
        return low;
    }

    /**
     * Returns whether a string needs no sanitizing.
     *
     * <p>Lets {@link #sanitize(CharSequence)} return its input without copying in the common case of
     * ordinary typed or pasted text.</p>
     *
     * @param string the string to check; must not be {@code null}
     * @return {@code true} if the string contains no code point of type {@link Character#CONTROL} or
     *         {@link Character#SURROGATE} and none of the line separators U+2028 and U+2029
     */
    @Contract(pure = true)
    private static boolean isAccepted(@NotNull final String string) {
        int index = 0;
        while (index < string.length()) {
            final int codePoint = string.codePointAt(index);
            if (isLineBreakOrTab(codePoint) || isRejected(codePoint)) {
                return false;
            }
            index += Character.charCount(codePoint);
        }
        return true;
    }

    /**
     * Returns whether a code point is one of those {@link #sanitize(CharSequence)} turns into a
     * space.
     *
     * <p>Kept in one place so the fast check and the rewriting loop of {@code sanitize} cannot
     * disagree.</p>
     *
     * @param codePoint the code point
     * @return {@code true} for CR, LF, TAB, NEL, U+2028 and U+2029
     */
    @Contract(pure = true)
    private static boolean isLineBreakOrTab(final int codePoint) {
        return codePoint == '\r' || codePoint == '\n' || codePoint == '\t' || codePoint == 0x85
                || codePoint == 0x2028 || codePoint == 0x2029;
    }

    /**
     * Returns whether {@link #of(String)} rejects a code point.
     *
     * <p>{@link String#codePointAt(int)} returns an unpaired surrogate as itself, so a surrogate
     * seen here is always unpaired.</p>
     *
     * @param codePoint the code point
     * @return {@code true} for a code point of type {@link Character#CONTROL} or
     *         {@link Character#SURROGATE}
     */
    @Contract(pure = true)
    private static boolean isRejected(final int codePoint) {
        final int type = Character.getType(codePoint);
        return type == Character.CONTROL || type == Character.SURROGATE;
    }

    /**
     * Rejects text containing a control character or an unpaired surrogate.
     *
     * <p>Such text would be drawn by {@link ScreenBuffer} as replacement characters segmented
     * differently from the text itself, so the index would not describe what is on screen.</p>
     *
     * @param text the text to check; must not be {@code null}
     * @throws IllegalArgumentException if {@code text} contains a rejected code point; the message
     *                                  names its UTF-16 index
     */
    private static void requireAccepted(@NotNull final String text) {
        int index = 0;
        while (index < text.length()) {
            final int codePoint = text.codePointAt(index);
            if (isRejected(codePoint)) {
                throw new IllegalArgumentException(
                        "text contains a control character or unpaired surrogate at index " + index);
            }
            index += Character.charCount(codePoint);
        }
    }

    /**
     * Returns whether every character is printable ASCII.
     *
     * <p>Such text has one single-column cluster per character, so it needs neither a
     * {@link BreakIterator} nor a width lookup.</p>
     *
     * @param text the text to check; must not be {@code null}
     * @return {@code true} if every {@code char} lies in {@code 0x20..0x7E}; {@code true} for empty
     *         text
     */
    @Contract(pure = true)
    private static boolean isPrintableAscii(@NotNull final String text) {
        for (int index = 0; index < text.length(); index++) {
            final char c = text.charAt(index);
            if (c < 0x20 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }

    /**
     * Measures one cluster of the text.
     *
     * <p>A cluster of a single code point is measured with {@link TextWidth#ofCodePoint(int)},
     * which for accepted text is the value {@link TextWidth#of(CharSequence)} yields for it, without
     * a segmentation per cluster; longer clusters are measured with {@code TextWidth.of}.</p>
     *
     * @param text  the whole text; must not be {@code null}
     * @param start the UTF-16 start index of the cluster
     * @param end   the UTF-16 end index of the cluster, exclusive
     * @return the display width of the cluster
     */
    @Contract(pure = true)
    @Range(from = 0, to = 2)
    private static int clusterWidth(@NotNull final String text, final int start, final int end) {
        final int codePoint = text.codePointAt(start);
        if (start + Character.charCount(codePoint) == end) {
            return TextWidth.ofCodePoint(codePoint);
        }
        return TextWidth.of(text.substring(start, end));
    }
}
