package de.splatgames.aether.tui.examples.assistant.views;

import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CommandSpec;
import de.splatgames.aether.tui.command.HelpRenderer;
import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.assistant.agent.AgentRunner;
import de.splatgames.aether.tui.examples.assistant.agent.PermissionRequest;
import de.splatgames.aether.tui.examples.assistant.agent.ScriptedAgent;
import de.splatgames.aether.tui.examples.assistant.commands.SlashCommands;
import de.splatgames.aether.tui.examples.assistant.session.PermissionMode;
import de.splatgames.aether.tui.examples.assistant.session.Session;
import de.splatgames.aether.tui.examples.assistant.session.Setting;
import de.splatgames.aether.tui.examples.assistant.tools.Toolbox;
import de.splatgames.aether.tui.examples.assistant.transcript.Entry;
import de.splatgames.aether.tui.examples.assistant.ui.Elapsed;
import de.splatgames.aether.tui.examples.assistant.ui.Line;
import de.splatgames.aether.tui.examples.assistant.ui.Palette;
import de.splatgames.aether.tui.examples.assistant.ui.Span;
import de.splatgames.aether.tui.examples.assistant.ui.TranscriptLayout;
import de.splatgames.aether.tui.examples.assistant.ui.TranscriptPainter;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.Spinner;
import de.splatgames.aether.tui.widgets.TextInput;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * The conversation screen: the transcript, the status line, the prompt and the footer.
 *
 * <h2>Layout, Top to Bottom</h2>
 * <ul>
 *   <li>the <b>transcript</b>, starting with the welcome banner and its animated mascot; once it
 *       is taller than the space it has, the newest lines stay in view and the mouse wheel, Page Up
 *       and Page Down scroll back.
 *       Lines that arrive while scrolled back do not move the view. When the prompt an answer belongs
 *       to has scrolled out at the top, it stays pinned there;</li>
 *   <li>the <b>status line</b> while the assistant works: a spinner, the run's verb with a highlight
 *       sweeping across it, the elapsed time, the output tokens of the run, whether the assistant is
 *       thinking, and the hint to interrupt - with a tip below it;</li>
 *   <li>the <b>prompt</b>, a {@link de.splatgames.aether.tui.widgets.TextInput} behind {@code ❯} between two
 *       rules across the whole width;</li>
 *   <li>the <b>command suggestions</b> while the prompt starts with {@code /};</li>
 *   <li>the <b>footer</b>: the permission mode with the hint to cycle it, or {@code ? for shortcuts} in
 *       the default mode, and the context left on the right once it runs low.</li>
 * </ul>
 *
 * <h2>Keys</h2>
 * <ul>
 *   <li>Enter submits: a line starting with {@code /} runs a slash command, anything else is a prompt
 *       for the assistant;</li>
 *   <li>Tab completes a slash command, Up and Down choose a suggestion or walk the prompt history;</li>
 *   <li>Shift+Tab cycles the permission mode;</li>
 *   <li>Esc interrupts the assistant, or clears the prompt while it is idle;</li>
 *   <li>Ctrl+C clears the prompt, and pressed again on an empty prompt within two seconds quits;</li>
 *   <li>{@code ?} on an empty prompt shows the shortcuts;</li>
 *   <li>Page Up and Page Down scroll the transcript by half a screen, Shift+Up and Shift+Down by a
 *       line; every other key edits the prompt.</li>
 * </ul>
 *
 * <h2>Mouse</h2>
 * <p>While {@link Setting#MOUSE_SCROLL} is on, the screen asks the stack for button and wheel reports,
 * so the wheel scrolls the transcript by three lines. Without them, most terminals turn the wheel into
 * Up and Down on the alternate screen, which would walk the prompt history instead. Text selection
 * then needs the terminal's modifier, usually Shift while dragging; turning the setting off leaves
 * the mouse to the terminal again.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Confined to the event loop thread, like every view, and so are the session and the runner it
 * drives.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class MainView implements View {

    /** How long a first Ctrl+C on an empty prompt waits for a second one. */
    @NotNull
    private static final Duration EXIT_WINDOW = Duration.ofSeconds(2);

    /** The frames of the status line spinner. */
    @NotNull
    private static final Spinner.Frames STAR = new Spinner.Frames(
            List.of("·", "✢", "✳", "✶", "✻", "✽", "✻", "✶", "✳", "✢"), Duration.ofMillis(120));

    /** The most command suggestions shown at once. */
    private static final int MAX_SUGGESTIONS = 6;

    /** The context left, in percent, from which on the footer shows it. */
    private static final int LOW_CONTEXT_PERCENT = 20;

    /** The time between two frames of the mascot. */
    @NotNull
    private static final Duration MASCOT_INTERVAL = Duration.ofMillis(250);

    /** How many lines one step of the mouse wheel scrolls. */
    private static final int WHEEL_LINES = 3;

    /** The most lines of a prompt pinned at the top of the transcript. */
    private static final int MAX_PINNED_LINES = 2;

    /** How long a thinking step lasts before the status line says the assistant is still thinking. */
    @NotNull
    private static final Duration STILL_THINKING = Duration.ofMillis(1_500);

    /** How many milliseconds the highlight on the status line's verb takes to move one character. */
    private static final long SHIMMER_STEP_MILLIS = 90;

    /** How many characters the highlight travels beyond each end of the verb before it returns. */
    private static final int SHIMMER_PADDING = 4;

    /** The tips shown below the status line, one per run. */
    @NotNull
    @Unmodifiable
    private static final List<String> TIPS = List.of(
            "Press shift+tab to switch to plan mode, then ask again",
            "Use /model small for faster answers",
            "Type / to see every command, tab completes it",
            "Press esc to interrupt, then say what to do differently",
            "Scroll with the mouse wheel, page up and page down",
            "Use /compact to free context without losing the thread",
            "Ask to \"fix the gradient bug\" to see a diff and a permission prompt",
            "Hold shift while dragging to select text");

    /** The session this screen shows and changes. */
    @NotNull
    private final Session session;

    /** The slash commands. */
    @NotNull
    private final CommandRegistry registry;

    /** The clock the exit window and the elapsed time are measured with. */
    @NotNull
    private final InstantSource clock;

    /** The runner that plays the assistant's answers. */
    @NotNull
    private final AgentRunner runner;

    /** The prompt input. */
    @NotNull
    private final TextInput input = new TextInput();

    /** The spinner of the status line. */
    @NotNull
    private final Spinner spinner = new Spinner(STAR);

    /** The context of the current stay; {@code null} while not on the stack. */
    @Nullable
    private ViewContext context;

    /** How many transcript lines are scrolled back from the newest. */
    private int scrollBack;

    /** The number of transcript rows visible in the last frame. */
    private int transcriptRows = 1;

    /** The number of transcript lines in the last frame, to keep a scrolled-back view in place. */
    private int paintedLines;

    /** The transcript width of the last frame; a new width re-wraps every line. */
    private int paintedWidth;

    /** The number of transcript rows in the last frame, to keep a scrolled-back view in place. */
    private int paintedRows;

    /** The furthest the transcript could be scrolled back in the last frame. */
    private int maxScrollBack;

    /** The source of the tip shown with each run. */
    @NotNull
    private final RandomGenerator random = RandomGenerator.getDefault();

    /** The tip below the status line of the current run. */
    @NotNull
    private String tip = TIPS.getFirst();

    /** The position in the prompt history while walking it, or -1 while editing a new line. */
    private int historyIndex = -1;

    /** The selected command suggestion. */
    private int suggestion;

    /** The frame of the mascot in the welcome banner. */
    private long mascotFrame;

    /** The current chain of mascot ticks; ticks of an older chain are dropped. */
    private long mascotChain;

    /** When Ctrl+C was pressed on an empty prompt; {@code null} if not armed. */
    @Nullable
    private Instant exitArmedAt;

    /**
     * Creates the screen.
     *
     * <p>The screen creates the runner that plays the assistant's answers and the registry of slash
     * commands, which act on that runner and the session.</p>
     *
     * @param session the session to show and change; must not be {@code null}
     * @param toolbox the tools the assistant uses; must not be {@code null}
     * @param clock   the clock for timeouts and elapsed times; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    public MainView(@NotNull final Session session, @NotNull final Toolbox toolbox,
                    @NotNull final InstantSource clock) {
        this.session = Objects.requireNonNull(session, "session");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.runner = new AgentRunner(session, Objects.requireNonNull(toolbox, "toolbox"), new ScriptedAgent(),
                clock, this::askPermission);
        this.registry = SlashCommands.create(session, this.runner, toolbox, clock);
        this.input.setPlaceholder("Try \"explain pom.xml\" or \"fix the gradient bug\"");
        this.input.onSubmit(this::submit);
        this.input.onChange(text -> {
            this.suggestion = 0;
            return Cmd.none();
        });
    }

    /**
     * Remembers the context, focuses the prompt and starts the mascot.
     *
     * @param context the context of this stay; must not be {@code null}
     * @return the focus change and the first mascot tick; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onEnter(@NotNull final ViewContext context) {
        this.context = context;
        this.mascotChain++;
        return Cmd.batch(this.input.onFocusGained(), nextMascotTick());
    }

    /**
     * Asks for wheel reports while {@link Setting#MOUSE_SCROLL} is on.
     *
     * @return {@link MouseMode#BUTTONS} while the setting is on, {@link MouseMode#OFF} otherwise;
     *         never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public MouseMode mouseMode() {
        return this.session.settings().isOn(Setting.MOUSE_SCROLL) ? MouseMode.BUTTONS : MouseMode.OFF;
    }

    /**
     * Pauses the spinner while a dialog or an overlay covers the screen.
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onSuspend() {
        this.spinner.suspend();
        return Cmd.none();
    }

    /**
     * Continues the spinner once the screen is uncovered.
     *
     * @return the command that continues the spinner, if it runs; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onResume() {
        return this.spinner.resume();
    }

    /**
     * Stops the spinner and the mascot when the screen leaves the stack.
     *
     * @return the command that clears a pending suspension; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onExit() {
        this.mascotChain++;
        this.spinner.stop();
        return this.spinner.resume();
    }

    /**
     * Routes a message to the runner, the spinner or the prompt.
     *
     * @param msg the message; must not be {@code null}
     * @return the dispatch result; never {@code null}
     */
    @Override
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        if (msg instanceof MascotTick(final long chain)) {
            if (chain != this.mascotChain) {
                return DispatchResult.consumed();
            }
            this.mascotFrame++;
            return DispatchResult.consumed(nextMascotTick());
        }
        final DispatchResult agent = this.runner.handle(msg);
        if (agent.isConsumed()) {
            return withSpinnerSync(agent);
        }
        final DispatchResult spun = this.spinner.handle(msg);
        if (spun.isConsumed()) {
            return spun;
        }
        if (msg instanceof Msg.Input(final InputEvent event)) {
            return switch (event) {
                case KeyEvent key -> withSpinnerSync(handleKey(key));
                case PasteEvent paste -> this.input.handlePaste(paste);
                case MouseEvent mouse -> handleMouse(mouse);
                default -> DispatchResult.ignored();
            };
        }
        return DispatchResult.ignored();
    }

    /**
     * Adds the command that starts or stops the spinner to follow the runner's state.
     *
     * @param result the result to extend; must not be {@code null}
     * @return the result with the spinner command added; never {@code null}
     */
    @NotNull
    private DispatchResult withSpinnerSync(@NotNull final DispatchResult result) {
        Cmd sync = Cmd.none();
        if (this.runner.isBusy() && !this.spinner.isRunning()) {
            sync = this.spinner.start();
            this.tip = TIPS.get(this.random.nextInt(TIPS.size()));
        } else if (!this.runner.isBusy() && this.spinner.isRunning()) {
            this.spinner.stop();
        }
        return switch (result) {
            case DispatchResult.Consumed consumed -> DispatchResult.consumed(Cmd.batch(consumed.command(), sync));
            case DispatchResult.Ignored ignored -> result;
        };
    }

    /**
     * Handles a key typed on the conversation screen.
     *
     * @param key the key; must not be {@code null}
     * @return the dispatch result; never {@code null}
     */
    @SuppressWarnings("RefactorSwitch")
    @NotNull
    private DispatchResult handleKey(@NotNull final KeyEvent key) {
        final boolean ctrlC = key instanceof KeyEvent.CharKey(final int codePoint, final Modifiers modifiers)
                && codePoint == 'c' && modifiers.control();
        if (!ctrlC) {
            this.exitArmedAt = null;
        }
        if (ctrlC) {
            return DispatchResult.consumed(ctrlC());
        }
        final List<CommandSpec> suggestions = suggestions();
        if (key instanceof KeyEvent.SpecialKey(final KeyEvent.SpecialKeyType type, final Modifiers modifiers)) {
            switch (type) {
                case TAB -> {
                    if (modifiers.shift()) {
                        this.session.cycleMode();
                        return DispatchResult.consumed();
                    }
                    if (!suggestions.isEmpty()) {
                        this.input.setText("/" + suggestions.get(Math.min(this.suggestion,
                                suggestions.size() - 1)).name()
                                + " ");
                    }
                    return DispatchResult.consumed();
                }
                case ESCAPE -> {
                    if (this.runner.isBusy()) {
                        return DispatchResult.consumed(this.runner.interrupt());
                    }
                    this.input.setText("");
                    return DispatchResult.consumed();
                }
                case UP -> {
                    if (modifiers.shift()) {
                        scroll(1);
                        return DispatchResult.consumed();
                    }
                    return DispatchResult.consumed(suggestions.isEmpty() ? historyStep(-1) : suggestionStep(-1,
                            suggestions));
                }
                case DOWN -> {
                    if (modifiers.shift()) {
                        scroll(-1);
                        return DispatchResult.consumed();
                    }
                    return DispatchResult.consumed(suggestions.isEmpty() ? historyStep(1) : suggestionStep(1,
                            suggestions));
                }
                case PAGE_UP -> {
                    scroll(Math.max(1, this.transcriptRows / 2));
                    return DispatchResult.consumed();
                }
                case PAGE_DOWN -> {
                    scroll(-Math.max(1, this.transcriptRows / 2));
                    return DispatchResult.consumed();
                }
                case ENTER -> {
                    if (!suggestions.isEmpty() && !this.input.text().contains(" ")) {
                        final String chosen = "/" + suggestions.get(Math.min(this.suggestion,
                                suggestions.size() - 1)).name();
                        this.input.setText(chosen);
                    }
                    return this.input.handleKey(key);
                }
                default -> {
                    return this.input.handleKey(key);
                }
            }
        }
        if (key instanceof KeyEvent.CharKey(final int codePoint, final Modifiers modifiers)
                && codePoint == '?' && this.input.text().isEmpty()) {
            push(new InfoOverlay("Shortcuts", shortcuts()));
            return DispatchResult.consumed();
        }
        return this.input.handleKey(key);
    }

    /**
     * Schedules the next frame of the mascot in the current chain.
     *
     * @return the tick; never {@code null}
     */
    @NotNull
    private Cmd nextMascotTick() {
        final long chain = this.mascotChain;
        return Cmd.tick(MASCOT_INTERVAL, at -> new MascotTick(chain));
    }

    /**
     * Scrolls the transcript with the mouse wheel.
     *
     * @param mouse the mouse action; must not be {@code null}
     * @return consumed for the vertical wheel, ignored for every other action; never {@code null}
     */
    @NotNull
    private DispatchResult handleMouse(@NotNull final MouseEvent mouse) {
        return switch (mouse.action()) {
            case SCROLL_UP -> {
                scroll(WHEEL_LINES);
                yield DispatchResult.consumed();
            }
            case SCROLL_DOWN -> {
                scroll(-WHEEL_LINES);
                yield DispatchResult.consumed();
            }
            case PRESS, RELEASE, DRAG, MOVE, SCROLL_LEFT, SCROLL_RIGHT -> DispatchResult.ignored();
        };
    }

    /**
     * Scrolls the transcript, within the range of the last frame.
     *
     * @param lines how many lines to scroll back; negative values scroll towards the newest line
     */
    private void scroll(final int lines) {
        this.scrollBack = Math.clamp((long) this.scrollBack + lines, 0, this.maxScrollBack);
    }

    /**
     * Handles Ctrl+C: clears a non-empty prompt, arms the exit on an empty one, and quits when armed.
     *
     * @return {@link Cmd#quit()} on the second press, otherwise {@link Cmd#none()}; never {@code null}
     */
    @NotNull
    private Cmd ctrlC() {
        if (!this.input.text().isEmpty()) {
            this.input.setText("");
            return Cmd.none();
        }
        final Instant now = this.clock.instant();
        final Instant armed = this.exitArmedAt;
        if (armed != null && Duration.between(armed, now).compareTo(EXIT_WINDOW) <= 0) {
            return Cmd.quit();
        }
        this.exitArmedAt = now;
        return Cmd.none();
    }

    /**
     * Moves through the prompt history.
     *
     * @param direction -1 for older, 1 for newer
     * @return {@link Cmd#none()}; never {@code null}
     */
    @NotNull
    private Cmd historyStep(final int direction) {
        final List<String> history = this.session.history();
        if (history.isEmpty() || (this.historyIndex < 0 && direction > 0)) {
            return Cmd.none();
        }
        if (this.historyIndex < 0) {
            this.historyIndex = history.size() - 1;
        } else if (this.historyIndex + direction >= history.size()) {
            this.historyIndex = -1;
            this.input.setText("");
            return Cmd.none();
        } else {
            this.historyIndex = Math.max(0, this.historyIndex + direction);
        }
        this.input.setText(history.get(this.historyIndex));
        return Cmd.none();
    }

    /**
     * Moves the selected command suggestion.
     *
     * @param direction   -1 for up, 1 for down
     * @param suggestions the current suggestions; must not be empty; must not be {@code null}
     * @return {@link Cmd#none()}; never {@code null}
     */
    @NotNull
    private Cmd suggestionStep(final int direction, @NotNull final List<CommandSpec> suggestions) {
        this.suggestion = Math.floorMod(this.suggestion + direction, suggestions.size());
        return Cmd.none();
    }

    /**
     * Returns the commands matching the prompt while it is a command name being typed.
     *
     * @return the matching commands, at most {@value #MAX_SUGGESTIONS}; empty unless the prompt is
     *         {@code /} followed by a partial name without a space; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private List<CommandSpec> suggestions() {
        final String text = this.input.text();
        if (!text.startsWith("/") || text.contains(" ") || !this.session.settings().isOn(Setting.COMMAND_SUGGESTIONS)) {
            return List.of();
        }
        final String prefix = text.substring(1).toLowerCase(Locale.ROOT);
        return this.registry.commands().stream()
                .filter(spec -> spec.names().stream().anyMatch(name -> name.startsWith(prefix)))
                .limit(MAX_SUGGESTIONS)
                .toList();
    }

    /**
     * Handles a submitted line.
     *
     * @param raw the line as typed; must not be {@code null}
     * @return the command the line produces; never {@code null}
     */
    @NotNull
    private Cmd submit(@NotNull final String raw) {
        final String line = raw.strip();
        if (line.isEmpty()) {
            return Cmd.none();
        }
        this.input.setText("");
        this.scrollBack = 0;
        this.historyIndex = -1;
        this.session.remember(line);
        this.session.append(new Entry.UserPrompt(line));
        if (line.startsWith("/")) {
            this.session.countCommand();
            try {
                return this.registry.execute(line.substring(1), Objects.requireNonNull(this.context,
                        "context").stack());
            } catch (final CommandException e) {
                this.session.append(new Entry.Notice("Error: " + e.getMessage(), Entry.Notice.Kind.ERROR));
                if (!e.path().isEmpty()) {
                    this.session.append(new Entry.Notice(
                            HelpRenderer.standard().renderCommand(e.path()).lines().getFirst().text().strip(),
                            Entry.Notice.Kind.INFO));
                }
                return Cmd.none();
            }
        }
        this.session.countPrompt();
        return this.runner.start(line);
    }

    /**
     * Pushes a dialog asking for a tool call's permission.
     *
     * @param request the call waiting; must not be {@code null}
     * @return {@link Cmd#none()}; never {@code null}
     */
    @NotNull
    private Cmd askPermission(@NotNull final PermissionRequest request) {
        push(new PermissionDialog(request, this.runner));
        return Cmd.none();
    }

    /**
     * Pushes a view onto the stack this screen is on.
     *
     * @param view the view; must not be {@code null}
     */
    private void push(@NotNull final View view) {
        final ViewContext current = this.context;
        if (current != null && current.isOnStack()) {
            current.stack().push(view);
        }
    }

    /**
     * Draws the whole conversation screen.
     *
     * @param screen the full-screen buffer; must not be {@code null}
     */
    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        final Theme theme = AetherContext.current().theme();
        final Palette palette = new Palette(theme);
        final int width = screen.width();
        final int height = screen.height();
        if (width < 10 || height < 8) {
            Line.of("Terminal too small", palette.error()).draw(screen, 0, 0, width);
            screen.hideCursor();
            return;
        }
        final List<CommandSpec> suggestions = suggestions();
        final int suggestionRows = suggestions.size();
        final int footerRow = height - 1;
        final int suggestionTop = footerRow - suggestionRows;
        final int promptTop = suggestionTop - 3;
        final boolean busy = this.runner.isBusy();
        final int statusRow = promptTop - 3;
        this.transcriptRows = Math.max(1, busy ? statusRow - 1 : promptTop - 1);

        drawTranscript(screen, palette, width);
        if (busy) {
            drawStatus(screen, palette, statusRow, width);
        }
        final Line rule = Line.of("─".repeat(width), palette.muted());
        rule.draw(screen, 0, promptTop, width);
        Line.of("❯ ", palette.base()).draw(screen, 0, promptTop + 1, 2);
        this.input.render(screen, new Region(2, promptTop + 1, Math.max(0, width - 3), 1), theme);
        rule.draw(screen, 0, promptTop + 2, width);
        drawSuggestions(screen, palette, suggestions, suggestionTop, width);
        drawFooter(screen, palette, footerRow, width);
    }

    /**
     * Draws the visible part of the transcript, and pins the prompt of the visible answer at the top
     * once that prompt has scrolled out.
     *
     * <p>While scrolled back, the view is kept on the same lines when lines are added or removed below
     * or the transcript area changes its height; only a new width, which re-wraps every line, lets it
     * move.</p>
     *
     * @param screen  the buffer; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @param width   the screen width
     */
    private void drawTranscript(@NotNull final ScreenBuffer screen, @NotNull final Palette palette, final int width) {
        final int textWidth = width - 2;
        final TranscriptLayout layout = new TranscriptPainter(palette, this.session.settings(), this.mascotFrame)
                .paint(this.session.entries(), textWidth);
        final List<Line> lines = layout.lines();
        if (this.scrollBack > 0 && textWidth == this.paintedWidth) {
            this.scrollBack += (lines.size() - this.paintedLines) - (this.transcriptRows - this.paintedRows);
        }
        this.paintedLines = lines.size();
        this.paintedWidth = textWidth;
        this.paintedRows = this.transcriptRows;
        this.maxScrollBack = Math.max(0, lines.size() - this.transcriptRows);
        this.scrollBack = Math.clamp(this.scrollBack, 0, this.maxScrollBack);
        final int first = Math.max(0, lines.size() - this.transcriptRows - this.scrollBack);
        for (int row = 0; row < this.transcriptRows && first + row < lines.size(); row++) {
            lines.get(first + row).draw(screen, 1, row, textWidth);
        }
        final int pinnable = Math.min(MAX_PINNED_LINES, this.transcriptRows - 1);
        layout.promptAbove(first).ifPresent(prompt -> {
            for (int row = 0; row < Math.min(prompt.height(), pinnable); row++) {
                lines.get(prompt.first() + row).draw(screen, 1, row, textWidth);
            }
        });
        if (this.scrollBack > 0) {
            final String hint = " ↓ " + this.scrollBack + " more lines ";
            Line.of(hint, palette.muted().withReverse(true))
                    .draw(screen, Math.max(0, width - TextWidth.of(hint) - 1), this.transcriptRows - 1, width);
        }
    }

    /**
     * Draws the status line and the tip below it while the assistant works.
     *
     * <p>The status line reads like {@code ✽ Frolicking… (12s · ↓ 340 tokens · esc to interrupt)}:
     * the spinner, the run's verb with a lighter highlight sweeping across it, the elapsed time, the
     * tokens streamed in this run once there are any, {@code thinking} or, after
     * {@link #STILL_THINKING}, {@code still thinking} during a thinking step, and the hint to
     * interrupt.</p>
     *
     * @param screen  the buffer; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @param row     the row of the status line; the tip goes in the row below
     * @param width   the screen width
     */
    private void drawStatus(@NotNull final ScreenBuffer screen, @NotNull final Palette palette, final int row,
                            final int width) {
        this.spinner.setStyle(palette.highlight());
        this.spinner.render(screen, new Region(1, row, STAR.width(), 1), AetherContext.current().theme());
        final List<Span> spans = new ArrayList<>();
        spans.add(new Span(" ", palette.base()));
        spans.addAll(shimmer(this.runner.verb().present() + "…", palette));
        final StringBuilder details = new StringBuilder(" (")
                .append(Elapsed.format(this.runner.elapsed().orElse(Duration.ZERO)));
        final long tokens = this.runner.turnOutputTokens();
        if (tokens > 0) {
            details.append(" · ↓ ").append(formatTokens(tokens)).append(" tokens");
        }
        final Optional<Duration> thinking = this.runner.thinking();
        if (thinking.isPresent()) {
            details.append(thinking.get().compareTo(STILL_THINKING) >= 0 ? " · still thinking" : " · thinking");
        }
        spans.add(new Span(details.append(" · esc to interrupt)").toString(), palette.muted()));
        new Line(spans).draw(screen, 1 + STAR.width(), row, width - 2 - STAR.width());
        if (this.session.settings().isOn(Setting.SHOW_TIPS)) {
            Line.of("  ⎿  Tip: " + this.tip, palette.muted()).draw(screen, 1, row + 1, width - 2);
        }
    }

    /**
     * Styles a text with a lighter highlight that sweeps across it over time.
     *
     * <p>The character under the highlight is drawn in {@link Palette#SHIMMER}, its neighbors halfway
     * between that and {@link Palette#HIGHLIGHT}, and the rest in the highlight. The highlight moves one
     * character every {@link #SHIMMER_STEP_MILLIS} milliseconds and pauses beyond both ends; the spinner's
     * frames redraw the screen often enough for it to move smoothly. With
     * {@link Setting#REDUCE_MOTION} the whole text is drawn in the highlight.</p>
     *
     * @param text    the text; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @return one span per character; never {@code null}
     */
    @NotNull
    private List<Span> shimmer(@NotNull final String text, @NotNull final Palette palette) {
        if (this.session.settings().isOn(Setting.REDUCE_MOTION)) {
            return List.of(new Span(text, palette.highlight()));
        }
        final int[] codePoints = text.codePoints().toArray();
        final long cycle = codePoints.length + 2L * SHIMMER_PADDING;
        final long position = Math.floorMod(this.clock.millis() / SHIMMER_STEP_MILLIS, cycle) - SHIMMER_PADDING;
        final Style near = palette.base().withForeground(Color.lerp(Palette.HIGHLIGHT, Palette.SHIMMER, 0.5));
        final List<Span> spans = new ArrayList<>(codePoints.length);
        for (int i = 0; i < codePoints.length; i++) {
            final long distance = Math.abs(i - position);
            final Style style = distance == 0 ? palette.base().withForeground(Palette.SHIMMER)
                    : distance == 1 ? near : palette.highlight();
            spans.add(new Span(Character.toString(codePoints[i]), style));
        }
        return spans;
    }

    /**
     * Draws the command suggestions below the prompt.
     *
     * @param screen      the buffer; must not be {@code null}
     * @param palette     the styles; must not be {@code null}
     * @param suggestions the matching commands; must not be {@code null}
     * @param top         the first row
     * @param width       the screen width
     */
    private void drawSuggestions(@NotNull final ScreenBuffer screen, @NotNull final Palette palette,
                                 @NotNull final List<CommandSpec> suggestions, final int top, final int width) {
        for (int i = 0; i < suggestions.size(); i++) {
            final CommandSpec spec = suggestions.get(i);
            final boolean selected = i == Math.min(this.suggestion, suggestions.size() - 1);
            final String name = String.format("  /%-14s", spec.name());
            new Line(List.of(new Span(name, selected ? palette.highlight().withBold(true) : palette.base()),
                    new Span(spec.description(), selected ? palette.highlight() : palette.muted())))
                    .draw(screen, 1, top + i, width - 2);
        }
    }

    /**
     * Draws the footer below the prompt.
     *
     * <p>The left side shows, in this order of precedence, the hint to press Ctrl+C again, the hint
     * to complete a slash command, the permission mode as in {@code ⏵⏵ accept edits on (shift+tab to
     * cycle)}, or {@code ? for shortcuts} in the default mode. The right side shows the context left
     * once it is at or below {@link #LOW_CONTEXT_PERCENT}.</p>
     *
     * @param screen  the buffer; must not be {@code null}
     * @param palette the styles; must not be {@code null}
     * @param row     the row
     * @param width   the screen width
     */
    private void drawFooter(@NotNull final ScreenBuffer screen, @NotNull final Palette palette, final int row,
                            final int width) {
        final Instant armed = this.exitArmedAt;
        final boolean exitHint = armed != null
                && Duration.between(armed, this.clock.instant()).compareTo(EXIT_WINDOW) <= 0;
        final PermissionMode mode = this.session.mode();
        final Line left;
        if (exitHint) {
            left = Line.of("Press Ctrl-C again to exit", palette.muted());
        } else if (this.input.text().startsWith("/")) {
            left = Line.of("tab to complete · enter to run", palette.muted());
        } else if (mode == PermissionMode.DEFAULT) {
            left = Line.of("? for shortcuts", palette.muted());
        } else {
            final Style modeStyle = palette.base().withForeground(mode == PermissionMode.PLAN
                    ? Palette.PLAN_MODE : Palette.ACCEPT_EDITS);
            left = Line.of(mode.label(), modeStyle).plus(new Span(" (shift+tab to cycle)", palette.muted()));
        }
        left.draw(screen, 2, row, width - 3);
        final int contextLeft = this.session.contextLeftPercent();
        if (contextLeft <= LOW_CONTEXT_PERCENT) {
            final Line right = Line.of("Context left until auto-compact: " + contextLeft + "%", palette.muted());
            final int column = width - right.width() - 1;
            if (column > left.width() + 4) {
                right.draw(screen, column, row, right.width());
            }
        }
    }

    /**
     * Returns the lines of the shortcut overlay.
     *
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private List<Line> shortcuts() {
        final Palette palette = new Palette(AetherContext.current().theme());
        final String[][] rows = {
                {"/", "slash commands"},
                {"shift + tab", "cycle permission mode"},
                {"esc", "interrupt the assistant · clear the prompt"},
                {"ctrl + c", "clear the prompt · twice to exit"},
                {"↑ / ↓", "prompt history · choose a suggestion"},
                {"page up / down", "scroll the conversation"},
                {"mouse wheel", "scroll the conversation"},
                {"shift + ↑ / ↓", "scroll by a line"},
                {"shift + drag", "select text"},
                {"tab", "complete a slash command"},
        };
        return Arrays.stream(rows)
                .map(row -> new Line(List.of(new Span(String.format("%-16s", row[0]), palette.highlight()),
                        new Span(row[1], palette.base()))))
                .toList();
    }

    /**
     * Formats a token count compactly, such as {@code 1.2k}.
     *
     * @param tokens the count; zero or positive
     * @return the formatted count; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static String formatTokens(final long tokens) {
        return tokens < 1_000 ? Long.toString(tokens) : String.format(Locale.ROOT, "%.1fk", tokens / 1_000.0);
    }

    /**
     * Advances the mascot by one frame.
     *
     * <p>Every stay on the stack starts a new chain, and leaving the stack ends it, so a tick that is
     * still pending from an earlier chain changes nothing.</p>
     *
     * @param chain the chain the tick belongs to
     */
    private record MascotTick(long chain) implements Msg {
    }
}
