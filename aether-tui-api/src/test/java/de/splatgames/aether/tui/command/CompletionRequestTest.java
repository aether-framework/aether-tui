package de.splatgames.aether.tui.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CompletionRequestTest {

    @Test
    void cursorRangeChecked() {
        IllegalArgumentException tooFar =
                assertThrows(IllegalArgumentException.class, () -> new CompletionRequest("abc", 4));
        assertEquals("cursor out of range: 4", tooFar.getMessage());
        IllegalArgumentException negative =
                assertThrows(IllegalArgumentException.class, () -> new CompletionRequest("abc", -1));
        assertEquals("cursor out of range: -1", negative.getMessage());
        assertEquals(3, new CompletionRequest("abc", 3).cursor());
        assertEquals("line", assertThrows(NullPointerException.class, () -> new CompletionRequest(null, 0))
                .getMessage());
    }

    @Test
    void cursorSplittingSurrogateThrows() {
        String line = "a😀b";
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> new CompletionRequest(line, 2));
        assertEquals("cursor splits a surrogate pair: 2", e.getMessage());
        assertEquals(1, new CompletionRequest(line, 1).cursor());
        assertEquals(3, new CompletionRequest(line, 3).cursor());
    }

    @Test
    void emptyLine() {
        CompletionRequest request = new CompletionRequest("", 0);
        assertEquals("", request.word());
        assertEquals(0, request.wordIndex());
        assertEquals(0, request.wordStart());
        assertEquals(List.of(), request.words());
    }

    @Test
    void wordAtEnd() {
        CompletionRequest request = new CompletionRequest("config --js", 11);
        assertEquals(List.of("config"), request.words());
        assertEquals("--js", request.word());
        assertEquals(7, request.wordStart());
        assertEquals(1, request.wordIndex());
    }

    @Test
    void newWordAfterSpace() {
        CompletionRequest request = new CompletionRequest("remote add ", 11);
        assertEquals(List.of("remote", "add"), request.words());
        assertEquals("", request.word());
        assertEquals(11, request.wordStart());
        assertEquals(2, request.wordIndex());
    }

    @Test
    void textAfterCursorIgnored() {
        CompletionRequest request = new CompletionRequest("config --json value", 9);
        assertEquals(List.of("config"), request.words());
        assertEquals("--", request.word());
        assertEquals(7, request.wordStart());
    }

    @Test
    void openQuoteWord() {
        CompletionRequest request = new CompletionRequest("open \"my f", 10);
        assertEquals(List.of("open"), request.words());
        assertEquals("my f", request.word());
        assertEquals(5, request.wordStart());
    }

    @Test
    void applyInMiddleOfWord() {
        CompletionRequest request = new CompletionRequest("config --json", 11);
        CompletionRequest applied = request.apply(Candidate.of("--json"));
        assertEquals("config --json on", applied.line());
        assertEquals(14, applied.cursor());
    }

    @Test
    void applyQuotes() {
        CompletionRequest request = new CompletionRequest("open \"my f", 10);
        assertEquals(new CompletionRequest("open \"my file\" ", 15), request.apply(Candidate.of("my file")));
        CompletionRequest word = new CompletionRequest("say it", 6);
        assertEquals(new CompletionRequest("say \"it's\" ", 11), word.apply(Candidate.of("it's")));
        assertEquals(new CompletionRequest("say \"a\\\"b\\\\c\" ", 14), word.apply(Candidate.of("a\"b\\c")));
        assertEquals(new CompletionRequest("say \"\" ", 7), word.apply(Candidate.of("")));
        assertEquals(new CompletionRequest("say plain ", 10), word.apply(Candidate.of("plain")));
    }

    @Test
    void applySkipsExistingSpace() {
        CompletionRequest request = new CompletionRequest("con rest", 3);
        CompletionRequest applied = request.apply(Candidate.of("config"));
        assertEquals("config rest", applied.line());
        assertEquals(7, applied.cursor());
    }

    @Test
    void applyIncompleteAddsNoSpace() {
        CompletionRequest request = new CompletionRequest("cd sr", 5);
        CompletionRequest applied = request.apply(new Candidate("src/", "src/", "", false));
        assertEquals("cd src/", applied.line());
        assertEquals(7, applied.cursor());
    }

    @Test
    void applyNewWord() {
        CompletionRequest applied = new CompletionRequest("color set ", 10).apply(Candidate.of("green"));
        assertEquals(new CompletionRequest("color set green ", 16), applied);
        assertThrows(NullPointerException.class, () -> new CompletionRequest("", 0).apply(null));
    }
}
