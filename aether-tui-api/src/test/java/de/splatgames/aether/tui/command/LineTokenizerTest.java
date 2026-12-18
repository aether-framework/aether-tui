package de.splatgames.aether.tui.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineTokenizerTest {

    @Test
    void splitsOnWhitespaceRuns() throws CommandException {
        assertEquals(List.of("config", "--json", "key"), LineTokenizer.tokenize("  config \t --json   key  "));
        assertEquals(List.of("a", "b"), LineTokenizer.tokenize("a\nb"));
    }

    @Test
    void emptyAndBlankLinesGiveNoTokens() throws CommandException {
        assertEquals(List.of(), LineTokenizer.tokenize(""));
        assertEquals(List.of(), LineTokenizer.tokenize("   \t "));
    }

    // Each pair is an input and the single word bash makes of the same text as a command argument.
    @Test
    void bashQuotingCases() throws CommandException {
        String[][] cases = {
            {"a\\ b", "a b"},
            {"\"a\\qb\"", "a\\qb"},
            {"'a\\qb'", "a\\qb"},
            {"a\"b c\"d", "ab cd"},
            {"\"x\\\"y\"", "x\"y"},
            {"\"x\\\\y\"", "x\\y"},
            {"'it'\"'\"'s'", "it's"},
            {"a\\qb", "aqb"},
            {"\\\"", "\""},
            {"'a \"b\" c'", "a \"b\" c"},
        };
        for (String[] pair : cases) {
            assertEquals(List.of(pair[1]), LineTokenizer.tokenize(pair[0]), pair[0]);
        }
    }

    @Test
    void emptyQuotesAreEmptyTokens() throws CommandException {
        assertEquals(List.of(""), LineTokenizer.tokenize("\"\""));
        assertEquals(List.of("a", "", "b"), LineTokenizer.tokenize("a '' b"));
    }

    @Test
    void unterminatedQuoteThrows() {
        for (String line : List.of("\"abc", "'abc", "\"abc\\\"", "a 'b")) {
            CommandException e = assertThrows(CommandException.class, () -> LineTokenizer.tokenize(line));
            assertEquals("unterminated quote", e.getMessage());
            assertEquals(List.of(), e.path());
        }
    }

    @Test
    void trailingBackslashThrows() {
        CommandException e = assertThrows(CommandException.class, () -> LineTokenizer.tokenize("abc\\"));
        assertEquals("unfinished escape at end of line", e.getMessage());
        assertEquals(List.of(), e.path());
    }

    @Test
    void escapedSurrogatePairStaysWhole() throws CommandException {
        String emoji = "😀";
        assertEquals(List.of("a" + emoji + "b"), LineTokenizer.tokenize("a\\" + emoji + "b"));
        assertEquals(List.of(emoji), LineTokenizer.tokenize("\\" + emoji));
    }

    @Test
    void unicodeWhitespace() throws CommandException {
        assertEquals(List.of("a", "b"), LineTokenizer.tokenize("a\u3000b"));
        assertEquals(List.of("a\u00A0b"), LineTokenizer.tokenize("a\u00A0b"));
    }

    @Test
    void lenientScanUnterminatedQuote() {
        LineTokenizer.Scan scan = LineTokenizer.scan("open \"my f");
        assertEquals(List.of("open", "my f"), scan.tokens());
        assertEquals(5, scan.lastStart());
        assertTrue(scan.endsInToken());
        assertEquals(List.of("x", "ab c"), LineTokenizer.scan("x 'ab c").tokens());
    }

    @Test
    void lenientScanTrailingBackslash() {
        LineTokenizer.Scan scan = LineTokenizer.scan("abc\\");
        assertEquals(List.of("abc"), scan.tokens());
        assertEquals(0, scan.lastStart());
        assertTrue(scan.endsInToken());
    }

    @Test
    void lenientScanReportsLastStartAndEndsInToken() {
        LineTokenizer.Scan inWord = LineTokenizer.scan("config --js");
        assertEquals(List.of("config", "--js"), inWord.tokens());
        assertEquals(7, inWord.lastStart());
        assertTrue(inWord.endsInToken());

        LineTokenizer.Scan afterSeparator = LineTokenizer.scan("config ");
        assertEquals(List.of("config"), afterSeparator.tokens());
        assertFalse(afterSeparator.endsInToken());
        assertEquals(7, afterSeparator.lastStart());

        LineTokenizer.Scan empty = LineTokenizer.scan("");
        assertEquals(List.of(), empty.tokens());
        assertFalse(empty.endsInToken());
        assertEquals(0, empty.lastStart());

        LineTokenizer.Scan escapedSpace = LineTokenizer.scan("ab a\\ ");
        assertEquals(List.of("ab", "a "), escapedSpace.tokens());
        assertEquals(3, escapedSpace.lastStart());
        assertTrue(escapedSpace.endsInToken());
    }

    @Test
    void quoteRoundTrip() throws CommandException {
        for (String value : List.of("", "a b", "it's", "a\"b\\c", "日本 語", "plain")) {
            CompletionRequest applied = new CompletionRequest("", 0).apply(new Candidate(value, value, "", false));
            assertEquals(List.of(value), LineTokenizer.tokenize(applied.line()));
        }
    }

    @Test
    void scanRejectsInconsistentComponents() {
        assertThrows(IllegalArgumentException.class, () -> new LineTokenizer.Scan(List.of(), -1, false));
        assertThrows(IllegalArgumentException.class, () -> new LineTokenizer.Scan(List.of(), 0, true));
        assertThrows(NullPointerException.class, () -> LineTokenizer.tokenize(null));
        assertThrows(NullPointerException.class, () -> LineTokenizer.scan(null));
    }
}
