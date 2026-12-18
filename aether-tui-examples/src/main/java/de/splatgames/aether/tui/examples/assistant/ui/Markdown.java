package de.splatgames.aether.tui.examples.assistant.ui;

import de.splatgames.aether.tui.render.Style;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders the small Markdown subset the assistant's answers use into wrapped, styled lines.
 *
 * <h2>Supported Syntax</h2>
 * <ul>
 *   <li>Fenced code blocks between lines starting with three backticks - drawn in the code color,
 *       indented, and cut off rather than wrapped, as code should not reflow;</li>
 *   <li>headings ({@code #} to {@code ######}) - bold, the first two levels in the accent color;</li>
 *   <li>bullet items ({@code - } or {@code * }) - a bullet with a hanging indent;</li>
 *   <li>numbered items ({@code 1. }) - the number with a hanging indent;</li>
 *   <li>inline {@code **bold**}, {@code *italic*} and {@code `code`}.</li>
 * </ul>
 * <p>Every other line is a paragraph line and is wrapped on its own; an empty line stays empty.
 * Unclosed markers are drawn as they are. An unclosed code block, as happens while an answer is still
 * streaming, runs to the end of the text.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Markdown {

    /** A numbered list item: the number with its dot and the text after it. */
    @NotNull
    private static final Pattern NUMBERED = Pattern.compile("^(\\d+\\.)\\s+(.*)$");

    /** A heading: the hashes and the text after them. */
    @NotNull
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*)$");

    /** The styles the text is drawn with. */
    @NotNull
    private final Palette palette;

    /**
     * Creates a renderer.
     *
     * @param palette the styles to draw with; must not be {@code null}
     * @throws NullPointerException if {@code palette} is {@code null}
     */
    public Markdown(@NotNull final Palette palette) {
        this.palette = Objects.requireNonNull(palette, "palette");
    }

    /**
     * Renders Markdown into lines of at most a width.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * List<Line> lines = new Markdown(palette).render("- **bold** and `code`", 40);
     * }</pre>
     *
     * @param markdown the text; must not be {@code null}
     * @param width    the width of every line
     * @return the lines; empty for empty text; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<Line> render(@NotNull final String markdown, final int width) {
        Objects.requireNonNull(markdown, "markdown");
        final List<Line> lines = new ArrayList<>();
        if (markdown.isEmpty()) {
            return List.of();
        }
        boolean inCode = false;
        for (final String raw : markdown.split("\n", -1)) {
            if (raw.stripLeading().startsWith("```")) {
                inCode = !inCode;
                continue;
            }
            if (inCode) {
                lines.add(Line.of("  " + raw, this.palette.code()));
                continue;
            }
            if (raw.isBlank()) {
                lines.add(Line.EMPTY);
                continue;
            }
            final Matcher heading = HEADING.matcher(raw);
            if (heading.matches()) {
                final Style style = heading.group(1).length() <= 2
                        ? this.palette.accent().withBold(true) : this.palette.base().withBold(true);
                lines.addAll(TextWrap.wrap(inline(heading.group(2), style), width, List.of(), List.of()));
                continue;
            }
            if (raw.startsWith("- ") || raw.startsWith("* ")) {
                lines.addAll(TextWrap.wrap(inline(raw.substring(2), this.palette.base()), width,
                        List.of(new Span("• ", this.palette.muted())), List.of(new Span("  ", this.palette.base()))));
                continue;
            }
            final Matcher numbered = NUMBERED.matcher(raw);
            if (numbered.matches()) {
                final String number = numbered.group(1) + " ";
                lines.addAll(TextWrap.wrap(inline(numbered.group(2), this.palette.base()), width,
                        List.of(new Span(number, this.palette.muted())),
                        List.of(new Span(" ".repeat(number.length()), this.palette.base()))));
                continue;
            }
            lines.addAll(TextWrap.wrap(inline(raw, this.palette.base()), width, List.of(), List.of()));
        }
        return List.copyOf(lines);
    }

    /**
     * Splits a line into spans at the inline markers.
     *
     * @param text the line without block markers; must not be {@code null}
     * @param base the style of unmarked text; must not be {@code null}
     * @return the spans in order; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    List<Span> inline(@NotNull final String text, @NotNull final Style base) {
        final List<Span> spans = new ArrayList<>();
        final StringBuilder run = new StringBuilder();
        boolean bold = false;
        boolean italic = false;
        int index = 0;
        while (index < text.length()) {
            final char c = text.charAt(index);
            if (c == '`') {
                final int close = text.indexOf('`', index + 1);
                if (close > index) {
                    flush(spans, run, style(base, bold, italic));
                    spans.add(new Span(text.substring(index + 1, close), this.palette.code()));
                    index = close + 1;
                    continue;
                }
            }
            if (c == '*' && index + 1 < text.length() && text.charAt(index + 1) == '*') {
                flush(spans, run, style(base, bold, italic));
                bold = !bold;
                index += 2;
                continue;
            }
            final boolean opensItalic = index + 1 < text.length() && !Character.isWhitespace(text.charAt(index + 1));
            if (c == '*' && (opensItalic || italic)) {
                flush(spans, run, style(base, bold, italic));
                italic = !italic;
                index++;
                continue;
            }
            run.append(c);
            index++;
        }
        flush(spans, run, style(base, bold, italic));
        return spans;
    }

    /**
     * Returns the style for the current inline state.
     *
     * @param base   the style of unmarked text; must not be {@code null}
     * @param bold   whether bold is on
     * @param italic whether italic is on
     * @return the combined style; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Style style(@NotNull final Style base, final boolean bold, final boolean italic) {
        return base.withBold(base.bold() || bold).withItalic(italic);
    }

    /**
     * Moves the collected text into a span, if there is any.
     *
     * @param spans the spans to append to; must not be {@code null}
     * @param run   the collected text, cleared afterwards; must not be {@code null}
     * @param style the style of the collected text; must not be {@code null}
     */
    private static void flush(@NotNull final List<Span> spans, @NotNull final StringBuilder run,
                              @NotNull final Style style) {
        if (!run.isEmpty()) {
            spans.add(new Span(run.toString(), style));
            run.setLength(0);
        }
    }
}
