package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.command.Candidate;
import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandContext;
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.CompletionRequest;
import de.splatgames.aether.tui.command.HelpRenderer;
import de.splatgames.aether.tui.command.HelpText;
import de.splatgames.aether.tui.command.OptionSpec;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * One command registry driven from two frontends: process arguments and slash commands typed into
 * a running session, with live Tab completion and help rendered from the command model.
 *
 * <p>The registry holds four commands:</p>
 * <ul>
 *   <li>{@code help [<command>...]} - help for a command path, or an overview; completes command
 *       names. From process arguments it prints the help; in a session it opens a modal overlay that
 *       Esc closes;</li>
 *   <li>{@code echo [-u|--upper] [--times <n>] <words>...} - repeats words; {@code --times} is
 *       converted with {@code Integer::parseInt}, so {@code --times x} is reported as an invalid
 *       value;</li>
 *   <li>{@code color set <name>} and {@code color show} - a group with two subcommands; the name is
 *       completed from {@code red}, {@code green} and {@code blue} and rejected otherwise;</li>
 *   <li>{@code quit} - ends the session.</li>
 * </ul>
 *
 * <p>In a session the bottom view is a prompt. Lines starting with {@code /} are executed; other
 * lines are echoed. Tab completes the word at the end of the line: a single candidate is inserted,
 * several are listed. Ctrl+C quits. A failed command shows its message and, for a known command,
 * its usage line.</p>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}. With arguments the demo runs one command and exits,
 * with status 2 on a command error; it needs no terminal:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-examples/target/classes
 * java -cp "$CP" de.splatgames.aether.tui.examples.CommandDemo echo --times 2 hello world
 * java -cp "$CP" de.splatgames.aether.tui.examples.CommandDemo help color set
 * }</pre>
 * <p>Without arguments it starts the interactive session, which needs a real terminal:</p>
 * <pre>{@code
 * java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.CommandDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CommandRegistry
 * @see HelpRenderer
 * @see CompletionRequest
 * @since 0.1.0
 */
public final class CommandDemo {

    /**
     * The colors {@code color set} accepts, in completion order.
     */
    @NotNull
    @Unmodifiable
    private static final List<String> COLORS = List.of("red", "green", "blue");

    /**
     * The flag of {@code echo} that upper-cases the words.
     */
    @NotNull
    private static final OptionSpec.Flag UPPER = OptionSpec.flag("-u").withAliases("--upper")
            .withDescription("print the words in upper case");

    /**
     * The option of {@code echo} that repeats the line.
     */
    @NotNull
    private static final OptionSpec.Value<Integer> TIMES = OptionSpec.value("--times", Integer::parseInt)
            .withLabel("n").withDescription("how often to print the words").withDefault(1);

    /**
     * The largest value {@code --times} accepts, so that the interactive handler, which runs on the
     * event loop thread and must not block it, always finishes quickly.
     */
    private static final int MAX_TIMES = 1_000;

    /**
     * The words of {@code echo}.
     */
    @NotNull
    private static final PositionalSpec.Rest<String> WORDS = PositionalSpec.rest("words")
            .withDescription("the words to print").withRequired(true);

    /**
     * The color name of {@code color set}, validated by its converter and completed from
     * {@link #COLORS}.
     */
    @NotNull
    private static final PositionalSpec.Single<String> COLOR_NAME = PositionalSpec.single("name",
                    CommandDemo::requireColor)
            .withDescription("one of red, green, blue")
            .withCompleter(request -> COLORS.stream()
                    .filter(color -> color.startsWith(request.word()))
                    .map(Candidate::of)
                    .toList());

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private CommandDemo() {
    }

    /**
     * Runs one command from the arguments, or the interactive session if there are none.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandDemo.main(new String[] {"echo", "--upper", "hello"});   // prints HELLO
     * }</pre>
     *
     * @param args the command and its arguments; empty for the interactive session
     * @throws IOException if the session is started and standard input or output is not a terminal,
     *                     or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final Transcript transcript = new Transcript();
        final CommandRegistry registry = createRegistry(transcript);
        if (args.length > 0) {
            try {
                final Cmd ignored = registry.execute(List.of(args), System.out, System.err);
            } catch (final CommandException e) {
                System.err.println("error: " + e.getMessage());
                final HelpText help = e.path().isEmpty()
                        ? HelpRenderer.standard().renderOverview(registry.commands())
                        : HelpRenderer.standard().renderCommand(e.path());
                System.err.print(help.plainText());
                System.exit(2);
            }
            return;
        }
        final ViewStack stack = new ViewStack();
        stack.push(new PromptView(registry, transcript));
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }

    /**
     * Builds the registry with the demo's four commands.
     *
     * <p>The handlers write through {@link #say(CommandContext, Transcript, String)}, so the same
     * handler prints to the chosen stream from process arguments and adds to the transcript in a
     * session.</p>
     *
     * @param transcript the prompt's output lines; must not be {@code null}
     * @return a new registry; never {@code null}
     */
    @NotNull
    private static CommandRegistry createRegistry(@NotNull final Transcript transcript) {
        final CommandRegistry registry = new CommandRegistry();
        final PositionalSpec.Rest<String> topic = PositionalSpec.rest("command")
                .withDescription("the command to explain, subcommands included")
                .withCompleter(request -> registry.commands().stream()
                        .map(CommandSpec::name)
                        .filter(name -> name.startsWith(request.word()))
                        .map(Candidate::of)
                        .toList());

        registry.register(Command.named("help")
                .description("Show help for all commands or for one command")
                .positional(topic)
                .handler(context -> {
                    final List<String> words = context.args().values(topic);
                    final HelpText text = words.isEmpty()
                            ? HelpRenderer.standard().renderOverview(registry.commands())
                            : HelpRenderer.standard().renderCommand(resolvePath(registry, words));
                    switch (context) {
                        case CommandContext.ProcessInvocation process -> process.out().print(text.plainText());
                        case CommandContext.InteractiveInvocation interactive ->
                                interactive.stack().push(new HelpView(text));
                    }
                    return Cmd.none();
                })
                .build());

        registry.register(Command.named("echo")
                .description("Print words")
                .option(UPPER)
                .option(TIMES)
                .positional(WORDS)
                .handler(context -> {
                    String line = String.join(" ", context.args().values(WORDS));
                    if (context.args().flag(UPPER)) {
                        line = line.toUpperCase(Locale.ROOT);
                    }
                    final int times = context.args().value(TIMES).orElseThrow();
                    if (times < 0) {
                        throw new CommandException("--times must not be negative", context.args().path());
                    }
                    if (times > MAX_TIMES) {
                        throw new CommandException("--times must not be greater than " + MAX_TIMES,
                                context.args().path());
                    }
                    for (int i = 0; i < times; i++) {
                        say(context, transcript, line);
                    }
                    return Cmd.none();
                })
                .build());

        registry.register(Command.named("color")
                .description("Show or change the accent color of the prompt")
                .subcommand(Command.named("set")
                        .description("Change the accent color")
                        .positional(COLOR_NAME)
                        .handler(context -> {
                            transcript.color = context.args().value(COLOR_NAME).orElseThrow();
                            say(context, transcript, "accent color set to " + transcript.color);
                            return Cmd.none();
                        })
                        .build())
                .subcommand(Command.named("show")
                        .description("Show the accent color")
                        .handler(context -> {
                            say(context, transcript, "accent color is " + transcript.color);
                            return Cmd.none();
                        })
                        .build())
                .build());

        registry.register(Command.named("quit").alias("exit")
                .description("Leave the session")
                .handler(context -> Cmd.quit())
                .build());
        return registry;
    }

    /**
     * Resolves the words of {@code help} to a command path.
     *
     * @param registry the registry; must not be {@code null}
     * @param words    a command name followed by subcommand names; must not be {@code null} nor
     *                 empty
     * @return the path, root first; never {@code null}
     * @throws CommandException if a word names no command or subcommand
     */
    @NotNull
    private static List<CommandSpec> resolvePath(@NotNull final CommandRegistry registry,
                                                 @NotNull final List<String> words)
            throws CommandException {
        final List<CommandSpec> path = new ArrayList<>();
        CommandSpec current = registry.resolve(words.getFirst())
                .orElseThrow(() -> new CommandException("unknown command '" + words.getFirst() + "'"));
        path.add(current);
        for (final String word : words.subList(1, words.size())) {
            final CommandSpec parent = current;
            current = parent.subcommand(word).orElseThrow(() -> new CommandException(
                    "unknown subcommand '" + word + "' for '" + parent.name() + "'", List.copyOf(path)));
            path.add(current);
        }
        return path;
    }

    /**
     * Writes a line to the output of the current frontend.
     *
     * @param context    the invocation; must not be {@code null}
     * @param transcript the session's output lines; must not be {@code null}
     * @param line       the line; must not be {@code null}
     */
    private static void say(@NotNull final CommandContext context, @NotNull final Transcript transcript,
                            @NotNull final String line) {
        switch (context) {
            case CommandContext.ProcessInvocation process -> process.out().println(line);
            case CommandContext.InteractiveInvocation interactive -> transcript.lines.add(line);
        }
    }

    /**
     * Converts the text of {@code color set}, accepting only the known colors.
     *
     * @param text the typed name; must not be {@code null}
     * @return {@code text}
     * @throws IllegalArgumentException if {@code text} is not one of {@link #COLORS}
     */
    @Contract(pure = true)
    @NotNull
    private static String requireColor(@NotNull final String text) {
        if (!COLORS.contains(text)) {
            throw new IllegalArgumentException("expected one of " + String.join(", ", COLORS));
        }
        return text;
    }

    /**
     * Returns the terminal color of a color name.
     *
     * @param name one of {@link #COLORS}; must not be {@code null}
     * @return the ANSI palette color; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Color paletteColor(@NotNull final String name) {
        return switch (name) {
            case "red" -> Color.indexed(1);
            case "green" -> Color.indexed(2);
            default -> Color.indexed(4);
        };
    }

    /**
     * Returns the style of a help span for a role.
     *
     * @param role  the role of the span; must not be {@code null}
     * @param theme the theme to draw with; must not be {@code null}
     * @return the style; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Style styleOf(@NotNull final HelpText.Role role, @NotNull final Theme theme) {
        final Style base = theme.baseStyle();
        return switch (role) {
            case TEXT -> base;
            case HEADING -> base.withBold(true);
            case COMMAND -> base.withForeground(theme.accent()).withBold(true);
            case OPTION -> base.withForeground(theme.success());
            case ARGUMENT -> base.withItalic(true);
        };
    }

    /**
     * The state the command handlers share with the prompt: its output lines and the accent color.
     *
     * <p>Mutated by handlers - on the event loop thread in a session, on the main thread when a
     * single command runs from process arguments - and never by two threads.</p>
     */
    private static final class Transcript {

        /**
         * The output lines of the session, oldest first.
         */
        @NotNull
        private final List<String> lines = new ArrayList<>();

        /**
         * The accent color name, one of {@link #COLORS}.
         */
        @NotNull
        private String color = "blue";

        /**
         * Creates an empty transcript with the color {@code blue}.
         */
        private Transcript() {
        }
    }

    /**
     * The bottom view: output lines, a hint line and the prompt line.
     *
     * <p>Mutated only by the view stack on the event loop thread.</p>
     */
    private static final class PromptView implements View {

        /**
         * The Enter key without modifiers.
         */
        @NotNull
        private static final KeyEvent ENTER =
                new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE);

        /**
         * The Tab key without modifiers.
         */
        @NotNull
        private static final KeyEvent TAB =
                new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE);

        /**
         * The Backspace key without modifiers.
         */
        @NotNull
        private static final KeyEvent BACKSPACE =
                new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.BACKSPACE, Modifiers.NONE);

        /**
         * Ctrl+C, which quits.
         */
        @NotNull
        private static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);

        /**
         * The registry the prompt executes and completes against.
         */
        @NotNull
        private final CommandRegistry registry;

        /**
         * The output lines and accent color shared with the handlers.
         */
        @NotNull
        private final Transcript transcript;

        /**
         * The line being typed; the cursor is always at its end.
         */
        @NotNull
        private final StringBuilder text = new StringBuilder();

        /**
         * The completion candidates shown under the output, or empty.
         */
        @NotNull
        private String hint = "";

        /**
         * The context of the current stay; {@code null} until entered.
         */
        @Nullable
        private ViewContext context;

        /**
         * Creates the prompt.
         *
         * @param registry   the registry to execute and complete against; must not be {@code null}
         * @param transcript the shared output; must not be {@code null}
         */
        private PromptView(@NotNull final CommandRegistry registry, @NotNull final Transcript transcript) {
            this.registry = registry;
            this.transcript = transcript;
            transcript.lines.add("Type /help, /echo hello, /color set <Tab> or /quit. Ctrl+C quits.");
        }

        /**
         * Remembers the context.
         *
         * @param context the handle of this stay; never {@code null}
         * @return {@link Cmd#none()}; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            return Cmd.none();
        }

        /**
         * Edits the line, completes on Tab, executes on Enter and quits on Ctrl+C.
         *
         * @param msg the message; never {@code null}
         * @return the result of the key, carrying the command a slash command returned; never
         *         {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (!(msg instanceof Msg.Input(KeyEvent key))) {
                return DispatchResult.ignored();
            }
            if (key.equals(CTRL_C)) {
                return DispatchResult.consumed(Cmd.quit());
            }
            if (key.equals(ENTER)) {
                return DispatchResult.consumed(submit());
            }
            if (key.equals(TAB)) {
                complete();
                return DispatchResult.consumed();
            }
            if (key.equals(BACKSPACE)) {
                if (!this.text.isEmpty()) {
                    this.text.setLength(this.text.offsetByCodePoints(this.text.length(), -1));
                }
                return DispatchResult.consumed();
            }
            if (key instanceof KeyEvent.CharKey(int codePoint, Modifiers modifiers) && modifiers.isNone()) {
                this.text.appendCodePoint(codePoint);
                return DispatchResult.consumed();
            }
            return DispatchResult.ignored();
        }

        /**
         * Executes or echoes the typed line and clears it.
         *
         * @return the command the executed handler returned, or {@link Cmd#none()}; never
         *         {@code null}
         */
        @NotNull
        private Cmd submit() {
            final String line = this.text.toString();
            this.text.setLength(0);
            this.hint = "";
            if (!line.startsWith("/")) {
                if (!line.isBlank()) {
                    this.transcript.lines.add(line);
                }
                return Cmd.none();
            }
            this.transcript.lines.add("> " + line);
            try {
                return this.registry.execute(line.substring(1), Objects.requireNonNull(this.context,
                        "context").stack());
            } catch (final CommandException e) {
                this.transcript.lines.add("error: " + e.getMessage());
                if (!e.path().isEmpty()) {
                    final HelpText usage = HelpRenderer.standard().renderCommand(e.path());
                    this.transcript.lines.add(usage.lines().getFirst().text());
                }
                return Cmd.none();
            }
        }

        /**
         * Completes the word at the end of a slash command.
         *
         * <p>The slash is not part of the command model, so the request is made for the text after
         * it and the result is put back behind a slash.</p>
         */
        private void complete() {
            final String line = this.text.toString();
            if (!line.startsWith("/")) {
                return;
            }
            final CompletionRequest request = new CompletionRequest(line.substring(1), line.length() - 1);
            final List<Candidate> candidates = this.registry.complete(request);
            if (candidates.size() == 1) {
                this.text.setLength(0);
                this.text.append('/').append(request.apply(candidates.getFirst()).line());
                this.hint = "";
            } else {
                this.hint = candidates.stream().map(Candidate::display).collect(Collectors.joining("  "));
            }
        }

        /**
         * Draws the output that fits, the hint line and the prompt line with the cursor.
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", base));
            if (screen.height() < 3) {
                return;
            }
            screen.putString(1, 0, "Aether TUI command demo", base.withForeground(theme.accent()).withBold(true));
            final int promptRow = screen.height() - 1;
            final int visible = Math.max(0, promptRow - 2);
            final List<String> lines = this.transcript.lines;
            final int first = Math.max(0, lines.size() - visible);
            for (int index = first; index < lines.size(); index++) {
                screen.putString(1, 1 + index - first, lines.get(index), base);
            }
            screen.putString(1, promptRow - 1, this.hint, base.withDim(true));
            final Style accent = base.withForeground(paletteColor(this.transcript.color)).withBold(true);
            final int start = screen.putString(1, promptRow, "> ", accent);
            final int end = screen.putString(start, promptRow, this.text.toString(), base);
            if (end < screen.width()) {
                screen.setCursor(new Position(end, promptRow));
            }
        }
    }

    /**
     * A modal overlay that shows rendered help, styled per span role, until Esc is pressed.
     *
     * <p>Mutated only by the view stack on the event loop thread.</p>
     */
    private static final class HelpView implements View {

        /**
         * The Esc key without modifiers.
         */
        @NotNull
        private static final KeyEvent ESCAPE =
                new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE);

        /**
         * The help to show.
         */
        @NotNull
        private final HelpText help;

        /**
         * The context of the current stay; {@code null} until entered.
         */
        @Nullable
        private ViewContext context;

        /**
         * Creates the overlay.
         *
         * @param help the help to show; must not be {@code null}
         */
        private HelpView(@NotNull final HelpText help) {
            this.help = help;
        }

        /**
         * Remembers the context.
         *
         * @param context the handle of this stay; never {@code null}
         * @return {@link Cmd#none()}; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            this.context = context;
            return Cmd.none();
        }

        /**
         * Closes the overlay on Esc and swallows every other key, since the overlay is modal.
         *
         * @param msg the message; never {@code null}
         * @return consumed for keys, ignored otherwise; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (msg instanceof Msg.Input(KeyEvent key)) {
                if (key.equals(ESCAPE) && this.context != null) {
                    this.context.close();
                }
                return DispatchResult.consumed();
            }
            return DispatchResult.ignored();
        }

        /**
         * Draws the help in a framed box centered over the prompt.
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final String footer = "Esc closes";
            int width = TextWidth.of(footer);
            for (final HelpText.Line line : this.help.lines()) {
                width = Math.max(width, line.width());
            }
            final int boxWidth = width + 4;
            final int boxHeight = this.help.lines().size() + 4;
            final ScreenBuffer box = new ScreenBuffer(boxWidth, boxHeight);
            final Style border = theme.baseStyle().withForeground(theme.accent());
            box.fill(0, 0, boxWidth, boxHeight, new Cell(" ", theme.baseStyle()));
            box.putString(0, 0, "+" + "-".repeat(boxWidth - 2) + "+", border);
            box.putString(0, boxHeight - 1, "+" + "-".repeat(boxWidth - 2) + "+", border);
            for (int row = 1; row < boxHeight - 1; row++) {
                box.putString(0, row, "|", border);
                box.putString(boxWidth - 1, row, "|", border);
            }
            for (int row = 0; row < this.help.lines().size(); row++) {
                int column = 2;
                for (final HelpText.Span span : this.help.lines().get(row).spans()) {
                    column = box.putString(column, row + 1, span.text(), styleOf(span.role(), theme));
                }
            }
            box.putString(2, boxHeight - 2, footer, theme.baseStyle().withDim(true));
            Layout.drawCentered(screen, box.toFrame());
        }

        /**
         * Returns {@code false}: the prompt stays visible around the box.
         *
         * @return {@code false}
         */
        @Override
        public boolean isOpaque() {
            return false;
        }
    }
}
