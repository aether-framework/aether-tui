package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/**
 * A line being typed, the cursor in it, and the analysis of which word the cursor is on.
 *
 * <p>Everything about completion that must be the same for the registry and for the providers of
 * argument values lives here: the words before the cursor, the unquoted prefix of the current
 * word, where that word starts, and how a chosen {@link Candidate} is inserted with correct
 * quoting. Words are split with the same quoting rules the registry uses to execute a line, so a
 * completed line executes as it reads.</p>
 *
 * <h2>Analysis</h2>
 * <ul>
 *   <li>Only the text before the cursor is analyzed; text after it is ignored.</li>
 *   <li>If that text is empty or ends in a separator, the cursor starts a new, empty word:
 *       {@link #word()} is {@code ""}, {@link #wordStart()} is the cursor and {@link #words()}
 *       holds every word before it.</li>
 *   <li>Otherwise the cursor is at the end of the last word: {@link #word()} is its unquoted text
 *       so far, {@link #wordStart()} its first character (an opening quote included) and
 *       {@link #words()} the words before it.</li>
 *   <li>An unterminated quote or a trailing backslash is accepted, since the user is still
 *       typing.</li>
 * </ul>
 * <p>The analysis is recomputed on every call, in time proportional to the cursor position; lines
 * are short.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * // the user typed "/config --sc" and pressed Tab; the slash is the application's prefix
 * String text = "/config --sc";
 * CompletionRequest request = new CompletionRequest(text.substring(1), text.length() - 1);
 * request.words();       // [config]
 * request.word();        // "--sc"
 * request.wordStart();   // 7
 *
 * List<Candidate> candidates = registry.complete(request);   // [--scope]
 * if (candidates.size() == 1) {
 *     CompletionRequest applied = request.apply(candidates.getFirst());
 *     text = "/" + applied.line();                              // "/config --scope "
 *     int cursor = applied.cursor() + 1;                        // after the space
 * }
 * }</pre>
 *
 * @param line   the whole line, without an application prefix such as {@code /}; must not be
 *               {@code null}
 * @param cursor the cursor position, a char index from {@code 0} to {@code line.length()}; must not
 *               split a surrogate pair
 * @author Erik Pförtner
 * @see CompletionProvider
 * @see CommandRegistry#complete(CompletionRequest)
 * @since 0.1.0
 */
public record CompletionRequest(@NotNull String line, @Range(from = 0, to = Integer.MAX_VALUE) int cursor) {

    /**
     * Validates the components.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CompletionRequest atEnd = new CompletionRequest("config --js", 11);
     * // new CompletionRequest("abc", 4) throws IllegalArgumentException
     * }</pre>
     *
     * @param line   the whole line; must not be {@code null}
     * @param cursor the cursor position; from {@code 0} to {@code line.length()}
     * @throws NullPointerException     if {@code line} is {@code null}
     * @throws IllegalArgumentException if {@code cursor} is outside the line
     *                                  ({@code cursor out of range: <cursor>}) or between the two
     *                                  chars of a surrogate pair
     *                                  ({@code cursor splits a surrogate pair: <cursor>})
     */
    public CompletionRequest {
        Objects.requireNonNull(line, "line");
        if (cursor < 0 || cursor > line.length()) {
            throw new IllegalArgumentException("cursor out of range: " + cursor);
        }
        if (cursor > 0 && cursor < line.length() && Character.isHighSurrogate(line.charAt(cursor - 1))
                && Character.isLowSurrogate(line.charAt(cursor))) {
            throw new IllegalArgumentException("cursor splits a surrogate pair: " + cursor);
        }
    }

    /**
     * Returns the completed words before the current word, unquoted.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new CompletionRequest("remote add or", 13).words();    // [remote, add]
     * new CompletionRequest("remote add ", 11).words();      // [remote, add]
     * }</pre>
     *
     * @return the unmodifiable words; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<String> words() {
        final LineTokenizer.Scan scan = scan();
        final List<String> tokens = scan.tokens();
        return scan.endsInToken() ? tokens.subList(0, tokens.size() - 1) : tokens;
    }

    /**
     * Returns the number of words before the current word: the index of the current word.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new CompletionRequest("config --js", 11).wordIndex();   // 1
     * }</pre>
     *
     * @return {@code words().size()}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int wordIndex() {
        return words().size();
    }

    /**
     * Returns the unquoted text of the current word up to the cursor.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new CompletionRequest("open \"my f", 10).word();   // "my f"
     * new CompletionRequest("open ", 5).word();          // ""
     * }</pre>
     *
     * @return the prefix of the current word, empty for a new word; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String word() {
        final LineTokenizer.Scan scan = scan();
        return scan.endsInToken() ? scan.tokens().getLast() : "";
    }

    /**
     * Returns the index in {@link #line()} where the current word starts.
     *
     * <p>For a word that begins with a quote the index of the quote is returned, so that
     * {@link #apply(Candidate)} replaces the quote along with the word.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new CompletionRequest("open \"my f", 10).wordStart();   // 5, the quote
     * new CompletionRequest("open ", 5).wordStart();          // 5, the cursor
     * }</pre>
     *
     * @return the start of the current word, the cursor for a new word
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int wordStart() {
        final LineTokenizer.Scan scan = scan();
        return scan.endsInToken() ? scan.lastStart() : this.cursor;
    }

    /**
     * Returns the request after inserting a candidate for the current word.
     *
     * <p>The text from {@link #wordStart()} to the cursor is replaced with the candidate's value,
     * quoted if it is empty or contains whitespace, a quote or a backslash - {@code my file} becomes
     * {@code "my file"}, {@code a"b\c} becomes {@code "a\"b\\c"}. Text after the cursor is kept. If
     * the candidate is {@link Candidate#complete() complete}, a separator follows: when the
     * character at the cursor is already whitespace it is reused and the cursor moves past it,
     * otherwise one space is inserted. The new cursor is placed after the inserted text and
     * separator.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CompletionRequest request = new CompletionRequest("config --json", 11);   // cursor after "--js"
     * CompletionRequest applied = request.apply(Candidate.of("--json"));
     * applied.line();     // "config --json on"
     * applied.cursor();   // 14
     * }</pre>
     *
     * @param candidate the candidate to insert; must not be {@code null}
     * @return a new request with the changed line and cursor; never {@code null}
     * @throws NullPointerException if {@code candidate} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public CompletionRequest apply(@NotNull final Candidate candidate) {
        Objects.requireNonNull(candidate, "candidate");
        final int start = wordStart();
        final String insert = quote(candidate.value());
        final StringBuilder result = new StringBuilder(this.line.length() + insert.length() + 1);
        result.append(this.line, 0, start).append(insert);
        int newCursor = start + insert.length();
        if (candidate.complete()) {
            if (this.cursor >= this.line.length() || !Character.isWhitespace(this.line.charAt(this.cursor))) {
                result.append(' ');
            }
            newCursor++;
        }
        result.append(this.line, this.cursor, this.line.length());
        return new CompletionRequest(result.toString(), newCursor);
    }

    /**
     * Scans the text before the cursor.
     *
     * @return the lenient scan of {@code line[0, cursor)}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private LineTokenizer.Scan scan() {
        return LineTokenizer.scan(this.line.substring(0, this.cursor));
    }

    /**
     * Quotes a value so that the line tokenizer reads it back as exactly one word equal to it.
     *
     * <p>Double quotes are used because inside them only {@code "} and {@code \} need escaping,
     * which keeps quoted values readable.</p>
     *
     * @param value the unquoted value; must not be {@code null}
     * @return {@code value} itself if it is non-empty and has no whitespace, quote or backslash;
     *         otherwise the value in double quotes with {@code \} and {@code "} escaped; never
     *         {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String quote(@NotNull final String value) {
        boolean plain = !value.isEmpty();
        for (int index = 0; plain && index < value.length(); index++) {
            final char c = value.charAt(index);
            plain = !Character.isWhitespace(c) && c != '"' && c != '\'' && c != '\\';
        }
        if (plain) {
            return value;
        }
        final StringBuilder quoted = new StringBuilder(value.length() + 2).append('"');
        for (int index = 0; index < value.length(); index++) {
            final char c = value.charAt(index);
            if (c == '\\' || c == '"') {
                quoted.append('\\');
            }
            quoted.append(c);
        }
        return quoted.append('"').toString();
    }
}
