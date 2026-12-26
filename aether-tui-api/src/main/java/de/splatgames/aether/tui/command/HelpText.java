package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/**
 * Rendered help as structured lines of text spans, each span tagged with its meaning.
 *
 * <p>Help is never written anywhere by the command layer. A {@link HelpRenderer} produces a
 * {@code HelpText}, and the application decides where it goes: a view draws the spans with styles
 * chosen per {@link Role} from its theme, process output prints {@link #plainText()}.</p>
 *
 * <h2>Structure</h2>
 * <ul>
 *   <li>{@link HelpText} - the lines in order;</li>
 *   <li>{@link Line} - one line of spans, without a line break; a line without spans is blank;</li>
 *   <li>{@link Span} - a piece of text with a {@link Role}; never contains a line break.</li>
 * </ul>
 * <p>Help is not wrapped to a width; {@link Line#width()} gives the terminal cell width of a line
 * so a view can clip or scroll.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * HelpText help = HelpRenderer.standard().renderCommand(List.of(registry.resolve("config").orElseThrow()));
 *
 * // process output
 * System.out.print(help.plainText());
 *
 * // a view's render(ScreenBuffer)
 * Theme theme = AetherContext.current().theme();
 * int row = 0;
 * for (HelpText.Line line : help.lines()) {
 *     int column = 1;
 *     for (HelpText.Span span : line.spans()) {
 *         Style style = switch (span.role()) {
 *             case TEXT -> theme.baseStyle();
 *             case HEADING -> theme.baseStyle().withBold(true);
 *             case COMMAND -> theme.baseStyle().withForeground(theme.accent());
 *             case OPTION -> theme.baseStyle().withForeground(theme.success());
 *             case ARGUMENT -> theme.baseStyle().withItalic(true);
 *         };
 *         column = screen.putString(column, row, span.text(), style);
 *     }
 *     row++;
 * }
 * }</pre>
 *
 * @param lines the lines in order; must not be {@code null} nor contain {@code null}; copied
 * @author Erik Pförtner
 * @see HelpRenderer
 * @since 0.1.0
 */
public record HelpText(@NotNull @Unmodifiable List<Line> lines) {

    /**
     * Validates and copies the lines.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * HelpText note = new HelpText(List.of(new HelpText.Line(List.of(
     *         new HelpText.Span("Type ", HelpText.Role.TEXT),
     *         new HelpText.Span("help", HelpText.Role.COMMAND)))));
     * }</pre>
     *
     * @param lines the lines; must not be {@code null}
     * @throws NullPointerException if {@code lines} or an element is {@code null}
     */
    public HelpText {
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
    }

    /**
     * Returns the help as plain text: every line's text followed by {@code '\n'}.
     *
     * <p>Plain text is meant for standard output, where it does not pass through the screen buffer.
     * Descriptions, names and default values come from the application and may contain any
     * character except a line break, so every control character, U+2028, U+2029, character that
     * changes the direction of text, and unpaired surrogate in a line is written as a backslash,
     * {@code u} and four upper-case hex digits, as {@link CommandException} writes its message. The
     * spans themselves, and {@link Line#text()}, keep the text unchanged; a view draws them through
     * the screen buffer, which replaces such characters itself.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * System.err.print(HelpRenderer.standard().renderOverview(registry.commands()).plainText());
     * }</pre>
     *
     * @return the text with the characters named above escaped, {@code ""} for help without lines;
     *         never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String plainText() {
        final StringBuilder text = new StringBuilder();
        for (final Line line : this.lines) {
            text.append(PrintableText.escape(line.text())).append('\n');
        }
        return text.toString();
    }

    /**
     * The meaning of a span, for choosing its style.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean emphasized = span.role() == HelpText.Role.HEADING;
     * }</pre>
     */
    public enum Role {

        /**
         * Ordinary text: descriptions, separators and padding.
         */
        TEXT,

        /**
         * A section heading such as {@code Usage:} or {@code Options:}.
         */
        HEADING,

        /**
         * A command name or alias.
         */
        COMMAND,

        /**
         * An option name.
         */
        OPTION,

        /**
         * An argument or option value placeholder such as {@code <key>}.
         */
        ARGUMENT
    }

    /**
     * One line of help, made of spans.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * HelpText.Line blank = new HelpText.Line(List.of());
     * HelpText.Line heading = new HelpText.Line(List.of(new HelpText.Span("Options:", HelpText.Role.HEADING)));
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param spans the spans in order; must not be {@code null} nor contain {@code null}; copied; an
     *              empty list is a blank line
     */
    public record Line(@NotNull @Unmodifiable List<Span> spans) {

        /**
         * Validates and copies the spans.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * HelpText.Line line = new HelpText.Line(List.of(new HelpText.Span("  --json", HelpText.Role.OPTION)));
         * }</pre>
         *
         * @param spans the spans; must not be {@code null}
         * @throws NullPointerException if {@code spans} or an element is {@code null}
         */
        public Line {
            spans = List.copyOf(Objects.requireNonNull(spans, "spans"));
        }

        /**
         * Returns the concatenated text of the spans.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * String text = line.text();   // "  --json  machine-readable output"
         * }</pre>
         *
         * @return the text, {@code ""} for a blank line; never {@code null}
         */
        @Contract(pure = true)
        @NotNull
        public String text() {
            final StringBuilder text = new StringBuilder();
            for (final Span span : this.spans) {
                text.append(span.text());
            }
            return text.toString();
        }

        /**
         * Returns the width of the line in terminal cells.
         *
         * <p>Wide characters count two cells and combining marks none, as
         * {@link TextWidth#of(CharSequence)} measures them.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * int widest = help.lines().stream().mapToInt(HelpText.Line::width).max().orElse(0);
         * }</pre>
         *
         * @return the cell width of {@link #text()}
         */
        @Contract(pure = true)
        @Range(from = 0, to = Integer.MAX_VALUE)
        public int width() {
            return TextWidth.of(text());
        }
    }

    /**
     * A piece of help text with its meaning.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * HelpText.Span option = new HelpText.Span("--json", HelpText.Role.OPTION);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param text the text; must not be {@code null} and must not contain {@code '\n'} or
     *             {@code '\r'}; may be empty
     * @param role the meaning of the text; must not be {@code null}
     */
    public record Span(@NotNull String text, @NotNull Role role) {

        /**
         * Validates the components.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * HelpText.Span heading = new HelpText.Span("Usage:", HelpText.Role.HEADING);
         * // new HelpText.Span("a\nb", HelpText.Role.TEXT) throws IllegalArgumentException
         * }</pre>
         *
         * @param text the text; must not be {@code null}
         * @param role the meaning; must not be {@code null}
         * @throws NullPointerException     if a component is {@code null}; the message names it
         * @throws IllegalArgumentException if {@code text} contains a line break; the message is
         *                                  {@code a span cannot contain a line break}
         */
        public Span {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(role, "role");
            if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("a span cannot contain a line break");
            }
        }
    }
}
