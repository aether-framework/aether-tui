package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The renderer behind {@link HelpRenderer#standard()}.
 *
 * <p>Output of {@link #renderCommand(List)}, blocks separated by exactly one blank line:</p>
 * <pre>
 * Usage: config [options] &lt;key&gt; [&lt;value&gt;]
 *
 * Show or edit configuration
 *
 * Aliases: cfg
 *
 * Arguments:
 *   &lt;key&gt;    the key
 *   &lt;value&gt;  the new value
 *
 * Options:
 *   -j, --json       machine-readable output
 *   --scope &lt;scope&gt;  where to write (default: user)
 * </pre>
 * <p>Within a section, descriptions start two columns after the widest term, measured in terminal
 * cells; further description lines are indented to the same column. Lines never end in
 * spaces.</p>
 *
 * <p>Stateless; safe to use from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
final class StandardHelpRenderer implements HelpRenderer {

    /**
     * The shared instance returned by {@link HelpRenderer#standard()}.
     */
    @NotNull
    static final StandardHelpRenderer INSTANCE = new StandardHelpRenderer();

    /**
     * The indentation of section entries.
     */
    @NotNull
    private static final String INDENT = "  ";

    /**
     * The gap between the widest term of a section and the descriptions.
     */
    private static final int GAP = 2;

    /**
     * Creates the renderer; only {@link #INSTANCE} exists.
     */
    private StandardHelpRenderer() {
    }

    /**
     * Renders usage, description, aliases and the argument, option and command sections of the last
     * command of a path.
     *
     * @param path the command and its ancestors, root first; must not be {@code null}, empty or
     *             contain {@code null}
     * @return the help; never {@code null}
     * @throws NullPointerException     if {@code path} or an element is {@code null}
     * @throws IllegalArgumentException if {@code path} is empty or not a chain of subcommands
     */
    @Override
    @NotNull
    public HelpText renderCommand(@NotNull final List<CommandSpec> path) {
        final List<CommandSpec> commands = List.copyOf(Objects.requireNonNull(path, "path"));
        if (commands.isEmpty()) {
            throw new IllegalArgumentException("path is empty");
        }
        for (int index = 1; index < commands.size(); index++) {
            final CommandSpec parent = commands.get(index - 1);
            final CommandSpec child = commands.get(index);
            if (!parent.subcommands().contains(child)) {
                throw new IllegalArgumentException(
                        "'" + child.name() + "' is not a subcommand of '" + parent.name() + "'");
            }
        }
        final CommandSpec leaf = commands.getLast();
        final List<List<HelpText.Line>> blocks = new ArrayList<>();

        blocks.add(List.of(usage(commands, leaf)));

        if (!leaf.description().isEmpty()) {
            final List<HelpText.Line> description = new ArrayList<>();
            for (final String part : splitLines(leaf.description())) {
                description.add(part.isEmpty() ? blank() : line(text(part)));
            }
            blocks.add(description);
        }

        if (!leaf.aliases().isEmpty()) {
            final List<HelpText.Span> spans = new ArrayList<>();
            spans.add(new HelpText.Span("Aliases:", HelpText.Role.HEADING));
            spans.add(text(" "));
            addJoined(spans, leaf.aliases(), HelpText.Role.COMMAND);
            blocks.add(List.of(new HelpText.Line(spans)));
        }

        if (!leaf.positionals().isEmpty()) {
            final List<Entry> entries = new ArrayList<>();
            for (final PositionalSpec positional : leaf.positionals()) {
                entries.add(argumentEntry(positional));
            }
            blocks.add(section("Arguments:", entries));
        }

        if (!leaf.options().isEmpty()) {
            final List<Entry> entries = new ArrayList<>();
            for (final OptionSpec option : leaf.options()) {
                entries.add(optionEntry(option));
            }
            blocks.add(section("Options:", entries));
        }

        if (!leaf.subcommands().isEmpty()) {
            blocks.add(section("Commands:", commandEntries(leaf.subcommands())));
        }

        final List<HelpText.Line> lines = new ArrayList<>();
        for (final List<HelpText.Line> block : blocks) {
            if (!lines.isEmpty()) {
                lines.add(blank());
            }
            lines.addAll(block);
        }
        return new HelpText(lines);
    }

    /**
     * Renders a {@code Commands:} section listing the given commands.
     *
     * @param commands the commands; must not be {@code null} nor contain {@code null}
     * @return the help, without lines for an empty list; never {@code null}
     * @throws NullPointerException if {@code commands} or an element is {@code null}
     */
    @Override
    @NotNull
    public HelpText renderOverview(@NotNull final List<CommandSpec> commands) {
        final List<CommandSpec> copy = List.copyOf(Objects.requireNonNull(commands, "commands"));
        if (copy.isEmpty()) {
            return new HelpText(List.of());
        }
        return new HelpText(section("Commands:", commandEntries(copy)));
    }

    /**
     * Builds the usage line of a command.
     *
     * @param path the command path, root first; must not be {@code null}
     * @param leaf the last element of {@code path}; must not be {@code null}
     * @return the usage line; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static HelpText.Line usage(@NotNull final List<CommandSpec> path,
                                       @NotNull final CommandSpec leaf) {
        final List<HelpText.Span> spans = new ArrayList<>();
        spans.add(new HelpText.Span("Usage:", HelpText.Role.HEADING));
        spans.add(text(" "));
        final List<String> names = new ArrayList<>(path.size());
        for (final CommandSpec command : path) {
            names.add(command.name());
        }
        spans.add(new HelpText.Span(String.join(" ", names), HelpText.Role.COMMAND));
        if (!leaf.options().isEmpty()) {
            spans.add(text(" [options]"));
        }
        for (final PositionalSpec positional : leaf.positionals()) {
            final String label = "<" + positional.label() + ">";
            final String synopsis = switch (positional) {
                case PositionalSpec.Single<?> single -> single.required() ? label : "[" + label + "]";
                case PositionalSpec.Rest<?> rest -> rest.required() ? label + "..." : "[" + label + "...]";
            };
            spans.add(text(" "));
            spans.add(new HelpText.Span(synopsis, HelpText.Role.ARGUMENT));
        }
        if (!leaf.subcommands().isEmpty()) {
            spans.add(text(" "));
            spans.add(new HelpText.Span("<command>", HelpText.Role.ARGUMENT));
        }
        return new HelpText.Line(spans);
    }

    /**
     * Builds the section entry of a positional argument.
     *
     * <p>Not free of side effects in general: a default value is rendered with its own
     * {@code toString()}.</p>
     *
     * @param positional the argument; must not be {@code null}
     * @return the entry; never {@code null}
     */
    @NotNull
    private static Entry argumentEntry(@NotNull final PositionalSpec positional) {
        return switch (positional) {
            case PositionalSpec.Single<?> single -> new Entry(
                    List.of(new HelpText.Span("<" + single.label() + ">", HelpText.Role.ARGUMENT)),
                    describe(single.description(),
                            single.defaultValue().map(value -> "(default: " + value + ")").orElse(null)));
            case PositionalSpec.Rest<?> rest -> new Entry(
                    List.of(new HelpText.Span("<" + rest.label() + ">...", HelpText.Role.ARGUMENT)),
                    describe(rest.description(), null));
        };
    }

    /**
     * Builds the section entry of an option.
     *
     * <p>Not free of side effects in general: a default value is rendered with its own
     * {@code toString()}.</p>
     *
     * @param option the option; must not be {@code null}
     * @return the entry; never {@code null}
     */
    @NotNull
    private static Entry optionEntry(@NotNull final OptionSpec option) {
        final List<HelpText.Span> term = new ArrayList<>();
        addJoined(term, option.names(), HelpText.Role.OPTION);
        final String suffix;
        switch (option) {
            case OptionSpec.Flag flag -> suffix = null;
            case OptionSpec.Value<?> value -> {
                addLabel(term, value.label());
                if (value.required()) {
                    suffix = "(required)";
                } else {
                    suffix = value.defaultValue().map(v -> "(default: " + v + ")").orElse(null);
                }
            }
            case OptionSpec.Repeatable<?> repeatable -> {
                addLabel(term, repeatable.label());
                suffix = "(repeatable)";
            }
        }
        return new Entry(term, describe(option.description(), suffix));
    }

    /**
     * Builds the section entries of commands: names and aliases, then the description.
     *
     * @param commands the commands; must not be {@code null}
     * @return the entries in order; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static List<Entry> commandEntries(@NotNull final List<CommandSpec> commands) {
        final List<Entry> entries = new ArrayList<>(commands.size());
        for (final CommandSpec command : commands) {
            final List<HelpText.Span> term = new ArrayList<>();
            addJoined(term, command.names(), HelpText.Role.COMMAND);
            entries.add(new Entry(term, describe(command.description(), null)));
        }
        return entries;
    }

    /**
     * Lays out a section: its heading, then one aligned entry per element.
     *
     * @param heading the heading text; must not be {@code null}
     * @param entries the entries in order; must not be {@code null}
     * @return the lines of the section; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static List<HelpText.Line> section(@NotNull final String heading,
                                               @NotNull final List<Entry> entries) {
        int termWidth = 0;
        for (final Entry entry : entries) {
            termWidth = Math.max(termWidth, entry.width());
        }
        final List<HelpText.Line> lines = new ArrayList<>();
        lines.add(line(new HelpText.Span(heading, HelpText.Role.HEADING)));
        final String continuation = " ".repeat(INDENT.length() + termWidth + GAP);
        for (final Entry entry : entries) {
            final List<HelpText.Span> first = new ArrayList<>();
            first.add(text(INDENT));
            first.addAll(entry.term());
            if (!entry.description().isEmpty() && !entry.description().getFirst().isEmpty()) {
                first.add(text(" ".repeat(termWidth - entry.width() + GAP)));
                first.add(text(entry.description().getFirst()));
            }
            lines.add(new HelpText.Line(first));
            for (int index = 1; index < entry.description().size(); index++) {
                final String part = entry.description().get(index);
                lines.add(part.isEmpty() ? blank() : line(text(continuation), text(part)));
            }
        }
        return lines;
    }

    /**
     * Splits a description into lines and appends a suffix such as {@code (required)}.
     *
     * <p>The suffix is split the same way as the description: a suffix built from a default
     * value's {@code toString()} may itself contain a line break, and every line it produces
     * becomes its own entry so it never reaches a {@link HelpText.Span}, which rejects line
     * breaks.</p>
     *
     * @param description the description; must not be {@code null}, may be empty
     * @param suffix      the suffix, or {@code null} for none; may contain a line break
     * @return the description lines with the first line of the suffix appended to the last one
     *         and any further suffix lines following, or the suffix's lines alone if the
     *         description is empty; empty if both are absent; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static List<String> describe(@NotNull final String description, @Nullable final String suffix) {
        final List<String> parts = description.isEmpty() ? new ArrayList<>() : new ArrayList<>(splitLines(description));
        if (suffix != null) {
            final List<String> suffixLines = splitLines(suffix);
            if (parts.isEmpty()) {
                parts.addAll(suffixLines);
            } else {
                final String last = parts.getLast();
                final String first = suffixLines.getFirst();
                parts.set(parts.size() - 1, last.isEmpty() ? first : last + " " + first);
                parts.addAll(suffixLines.subList(1, suffixLines.size()));
            }
        }
        return parts;
    }

    /**
     * Splits text at {@code \r\n}, {@code \r} and {@code \n}, keeping empty parts.
     *
     * @param text the text; must not be {@code null}
     * @return the parts; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static List<String> splitLines(@NotNull final String text) {
        return Arrays.asList(text.split("\r\n|\r|\n", -1));
    }

    /**
     * Adds texts as spans of one role, separated by {@code ", "} text spans.
     *
     * @param spans the list to add to; must not be {@code null}
     * @param texts the texts; must not be {@code null}
     * @param role  the role of the texts; must not be {@code null}
     */
    private static void addJoined(@NotNull final List<HelpText.Span> spans, @NotNull final List<String> texts,
                                  @NotNull final HelpText.Role role) {
        for (int index = 0; index < texts.size(); index++) {
            if (index > 0) {
                spans.add(text(", "));
            }
            spans.add(new HelpText.Span(texts.get(index), role));
        }
    }

    /**
     * Adds {@code " <label>"} to an option term.
     *
     * @param spans the term spans; must not be {@code null}
     * @param label the value label; must not be {@code null}
     */
    private static void addLabel(@NotNull final List<HelpText.Span> spans, @NotNull final String label) {
        spans.add(text(" "));
        spans.add(new HelpText.Span("<" + label + ">", HelpText.Role.ARGUMENT));
    }

    /**
     * Creates a {@link HelpText.Role#TEXT} span.
     *
     * @param text the text; must not be {@code null}
     * @return a new span; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static HelpText.Span text(@NotNull final String text) {
        return new HelpText.Span(text, HelpText.Role.TEXT);
    }

    /**
     * Creates a line of spans.
     *
     * @param spans the spans; must not be {@code null}
     * @return a new line; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static HelpText.Line line(@NotNull final HelpText.Span... spans) {
        return new HelpText.Line(List.of(spans));
    }

    /**
     * Creates a blank line.
     *
     * @return a new line without spans; never {@code null}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    private static HelpText.Line blank() {
        return new HelpText.Line(List.of());
    }

    /**
     * One entry of a section: the term spans and the description lines next to it.
     *
     * @param term        the spans of the term; must not be {@code null}
     * @param description the description lines, suffix included; must not be {@code null}, may be
     *                    empty
     */
    private record Entry(@NotNull List<HelpText.Span> term, @NotNull List<String> description) {

        /**
         * Returns the width of the term in terminal cells.
         *
         * @return the cell width of the concatenated term texts
         */
        @Contract(pure = true)
        private int width() {
            final StringBuilder text = new StringBuilder();
            for (final HelpText.Span span : this.term) {
                text.append(span.text());
            }
            return TextWidth.of(text);
        }
    }
}
