package de.splatgames.aether.tui.examples.assistant.ui;

import de.splatgames.aether.tui.examples.assistant.session.Setting;
import de.splatgames.aether.tui.examples.assistant.session.Settings;
import de.splatgames.aether.tui.examples.assistant.session.TodoItem;
import de.splatgames.aether.tui.examples.assistant.transcript.Entry;
import de.splatgames.aether.tui.examples.assistant.transcript.ToolState;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Lays the transcript out as styled lines for a width.
 *
 * <p>The layout is recomputed on every frame from the session's entries, so it always matches the
 * current terminal width. Each block starts with a colored bullet and continues with a hanging
 * indent; tool results hang off their call with a corner marker, as in:</p>
 * <pre>
 * ● Read(pom.xml)
 *   ⎿  Read 57 lines
 * </pre>
 * <p>The user's prompts are the exception: they are drawn as a band across the whole width, and the
 * layout records where they are. A run the assistant finished closes with a muted line such as
 * {@code ✻ Cogitated for 12s · done 3:42 PM}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; safe to share. {@link #paint(List, int)} allocates its result on every call.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class TranscriptPainter {

    /** The bullet in front of every block. */
    @NotNull
    private static final String BULLET = "● ";

    /** The marker in front of a result that hangs off its call. */
    @NotNull
    private static final String RESULT = "  ⎿  ";

    /** The indent of the lines below a result. */
    @NotNull
    private static final String RESULT_INDENT = "     ";

    /** The time of day in a turn summary on a 12-hour clock, such as {@code 3:42 PM}. */
    @NotNull
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US);

    /** The version shown in the welcome banner. */
    @NotNull
    private static final String VERSION = "v0.1.0";

    /** The most output lines of a plain tool result shown. */
    private static final int PREVIEW_LINES = 4;

    /** The most output lines of a tool result shown with verbose output. */
    private static final int VERBOSE_LINES = 40;

    /** The time of day in a turn summary on a 24-hour clock, such as {@code 15:42}. */
    @NotNull
    private static final DateTimeFormatter TIME_24H = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    /** The widest a tool call's target is shown before it is shortened. */
    private static final int MAX_TARGET = 60;

    /** The styles the transcript is drawn with. */
    @NotNull
    private final Palette palette;

    /** The renderer of answers. */
    @NotNull
    private final Markdown markdown;

    /** The settings that decide what is shown. */
    @NotNull
    private final Settings settings;

    /** The frame of the {@link Mascot} in the welcome banner. */
    private final long mascotFrame;

    /**
     * Creates a painter.
     *
     * <p>The painter follows {@link Setting#SHOW_TURN_DURATION}, {@link Setting#TIME_FORMAT},
     * {@link Setting#VERBOSE_OUTPUT} and, for the mascot, {@link Setting#REDUCE_MOTION}.</p>
     *
     * @param palette     the styles to draw with; must not be {@code null}
     * @param settings    the settings that decide what is shown; must not be {@code null}
     * @param mascotFrame the frame of the mascot in the welcome banner; any value
     * @throws NullPointerException if {@code palette} or {@code settings} is {@code null}
     */
    public TranscriptPainter(@NotNull final Palette palette, @NotNull final Settings settings,
                             final long mascotFrame) {
        this.palette = Objects.requireNonNull(palette, "palette");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.markdown = new Markdown(palette);
        this.mascotFrame = mascotFrame;
    }

    /**
     * Lays out the whole transcript.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TranscriptLayout layout = new TranscriptPainter(palette).paint(session.entries(), screen.width());
     * }</pre>
     *
     * @param entries the transcript, oldest first; must not be {@code null}
     * @param width   the width of the transcript area
     * @return the lines, oldest first, with an empty line after every block, and the positions of
     *         the prompts among them; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public TranscriptLayout paint(@NotNull final List<Entry> entries, final int width) {
        Objects.requireNonNull(entries, "entries");
        final List<Line> lines = new ArrayList<>();
        final List<TranscriptLayout.Prompt> prompts = new ArrayList<>();
        for (final Entry entry : entries) {
            final List<Line> block = switch (entry) {
                case Entry.Welcome welcome -> welcome(welcome);
                case Entry.UserPrompt prompt -> prompt(prompt, width);
                case Entry.TurnSummary summary -> this.settings.isOn(Setting.SHOW_TURN_DURATION)
                        ? List.of(Line.of("✻ " + summary.verb() + " for " + Elapsed.format(summary.elapsed())
                        + " · done " + summary.finishedAt().format(timeFormat()), this.palette.muted()))
                        : List.of();
                case Entry.AssistantText text -> answer(text, width);
                case Entry.ToolCall call -> toolCall(call, width);
                case Entry.TodoList todos -> todoList(todos, width);
                case Entry.Notice notice -> TextWrap.wrap(List.of(new Span(notice.text(), noticeStyle(notice.kind()))),
                        width, List.of(new Span(RESULT, this.palette.muted())),
                        List.of(new Span(RESULT_INDENT, this.palette.muted())));
            };
            if (entry instanceof Entry.UserPrompt && !block.isEmpty()) {
                prompts.add(new TranscriptLayout.Prompt(lines.size(), block.size()));
            }
            if (!block.isEmpty()) {
                lines.addAll(block);
                lines.add(Line.EMPTY);
            }
        }
        return new TranscriptLayout(lines, prompts);
    }

    /**
     * Returns the clock format {@link Setting#TIME_FORMAT} chooses.
     *
     * @return the formatter; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private DateTimeFormatter timeFormat() {
        return switch (this.settings.value(Setting.TIME_FORMAT)) {
            case "24h" -> TIME_24H;
            case "auto" -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault());
            default -> TIME;
        };
    }

    /**
     * Lays out a prompt of the user as a band across the whole width, so it stands out from the
     * answers around it.
     *
     * @param prompt the prompt; must not be {@code null}
     * @param width  the available width
     * @return the lines, each padded to {@code width}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private List<Line> prompt(@NotNull final Entry.UserPrompt prompt, final int width) {
        final Style band = this.palette.prompt();
        final Style marker = band.withForeground(Palette.MUTED);
        final List<Line> wrapped = TextWrap.wrap(List.of(new Span(prompt.text(), band)), Math.max(1, width - 1),
                List.of(new Span("> ", marker)), List.of(new Span("  ", marker)));
        final List<Line> lines = new ArrayList<>();
        for (final Line line : wrapped) {
            lines.add(line.plus(new Span(" ".repeat(Math.max(0, width - line.width())), band)));
        }
        return lines;
    }

    /**
     * Lays out the welcome banner: the current frame of the {@link Mascot} with the name and version,
     * the model and the working directory beside it, and a line about the models below.
     *
     * <p>Lines wider than the transcript are clipped when they are drawn.</p>
     *
     * @param welcome the banner; must not be {@code null}
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private List<Line> welcome(@NotNull final Entry.Welcome welcome) {
        final List<Line> beside = List.of(
                Line.of("Aether Assistant", this.palette.base().withBold(true))
                        .plus(new Span(" " + VERSION, this.palette.muted())),
                Line.of(welcome.model().displayName() + " · Scripted demo", this.palette.muted()),
                Line.of(welcome.workingDirectory() + " · ", this.palette.muted())
                        .plus(new Span("/help", this.palette.success())));
        final List<Line> lines = new ArrayList<>();
        final List<String> mascot = Mascot.frame(this.settings.isOn(Setting.REDUCE_MOTION) ? 0 : this.mascotFrame);
        for (int i = 0; i < mascot.size(); i++) {
            lines.add(Line.of(mascot.get(i), this.palette.highlight())
                    .plus(new Span("   ", this.palette.base()))
                    .plus(beside.get(i).spans().toArray(Span[]::new)));
        }
        lines.add(Line.EMPTY);
        lines.add(Line.of("Aether Large thinks longer, Aether Small answers fastest. Switch anytime with ",
                this.palette.base()).plus(new Span("/model", this.palette.accent()), new Span(".",
                this.palette.base())));
        return lines;
    }

    /**
     * Lays out an answer with its bullet.
     *
     * @param text  the answer; must not be {@code null}
     * @param width the available width
     * @return the lines; empty while no text has arrived; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private List<Line> answer(@NotNull final Entry.AssistantText text, final int width) {
        final List<Line> body = this.markdown.render(text.markdown(), Math.max(1, width - 2));
        if (body.isEmpty()) {
            return List.of();
        }
        final List<Line> lines = new ArrayList<>();
        for (int i = 0; i < body.size(); i++) {
            lines.add(body.get(i).prefixed(List.of(new Span(i == 0 ? BULLET : "  ", this.palette.base()))));
        }
        return lines;
    }

    /**
     * Lays out a tool call with its state, summary and output.
     *
     * @param call  the call; must not be {@code null}
     * @param width the available width
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private List<Line> toolCall(@NotNull final Entry.ToolCall call, final int width) {
        final Style bullet = switch (call.state()) {
            case AWAITING_PERMISSION, RUNNING -> this.palette.muted();
            case SUCCEEDED -> this.palette.success();
            case FAILED, REJECTED -> this.palette.error();
        };
        final String target = TextWidth.of(call.target()) > MAX_TARGET
                ? call.target().substring(0, Math.min(call.target().length(), MAX_TARGET - 1)) + "…" : call.target();
        final List<Line> lines = new ArrayList<>(TextWrap.wrap(
                List.of(new Span(call.tool(), this.palette.base().withBold(true)),
                        new Span("(" + target + ")", this.palette.base())),
                width, List.of(new Span(BULLET, bullet)), List.of(new Span("  ", this.palette.base()))));
        final String summary = switch (call.state()) {
            case AWAITING_PERMISSION -> "Waiting for permission…";
            case RUNNING -> "Running…";
            case SUCCEEDED, FAILED, REJECTED -> call.summary();
        };
        final Style summaryStyle = call.state() == ToolState.FAILED || call.state() == ToolState.REJECTED
                ? this.palette.error() : this.palette.muted();
        lines.addAll(TextWrap.wrap(List.of(new Span(summary, summaryStyle)), width,
                List.of(new Span(RESULT, this.palette.muted())), List.of(new Span(RESULT_INDENT,
                        this.palette.muted()))));
        if (call.state() != ToolState.SUCCEEDED || call.output().isEmpty()) {
            return lines;
        }
        if (call.diff()) {
            for (final String diffLine : call.output()) {
                final Style style = diffLine.startsWith("+") ? this.palette.base().withBackground(Palette.DIFF_ADDED)
                        : diffLine.startsWith("-") ? this.palette.base().withBackground(Palette.DIFF_REMOVED)
                        : this.palette.muted();
                final String padded = diffLine + " ".repeat(Math.max(0, width - RESULT_INDENT.length()
                        - TextWidth.of(diffLine)));
                lines.add(Line.of(RESULT_INDENT, this.palette.base()).plus(new Span(padded, style)));
            }
            return lines;
        }
        final boolean verbose = this.settings.isOn(Setting.VERBOSE_OUTPUT);
        if (call.tool().equals("Read") && !verbose) {
            return lines;
        }
        final List<String> output = call.output();
        final int shown = verbose ? VERBOSE_LINES : PREVIEW_LINES;
        for (int i = 0; i < Math.min(shown, output.size()); i++) {
            lines.add(Line.of(RESULT_INDENT + output.get(i), this.palette.muted()));
        }
        if (output.size() > shown) {
            lines.add(Line.of(RESULT_INDENT + "… +" + (output.size() - shown) + " lines",
                    this.palette.muted().withItalic(true)));
        }
        return lines;
    }

    /**
     * Lays out a todo list update.
     *
     * @param todos the list; must not be {@code null}
     * @param width the available width
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private List<Line> todoList(@NotNull final Entry.TodoList todos, final int width) {
        final List<Line> lines = new ArrayList<>();
        lines.add(Line.of(BULLET, this.palette.success()).plus(new Span("Update Todos",
                this.palette.base().withBold(true))));
        for (int i = 0; i < todos.items().size(); i++) {
            final TodoItem item = todos.items().get(i);
            final Style style = switch (item.status()) {
                case PENDING -> this.palette.base();
                case IN_PROGRESS -> this.palette.base().withBold(true);
                case COMPLETED -> this.palette.muted().withStrikethrough(true);
            };
            final String box = item.status() == TodoItem.Status.COMPLETED ? "☒ " : "☐ ";
            lines.addAll(TextWrap.wrap(List.of(new Span(item.text(), style)), width,
                    List.of(new Span(i == 0 ? RESULT : RESULT_INDENT, this.palette.muted()), new Span(box, style)),
                    List.of(new Span(RESULT_INDENT + "  ", this.palette.muted()))));
        }
        return lines;
    }

    /**
     * Returns the style of a notice.
     *
     * @param kind the kind of notice; must not be {@code null}
     * @return the style; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private Style noticeStyle(@NotNull final Entry.Notice.Kind kind) {
        return switch (kind) {
            case INFO -> this.palette.muted();
            case SUCCESS -> this.palette.success();
            case ERROR -> this.palette.error();
        };
    }
}
