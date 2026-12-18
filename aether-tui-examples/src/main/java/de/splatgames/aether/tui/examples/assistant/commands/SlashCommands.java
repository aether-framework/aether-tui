package de.splatgames.aether.tui.examples.assistant.commands;

import de.splatgames.aether.tui.command.Candidate;
import de.splatgames.aether.tui.command.Command;
import de.splatgames.aether.tui.command.CommandContext;
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.HelpRenderer;
import de.splatgames.aether.tui.command.HelpText;
import de.splatgames.aether.tui.command.PositionalSpec;
import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.assistant.agent.AgentRunner;
import de.splatgames.aether.tui.examples.assistant.session.Model;
import de.splatgames.aether.tui.examples.assistant.session.Session;
import de.splatgames.aether.tui.examples.assistant.tools.Toolbox;
import de.splatgames.aether.tui.examples.assistant.transcript.Entry;
import de.splatgames.aether.tui.examples.assistant.ui.Line;
import de.splatgames.aether.tui.examples.assistant.ui.Palette;
import de.splatgames.aether.tui.examples.assistant.ui.Span;
import de.splatgames.aether.tui.examples.assistant.views.InfoOverlay;
import de.splatgames.aether.tui.examples.assistant.views.ModelPicker;
import de.splatgames.aether.tui.examples.assistant.views.SettingsView;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.View;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * The slash commands of the assistant.
 *
 * <p>Each command is an ordinary {@link CommandSpec} in a {@link CommandRegistry}: the prompt parses a
 * line starting with {@code /} with the registry, and completion, suggestions, argument errors and
 * help all come from the same model.</p>
 *
 * <h2>Commands</h2>
 * <ul>
 *   <li>{@code /help} - lists the commands;</li>
 *   <li>{@code /clear} ({@code /reset}) - interrupts the assistant and clears the conversation;</li>
 *   <li>{@code /compact} - replaces the conversation with a short summary;</li>
 *   <li>{@code /model [large|medium|small]} - switches the model, or opens the picker;</li>
 *   <li>{@code /status}, {@code /config} ({@code /settings}), {@code /usage}, {@code /stats} - open the
 *       settings screen on that tab;</li>
 *   <li>{@code /cost} - shows the tokens used and their simulated cost;</li>
 *   <li>{@code /todos} - shows the assistant's todo list;</li>
 *   <li>{@code /quit} ({@code /exit}) - ends the session.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>The handlers run on the event loop thread, where the session and the runner live.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class SlashCommands {

    /**
     * Prevents instantiation: this class only builds the registry.
     */
    private SlashCommands() {
    }

    /**
     * Creates the registry with every slash command.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CommandRegistry registry = SlashCommands.create(session, runner, Toolbox.standard(), InstantSource.system());
     * Cmd result = registry.execute("model small", stack);
     * }</pre>
     *
     * @param session the session the commands act on; must not be {@code null}
     * @param runner  the runner commands interrupt; must not be {@code null}
     * @param toolbox the tools, for the Status tab of the settings; must not be {@code null}
     * @param clock   the clock for the Stats tab of the settings; must not be {@code null}
     * @return a new registry; never {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    @NotNull
    public static CommandRegistry create(@NotNull final Session session, @NotNull final AgentRunner runner,
                                         @NotNull final Toolbox toolbox, @NotNull final InstantSource clock) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(runner, "runner");
        Objects.requireNonNull(toolbox, "toolbox");
        Objects.requireNonNull(clock, "clock");
        final CommandRegistry registry = new CommandRegistry();
        final PositionalSpec.Single<String> modelName = PositionalSpec.single("model")
                .withDescription("large, medium or small")
                .withCompleter(request -> List.of(Model.values()).stream()
                        .map(Model::shortName)
                        .filter(name -> name.startsWith(request.word().toLowerCase(Locale.ROOT)))
                        .map(Candidate::of)
                        .toList());

        registry.register(Command.named("help")
                .description("Show the available commands")
                .handler(context -> show(context, "Help", helpLines(registry)))
                .build());
        registry.register(Command.named("clear").alias("reset")
                .description("Clear the conversation history")
                .handler(context -> {
                    final Cmd interrupted = runner.interrupt();
                    session.clear();
                    return interrupted;
                })
                .build());
        registry.register(Command.named("compact")
                .description("Replace the conversation with a summary to free context")
                .handler(context -> {
                    final Cmd interrupted = runner.interrupt();
                    final long turns = session.entries().stream().filter(Entry.UserPrompt.class::isInstance).count();
                    session.clear();
                    session.append(new Entry.Notice("Compacted " + turns + (turns == 1 ? " turn" : " turns")
                            + " into a summary (simulated). Ctrl+C twice to exit.", Entry.Notice.Kind.SUCCESS));
                    return interrupted;
                })
                .build());
        registry.register(Command.named("model")
                .description("Switch the model")
                .positional(modelName)
                .handler(context -> {
                    final Optional<String> name = context.args().value(modelName);
                    if (name.isEmpty()) {
                        return push(context, new ModelPicker(session));
                    }
                    final Model model = Model.byShortName(name.get()).orElseThrow(() -> new CommandException(
                            "unknown model '" + name.get() + "'", context.args().path()));
                    session.setModel(model);
                    session.append(new Entry.Notice("Set model to " + model.displayName(), Entry.Notice.Kind.SUCCESS));
                    return Cmd.none();
                })
                .build());
        registry.register(Command.named("status")
                .description("Show the model, the mode, the directory and the tools")
                .handler(context -> push(context, new SettingsView(session, toolbox, clock, SettingsView.Tab.STATUS)))
                .build());
        registry.register(Command.named("config").alias("settings")
                .description("Open the settings")
                .handler(context -> push(context, new SettingsView(session, toolbox, clock, SettingsView.Tab.CONFIG)))
                .build());
        registry.register(Command.named("usage")
                .description("Show the context, the tokens and their cost")
                .handler(context -> push(context, new SettingsView(session, toolbox, clock, SettingsView.Tab.USAGE)))
                .build());
        registry.register(Command.named("stats")
                .description("Show the statistics of this session")
                .handler(context -> push(context, new SettingsView(session, toolbox, clock, SettingsView.Tab.STATS)))
                .build());
        registry.register(Command.named("cost")
                .description("Show the tokens used and their cost")
                .handler(context -> {
                    session.append(new Entry.Notice(String.format(Locale.ROOT,
                            "Total cost: $%.4f · %,d input and %,d output tokens (simulated)",
                            session.model().cost(session.usage()), session.usage().inputTokens(),
                            session.usage().outputTokens()), Entry.Notice.Kind.INFO));
                    return Cmd.none();
                })
                .build());
        registry.register(Command.named("todos")
                .description("Show the assistant's todo list")
                .handler(context -> {
                    if (session.todos().isEmpty()) {
                        session.append(new Entry.Notice("No todos yet. Ask me to fix something.",
                                Entry.Notice.Kind.INFO));
                    } else {
                        session.append(new Entry.TodoList(session.todos()));
                    }
                    return Cmd.none();
                })
                .build());
        registry.register(Command.named("quit").alias("exit")
                .description("Exit the assistant")
                .handler(context -> Cmd.quit())
                .build());
        return registry;
    }

    /**
     * Shows lines in an overlay, or prints them when the command runs outside a session.
     *
     * @param context the invocation; must not be {@code null}
     * @param title   the overlay title; must not be {@code null}
     * @param lines   the lines; must not be {@code null}
     * @return {@link Cmd#none()}; never {@code null}
     */
    @NotNull
    private static Cmd show(@NotNull final CommandContext context, @NotNull final String title,
                            @NotNull final List<Line> lines) {
        return switch (context) {
            case CommandContext.InteractiveInvocation interactive -> {
                interactive.stack().push(new InfoOverlay(title, lines));
                yield Cmd.none();
            }
            case CommandContext.ProcessInvocation process -> {
                lines.forEach(line -> process.out().println(line.text()));
                yield Cmd.none();
            }
        };
    }

    /**
     * Pushes a view when the command runs in a session.
     *
     * @param context the invocation; must not be {@code null}
     * @param view    the view; must not be {@code null}
     * @return {@link Cmd#none()}; never {@code null}
     * @throws CommandException if the command runs outside a session, where there is no screen
     */
    @NotNull
    private static Cmd push(@NotNull final CommandContext context, @NotNull final View view)
            throws CommandException {
        return switch (context) {
            case CommandContext.InteractiveInvocation interactive -> {
                interactive.stack().push(view);
                yield Cmd.none();
            }
            case CommandContext.ProcessInvocation process ->
                    throw new CommandException("this command needs an interactive session");
        };
    }

    /**
     * Builds the help overlay from the registry's help model.
     *
     * @param registry the registry; must not be {@code null}
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Line> helpLines(@NotNull final CommandRegistry registry) {
        final Palette palette = new Palette(AetherContext.current().theme());
        final HelpText help = HelpRenderer.standard().renderOverview(registry.commands());
        final List<Line> lines = new ArrayList<>();
        lines.add(Line.of("Aether Assistant is a scripted demo of an agent-style terminal app.", palette.muted()));
        lines.add(Line.EMPTY);
        for (final HelpText.Line helpLine : help.lines()) {
            final List<Span> spans = new ArrayList<>();
            for (final HelpText.Span span : helpLine.spans()) {
                spans.add(new Span(span.text(), roleStyle(span.role(), palette)));
            }
            lines.add(new Line(spans));
        }
        lines.add(Line.EMPTY);
        lines.add(Line.of("Type / in the prompt to see matching commands, tab to complete.", palette.muted()));
        return lines;
    }

    /**
     * Returns the style of a help text role.
     *
     * @param role    the role; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @return the style; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static Style roleStyle(@NotNull final HelpText.Role role, @NotNull final Palette palette) {
        return switch (role) {
            case TEXT -> palette.base();
            case HEADING -> palette.base().withBold(true);
            case COMMAND -> palette.highlight().withBold(true);
            case OPTION -> palette.accent();
            case ARGUMENT -> palette.muted().withItalic(true);
        };
    }
}
