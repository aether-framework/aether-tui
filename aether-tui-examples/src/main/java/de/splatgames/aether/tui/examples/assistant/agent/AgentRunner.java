package de.splatgames.aether.tui.examples.assistant.agent;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.assistant.session.PermissionMode;
import de.splatgames.aether.tui.examples.assistant.session.Session;
import de.splatgames.aether.tui.examples.assistant.session.Setting;
import de.splatgames.aether.tui.examples.assistant.session.Usage;
import de.splatgames.aether.tui.examples.assistant.tools.Tool;
import de.splatgames.aether.tui.examples.assistant.tools.ToolRequest;
import de.splatgames.aether.tui.examples.assistant.tools.ToolResult;
import de.splatgames.aether.tui.examples.assistant.tools.Toolbox;
import de.splatgames.aether.tui.examples.assistant.transcript.Entry;
import de.splatgames.aether.tui.examples.assistant.transcript.ToolState;
import de.splatgames.aether.tui.view.DispatchResult;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Plays a scripted answer into the session, one step at a time.
 *
 * <p>The runner turns the {@link Step steps} of {@link ScriptedAgent} into what the user sees: the
 * status line shows the run's {@link Verb}, answers stream into the transcript a few characters per
 * tick, tool calls appear with their state and output, and calls that may change something stop for a
 * permission dialog. The runner owns no thread and no timer; every wait is a command handed back to
 * the event loop, and the loop delivers the result as an {@link AgentMsg}.</p>
 *
 * <h2>Runs</h2>
 * <p>Every {@link #start(String)} and every {@link #interrupt()} begins a new run. Messages and
 * permission answers carry the run they belong to, and anything that belongs to an earlier run is
 * consumed without effect. This is how an interruption cancels a pending tick, a tool still running
 * on a background thread, or a permission dialog that is answered late - none of them can be
 * canceled directly.</p>
 *
 * <p>A run that plays its last step ends with an {@link Entry.TurnSummary}; an interrupted or rejected
 * run does not.</p>
 *
 * <h2>Permission Rules</h2>
 * <ul>
 *   <li>read-only tools run without asking in every mode;</li>
 *   <li>in plan mode every other tool is skipped and marked as rejected;</li>
 *   <li>in accept-edits mode edits run without asking;</li>
 *   <li>a tool the user allowed with "don't ask again" runs without asking;</li>
 *   <li>everything else asks through the {@link PermissionPrompt}.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A runner is confined to the event loop thread, like the session it writes to.
 * Only the tool work itself runs on a background thread, and it never touches the runner.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class AgentRunner {

    /** The delay between two streaming ticks. */
    @NotNull
    private static final Duration STREAM_INTERVAL = Duration.ofMillis(30);

    /** The source of each run's verb. */
    @NotNull
    private final RandomGenerator random = RandomGenerator.getDefault();

    /** The session the answer is played into. */
    @NotNull
    private final Session session;

    /** The tools calls are looked up in. */
    @NotNull
    private final Toolbox toolbox;

    /** The script that turns prompts into steps. */
    @NotNull
    private final ScriptedAgent script;

    /** The clock the elapsed time of a run is measured with. */
    @NotNull
    private final InstantSource clock;

    /** Asks the user when a call needs permission. */
    @NotNull
    private final PermissionPrompt prompt;

    /** The current run number; every start and interruption increments it. */
    private long run;

    /** Whether a run is in progress. */
    private boolean busy;

    /** The steps of the current run. */
    @NotNull
    private List<Step> steps = List.of();

    /** The index of the next step to play. */
    private int nextStep;

    /** When the current run started; {@code null} while idle. */
    @Nullable
    private Instant startedAt;

    /** The verb of the current run, or of the last one while idle. */
    @NotNull
    private Verb verb = Verb.ALL.getFirst();

    /** When the current thinking step started; {@code null} while the run does something else. */
    @Nullable
    private Instant thinkingSince;

    /** The session's output tokens when the current run started. */
    private long outputTokensAtStart;

    /** The transcript index of the answer being streamed, or -1. */
    private int streamEntry = -1;

    /** The full text of the answer being streamed. */
    @NotNull
    private String streamText = "";

    /** How many characters of {@link #streamText} are visible. */
    private int revealed;

    /** The transcript index of the tool call in progress, or -1. */
    private int toolEntry = -1;

    /** The tool call in progress; {@code null} when there is none. */
    @Nullable
    private ToolCallInProgress toolCall;

    /** The result of the last finished tool call, for {@link Step.Summarize}. */
    @NotNull
    private ToolResult lastResult = ToolResult.failure("no tool has run");

    /**
     * Creates a runner.
     *
     * @param session the session to play answers into; must not be {@code null}
     * @param toolbox the tools calls are looked up in; must not be {@code null}
     * @param script  the script that turns prompts into steps; must not be {@code null}
     * @param clock   the clock elapsed time is measured with; must not be {@code null}
     * @param prompt  asks the user when a call needs permission; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    public AgentRunner(@NotNull final Session session, @NotNull final Toolbox toolbox,
                       @NotNull final ScriptedAgent script, @NotNull final InstantSource clock,
                       @NotNull final PermissionPrompt prompt) {
        this.session = Objects.requireNonNull(session, "session");
        this.toolbox = Objects.requireNonNull(toolbox, "toolbox");
        this.script = Objects.requireNonNull(script, "script");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.prompt = Objects.requireNonNull(prompt, "prompt");
    }

    /**
     * Returns whether an answer is being played.
     *
     * @return {@code true} from {@link #start(String)} until the last step or an interruption
     */
    @Contract(pure = true)
    public boolean isBusy() {
        return this.busy;
    }

    /**
     * Returns the verb of the current run, for the status line.
     *
     * @return the verb picked when the run started, or of the last run while idle; never
     *         {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Verb verb() {
        return this.verb;
    }

    /**
     * Returns how long the assistant has been thinking in the current step.
     *
     * @return the time since the thinking step started, or empty while the run streams, runs a tool,
     *         waits for permission or is idle; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Duration> thinking() {
        final Instant since = this.thinkingSince;
        return since == null || !this.busy ? Optional.empty() : Optional.of(Duration.between(since,
                this.clock.instant()));
    }

    /**
     * Returns the output tokens of the current run.
     *
     * @return the tokens streamed since the run started, or of the last run while idle
     */
    @Contract(pure = true)
    public long turnOutputTokens() {
        return Math.max(0, this.session.usage().outputTokens() - this.outputTokensAtStart);
    }

    /**
     * Returns how long the current run has been going.
     *
     * @return the elapsed time, or empty while idle; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Duration> elapsed() {
        final Instant start = this.startedAt;
        return start == null || !this.busy ? Optional.empty() : Optional.of(Duration.between(start,
                this.clock.instant()));
    }

    /**
     * Starts answering a prompt.
     *
     * <p>Records the prompt's tokens, plans the steps for the current permission mode and plays the
     * first of them. Starting while a run is in progress interrupts it first.</p>
     *
     * @param text the submitted prompt; must not be {@code null}
     * @return the command the first step needs; never {@code null}
     * @throws NullPointerException if {@code text} is {@code null}
     */
    @NotNull
    public Cmd start(@NotNull final String text) {
        Objects.requireNonNull(text, "text");
        final Cmd interrupted = this.busy ? interrupt() : Cmd.none();
        this.run++;
        this.busy = true;
        this.startedAt = this.clock.instant();
        this.verb = Verb.pick(this.random);
        this.outputTokensAtStart = this.session.usage().outputTokens();
        this.steps = this.script.plan(text, this.session.mode());
        this.nextStep = 0;
        this.session.addInputTokens(Usage.estimate(text) + 1_200L);
        return Cmd.batch(interrupted, advance());
    }

    /**
     * Stops the current run.
     *
     * <p>A streaming answer keeps the text shown so far, a tool call that waits or runs is marked as
     * rejected, and the transcript records the interruption. Ticks, tool results and permission answers
     * of the stopped run are ignored when they arrive. Does nothing while idle.</p>
     *
     * @return {@link Cmd#none()}; never {@code null}
     */
    @NotNull
    public Cmd interrupt() {
        if (!this.busy) {
            return Cmd.none();
        }
        this.run++;
        if (this.streamEntry >= 0) {
            this.session.replace(this.streamEntry, new Entry.AssistantText(this.streamText.substring(0, this.revealed),
                    false));
        }
        final ToolCallInProgress call = this.toolCall;
        if (call != null) {
            this.session.replace(this.toolEntry, call.entry().finished(ToolState.REJECTED, "Interrupted", List.of()));
        }
        this.session.append(new Entry.Notice("Interrupted by user", Entry.Notice.Kind.ERROR));
        finish();
        return Cmd.none();
    }

    /**
     * Handles a message addressed to the runner.
     *
     * <p>Consumes every {@link AgentMsg}; one of an earlier run changes nothing. Every other message is
     * ignored.</p>
     *
     * @param msg the message; must not be {@code null}
     * @return consumed with the command the next step needs, or ignored; never {@code null}
     */
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        if (!(msg instanceof final AgentMsg agentMsg)) {
            return DispatchResult.ignored();
        }
        if (agentMsg.run() != this.run || !this.busy) {
            return DispatchResult.consumed();
        }
        return DispatchResult.consumed(switch (agentMsg) {
            case AgentMsg.StreamTick tick -> stream();
            case AgentMsg.ThinkingDone done -> advance();
            case AgentMsg.ToolDone done -> toolFinished(done.result());
        });
    }

    /**
     * Reports the user's answer to a permission dialog.
     *
     * @param forRun   the run of the {@link PermissionRequest} that was answered
     * @param decision the answer; must not be {@code null}
     * @return the command running the call or the next step needs; {@link Cmd#none()} if the run is
     *         over or no call waits; never {@code null}
     */
    @NotNull
    public Cmd answer(final long forRun, @NotNull final PermissionDecision decision) {
        Objects.requireNonNull(decision, "decision");
        final ToolCallInProgress call = this.toolCall;
        if (forRun != this.run || !this.busy || call == null) {
            return Cmd.none();
        }
        return switch (decision) {
            case ALLOW_ONCE -> execute(call);
            case ALLOW_ALWAYS -> {
                this.session.allowAlways(call.tool().name());
                yield execute(call);
            }
            case DENY -> {
                this.session.replace(this.toolEntry, call.entry().finished(ToolState.REJECTED,
                        "User rejected " + call.tool().name().toLowerCase(Locale.ROOT), List.of()));
                this.session.append(new Entry.Notice("No changes made. Tell me what to do differently.",
                        Entry.Notice.Kind.INFO));
                finish();
                yield Cmd.none();
            }
        };
    }

    /**
     * Plays steps until one has to wait, or finishes the run after the last one.
     *
     * @return the command the waiting step needs; {@link Cmd#none()} when the run finished; never
     *         {@code null}
     */
    @NotNull
    private Cmd advance() {
        this.streamEntry = -1;
        this.toolEntry = -1;
        this.toolCall = null;
        this.thinkingSince = null;
        while (this.nextStep < this.steps.size()) {
            final Step step = this.steps.get(this.nextStep++);
            switch (step) {
                case Step.Think() -> {
                    if (!this.session.settings().isOn(Setting.THINKING)) {
                        continue;
                    }
                    this.thinkingSince = this.clock.instant();
                    final long thisRun = this.run;
                    return Cmd.tick(Duration.ofMillis(this.session.model().thinkingMillis()),
                            at -> new AgentMsg.ThinkingDone(thisRun));
                }
                case Step.Say say -> {
                    return beginStream(say.markdown());
                }
                case Step.Summarize summarize -> {
                    return beginStream(summarize.text().apply(this.lastResult));
                }
                case Step.Todos todos -> {
                    this.session.setTodos(todos.items());
                    this.session.append(new Entry.TodoList(todos.items()));
                }
                case Step.Use use -> {
                    final Optional<Cmd> waiting = beginTool(use.request());
                    if (waiting.isPresent()) {
                        return waiting.get();
                    }
                }
            }
        }
        final Instant now = this.clock.instant();
        final Instant start = Objects.requireNonNullElse(this.startedAt, now);
        this.session.append(new Entry.TurnSummary(this.verb.past(), Duration.between(start, now),
                LocalTime.ofInstant(now, ZoneId.systemDefault())));
        finish();
        return Cmd.none();
    }

    /**
     * Starts streaming an answer into a new transcript block.
     *
     * @param markdown the full answer; must not be {@code null}
     * @return the first streaming tick; never {@code null}
     */
    @NotNull
    private Cmd beginStream(@NotNull final String markdown) {
        this.streamText = markdown;
        this.revealed = 0;
        this.streamEntry = this.session.append(new Entry.AssistantText("", true));
        return nextTick();
    }

    /**
     * Reveals the next characters of the streamed answer.
     *
     * @return the next tick, or the next step's command once the answer is complete; never
     *         {@code null}
     */
    @NotNull
    private Cmd stream() {
        final int before = this.revealed;
        final int pace = this.session.model().charactersPerTick();
        final int perTick = switch (this.session.settings().value(Setting.STREAMING_SPEED)) {
            case "slow" -> Math.max(1, pace / 2);
            case "fast" -> pace * 2;
            default -> pace;
        };
        int end = Math.min(this.streamText.length(), this.revealed + perTick);
        if (end < this.streamText.length() && Character.isHighSurrogate(this.streamText.charAt(end - 1))) {
            end++;
        }
        this.revealed = end;
        this.session.countStreamed(end - before);
        this.session.addOutputTokens(Usage.estimate(this.streamText.substring(before, end)));
        final boolean complete = end == this.streamText.length();
        this.session.replace(this.streamEntry, new Entry.AssistantText(this.streamText.substring(0, end), !complete));
        return complete ? advance() : nextTick();
    }

    /**
     * Returns the next streaming tick of the current run.
     *
     * @return the tick command; never {@code null}
     */
    @NotNull
    private Cmd nextTick() {
        final long thisRun = this.run;
        return Cmd.tick(STREAM_INTERVAL, at -> new AgentMsg.StreamTick(thisRun));
    }

    /**
     * Adds a tool call to the transcript and decides whether it runs, waits or is skipped.
     *
     * @param request the call; must not be {@code null}
     * @return the command of a call that runs or waits for permission, or empty if the call was
     *         skipped and the next step can play at once; never {@code null}
     */
    @NotNull
    private Optional<Cmd> beginTool(@NotNull final ToolRequest request) {
        final Optional<Tool> found = this.toolbox.find(request.tool());
        if (found.isEmpty()) {
            this.session.append(new Entry.ToolCall(request.tool(), request.target(), ToolState.FAILED,
                    "Unknown tool", List.of(), false));
            return Optional.empty();
        }
        final Tool tool = found.get();
        final PermissionMode mode = this.session.mode();
        if (mode == PermissionMode.PLAN && !tool.readOnly()) {
            this.session.append(new Entry.ToolCall(tool.name(), request.target(), ToolState.REJECTED,
                    "Skipped in plan mode", List.of(), tool.edits()));
            return Optional.empty();
        }
        final boolean asks = !tool.readOnly()
                && !(tool.edits() && mode == PermissionMode.ACCEPT_EDITS)
                && !this.session.isAlwaysAllowed(tool.name());
        final Entry.ToolCall entry = new Entry.ToolCall(tool.name(), request.target(),
                asks ? ToolState.AWAITING_PERMISSION : ToolState.RUNNING, "", List.of(), tool.edits());
        this.toolEntry = this.session.append(entry);
        final ToolCallInProgress call = new ToolCallInProgress(tool, request, entry);
        this.toolCall = call;
        if (asks) {
            return Optional.of(this.prompt.ask(new PermissionRequest(this.run, tool.name(), request.target(),
                    request.payload(), tool.edits())));
        }
        return Optional.of(execute(call));
    }

    /**
     * Runs a tool call on a background thread.
     *
     * @param call the call; must not be {@code null}
     * @return the background command; never {@code null}
     */
    @NotNull
    private Cmd execute(@NotNull final ToolCallInProgress call) {
        this.session.replace(this.toolEntry, call.entry().finished(ToolState.RUNNING, "", List.of()));
        final long thisRun = this.run;
        final Tool tool = call.tool();
        this.session.countToolRun(tool.name());
        final ToolRequest request = call.request();
        final Path directory = this.session.workingDirectory();
        return Cmd.run(() -> tool.execute(request, directory),
                result -> new AgentMsg.ToolDone(thisRun, result),
                failure -> new AgentMsg.ToolDone(thisRun, ToolResult.failure(String.valueOf(failure.getMessage()))));
    }

    /**
     * Records a finished tool call and continues with the next step.
     *
     * @param result the result; must not be {@code null}
     * @return the next step's command; never {@code null}
     */
    @NotNull
    private Cmd toolFinished(@NotNull final ToolResult result) {
        final ToolCallInProgress call = this.toolCall;
        if (call != null) {
            this.session.replace(this.toolEntry, call.entry().finished(
                    result.success() ? ToolState.SUCCEEDED : ToolState.FAILED, result.summary(), result.lines()));
            this.session.addInputTokens(Usage.estimate(String.join("\n", result.lines())));
        }
        this.lastResult = result;
        return advance();
    }

    /**
     * Ends the current run and clears its progress.
     */
    private void finish() {
        this.busy = false;
        this.thinkingSince = null;
        this.startedAt = null;
        this.streamEntry = -1;
        this.toolEntry = -1;
        this.toolCall = null;
        this.steps = List.of();
        this.nextStep = 0;
    }

    /**
     * A tool call that waits for permission or runs.
     *
     * @param tool    the tool; never {@code null}
     * @param request the call; never {@code null}
     * @param entry   the transcript block as first added; never {@code null}
     */
    private record ToolCallInProgress(@NotNull Tool tool, @NotNull ToolRequest request, @NotNull Entry.ToolCall entry) {
    }
}
