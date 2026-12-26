package de.splatgames.aether.tui.command;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HelpTextTest {

    @Test
    void plainTextJoinsWithNewlines() {
        HelpText text = new HelpText(List.of(
                new HelpText.Line(List.of(new HelpText.Span("Usage:", HelpText.Role.HEADING),
                        new HelpText.Span(" ", HelpText.Role.TEXT), new HelpText.Span("quit", HelpText.Role.COMMAND))),
                new HelpText.Line(List.of()),
                new HelpText.Line(List.of(new HelpText.Span("Leave", HelpText.Role.TEXT)))));
        assertEquals("Usage: quit\n\nLeave\n", text.plainText());
        assertEquals("Usage: quit", text.lines().getFirst().text());
        assertEquals("", text.lines().get(1).text());
    }

    @Test
    void emptyTextIsEmptyString() {
        assertEquals("", new HelpText(List.of()).plainText());
    }

    @Test
    void spanRejectsLineBreaks() {
        for (String text : List.of("a\nb", "a\r", "\r\n")) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> new HelpText.Span(text, HelpText.Role.TEXT));
            assertEquals("a span cannot contain a line break", e.getMessage());
        }
        assertEquals("", new HelpText.Span("", HelpText.Role.TEXT).text());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> new HelpText.Span(null, HelpText.Role.TEXT)).getMessage());
        assertEquals("role", assertThrows(NullPointerException.class,
                () -> new HelpText.Span("x", null)).getMessage());
    }

    @Test
    void lineWidthUsesCellWidth() {
        HelpText.Line line = new HelpText.Line(List.of(new HelpText.Span("日本", HelpText.Role.COMMAND),
                new HelpText.Span("ab", HelpText.Role.TEXT)));
        assertEquals(6, line.width());
        assertEquals(4, line.text().length());
        assertEquals(0, new HelpText.Line(List.of()).width());
    }

    @Test
    void listsUnmodifiable() {
        List<HelpText.Span> spans = new ArrayList<>(List.of(new HelpText.Span("a", HelpText.Role.TEXT)));
        HelpText.Line line = new HelpText.Line(spans);
        spans.clear();
        assertEquals(1, line.spans().size());
        assertThrows(UnsupportedOperationException.class, () -> line.spans().clear());
        List<HelpText.Line> lines = new ArrayList<>(List.of(line));
        HelpText text = new HelpText(lines);
        lines.clear();
        assertEquals(1, text.lines().size());
        assertThrows(UnsupportedOperationException.class, () -> text.lines().clear());
        assertThrows(NullPointerException.class, () -> new HelpText(null));
        assertThrows(NullPointerException.class, () -> new HelpText.Line(null));
    }

    @Test
    @DisplayName("plainText escapes control characters of spans, the spans keep them")
    void plainTextEscapesControlCharacters() {
        final HelpText.Span description = new HelpText.Span("red\u001B[31m\ttab\u202Eend", HelpText.Role.TEXT);
        final HelpText text = new HelpText(List.of(new HelpText.Line(List.of(
                new HelpText.Span("  --x  ", HelpText.Role.OPTION), description))));

        assertEquals("  --x  red\\u001B[31m\\u0009tab\\u202Eend\n", text.plainText());
        assertEquals("  --x  red\u001B[31m\ttab\u202Eend", text.lines().getFirst().text());
        assertEquals("red\u001B[31m\ttab\u202Eend", description.text());
    }
}
