package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Splits an input line into words with a subset of POSIX shell quoting.
 *
 * <p>Executing a line and completing it must agree on what a word is, or completion would offer
 * words that execution reads differently; both therefore go through the one state machine in this
 * class. The grammar, which matches bash for every construct it supports:</p>
 * <ul>
 *   <li>unquoted {@link Character#isWhitespace(char) whitespace} separates words; runs collapse;</li>
 *   <li>an unquoted {@code \} takes the next code point literally;</li>
 *   <li>{@code '...'} is literal up to the next {@code '};</li>
 *   <li>{@code "..."} is literal except {@code \"} and {@code \\}; a backslash before any other
 *       character is kept;</li>
 *   <li>adjacent quoted and unquoted parts form one word; {@code ""} is an empty word.</li>
 * </ul>
 * <p>{@link #tokenize(String)} is strict and rejects an unterminated quote or a trailing backslash;
 * {@link #scan(String)} is lenient, for completing a line that is still being typed.</p>
 *
 * <p>Stateless; safe to use from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
final class LineTokenizer {

    /**
     * Prevents instantiation of this utility class.
     */
    private LineTokenizer() {
    }

    /**
     * Splits a complete line into words.
     *
     * @param line the line; must not be {@code null}
     * @return the unmodifiable words, empty for an empty or blank line; never {@code null}
     * @throws NullPointerException if {@code line} is {@code null}
     * @throws CommandException     with an empty path if a quote is not closed
     *                              ({@code unterminated quote}) or the line ends with an unquoted
     *                              backslash ({@code unfinished escape at end of line})
     */
    @NotNull
    @Unmodifiable
    static List<String> tokenize(@NotNull final String line) throws CommandException {
        Objects.requireNonNull(line, "line");
        final Result result = run(line, true);
        if (result.error() != null) {
            throw new CommandException(result.error());
        }
        return result.scan().tokens();
    }

    /**
     * Splits the beginning of a line, as far as it has been typed, into words.
     *
     * <p>An unterminated quote ends its word at the end of the input; a trailing unquoted backslash
     * is dropped. The result also tells where the last word starts and whether the input ends
     * inside it, which is what completion needs to know which word the cursor is on.</p>
     *
     * @param prefix the text before the cursor; must not be {@code null}
     * @return the scan result; never {@code null}
     * @throws NullPointerException if {@code prefix} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static Scan scan(@NotNull final String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        return run(prefix, false).scan();
    }

    /**
     * Runs the state machine in strict or lenient mode.
     *
     * <p>Strict mode stops at the first error and reports it in the result instead of throwing, so
     * that the lenient caller needs no handling of a checked exception it can never receive.</p>
     *
     * @param input  the text to split; must not be {@code null}
     * @param strict whether an unterminated quote or a trailing backslash is an error
     * @return the words and, in strict mode, the first error; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Result run(@NotNull final String input, final boolean strict) {
        final List<String> tokens = new ArrayList<>();
        final int length = input.length();
        StringBuilder current = null;
        int lastStart = length;
        int index = 0;
        while (index < length) {
            final char c = input.charAt(index);
            if (Character.isWhitespace(c)) {
                if (current != null) {
                    tokens.add(current.toString());
                    current = null;
                }
                index++;
                continue;
            }
            if (current == null) {
                current = new StringBuilder();
                lastStart = index;
            }
            if (c == '\\') {
                if (index + 1 >= length) {
                    if (strict) {
                        return Result.failure("unfinished escape at end of line");
                    }
                    index++;
                    continue;
                }
                final int codePoint = input.codePointAt(index + 1);
                current.appendCodePoint(codePoint);
                index += 1 + Character.charCount(codePoint);
            } else if (c == '\'') {
                final int close = input.indexOf('\'', index + 1);
                if (close < 0) {
                    if (strict) {
                        return Result.failure("unterminated quote");
                    }
                    current.append(input, index + 1, length);
                    index = length;
                } else {
                    current.append(input, index + 1, close);
                    index = close + 1;
                }
            } else if (c == '"') {
                index = doubleQuoted(input, index + 1, current);
                if (index < 0) {
                    if (strict) {
                        return Result.failure("unterminated quote");
                    }
                    index = length;
                }
            } else {
                current.append(c);
                index++;
            }
        }
        final boolean endsInToken = current != null;
        if (current != null) {
            tokens.add(current.toString());
        } else {
            lastStart = length;
        }
        return new Result(new Scan(tokens, lastStart, endsInToken), null);
    }

    /**
     * Appends the content of a double-quoted part to a word.
     *
     * @param input   the text; must not be {@code null}
     * @param start   the index right after the opening quote
     * @param current the word to append to; must not be {@code null}
     * @return the index after the closing quote, or {@code -1} if the input ends before it (the
     *         content up to the end has then been appended)
     */
    private static int doubleQuoted(@NotNull final String input, final int start,
                                    @NotNull final StringBuilder current) {
        int index = start;
        while (index < input.length()) {
            final char c = input.charAt(index);
            if (c == '"') {
                return index + 1;
            }
            if (c == '\\' && index + 1 < input.length()
                    && (input.charAt(index + 1) == '"' || input.charAt(index + 1) == '\\')) {
                current.append(input.charAt(index + 1));
                index += 2;
            } else {
                current.append(c);
                index++;
            }
        }
        return -1;
    }

    /**
     * The words of a scanned prefix and the position of its last word.
     *
     * @param tokens      the words; must not be {@code null} nor contain {@code null}; copied
     * @param lastStart   the index of the first character of the last word, including an opening
     *                    quote, if {@code endsInToken}; the length of the input otherwise
     * @param endsInToken whether the input ends inside the last word rather than after a separator
     *                    or with no words at all
     */
    record Scan(@NotNull @Unmodifiable List<String> tokens, @Range(from = 0, to = Integer.MAX_VALUE) int lastStart,
                boolean endsInToken) {

        /**
         * Validates and copies the components.
         *
         * @param tokens      the words; must not be {@code null}
         * @param lastStart   the start of the last word, or the input length
         * @param endsInToken whether the input ends inside the last word
         * @throws NullPointerException     if {@code tokens} or an element is {@code null}
         * @throws IllegalArgumentException if {@code lastStart} is negative, or {@code endsInToken}
         *                                  is {@code true} without any word
         */
        Scan {
            tokens = List.copyOf(Objects.requireNonNull(tokens, "tokens"));
            if (lastStart < 0) {
                throw new IllegalArgumentException("lastStart is negative: " + lastStart);
            }
            if (endsInToken && tokens.isEmpty()) {
                throw new IllegalArgumentException("endsInToken without a token");
            }
        }
    }

    /**
     * The outcome of one run of the state machine.
     *
     * @param scan  the words found; must not be {@code null}; empty after an error
     * @param error the message of the first strict-mode error, or {@code null} if there was none
     */
    private record Result(@NotNull Scan scan, @Nullable String error) {

        /**
         * Creates the result of a failed strict run.
         *
         * @param error the message; must not be {@code null}
         * @return a new result without words; never {@code null}
         */
        @Contract(value = "_ -> new", pure = true)
        @NotNull
        private static Result failure(@NotNull final String error) {
            return new Result(new Scan(List.of(), 0, false), error);
        }
    }
}
