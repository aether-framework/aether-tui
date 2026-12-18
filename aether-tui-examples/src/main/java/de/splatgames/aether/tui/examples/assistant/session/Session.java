package de.splatgames.aether.tui.examples.assistant.session;

import de.splatgames.aether.tui.examples.assistant.transcript.Entry;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Everything the assistant remembers during one run of the demo.
 *
 * <p>A session holds the transcript, the chosen model and permission mode, the token usage, the
 * todo list, the tools the user allowed for the rest of the session, the prompt history, the
 * {@link Settings} and a few counters for the Stats tab of the settings screen. The
 * views read it on every frame and the agent and the slash commands change it; nothing in it is
 * rendered state, so a resize or a redraw never loses anything.</p>
 *
 * <h2>Transcript Updates</h2>
 * <p>Entries are immutable. A block that changes - an answer that is still streaming, a tool call
 * that finishes - is replaced in place through the index {@link #append(Entry)} returned, so its
 * position in the transcript stays stable.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A session is confined to the event loop thread: views, commands and the agent
 * only touch it from {@code update}, {@code handle} and {@code render}. Tool work that runs on a
 * background thread never sees the session; its result comes back as a message.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Session {

    /** The context window the "context left" figure is measured against, in tokens. */
    private static final long CONTEXT_WINDOW = 200_000;

    /** The most prompts the history keeps. */
    private static final int HISTORY_LIMIT = 100;

    /** The directory the tools read from. */
    @NotNull
    private final Path workingDirectory;

    /** The transcript, oldest block first. */
    @NotNull
    private final List<Entry> entries = new ArrayList<>();

    /** The prompts the user submitted, oldest first. */
    @NotNull
    private final List<String> history = new ArrayList<>();

    /** The tool names the user allowed without asking for the rest of the session. */
    @NotNull
    private final Set<String> alwaysAllowed = new HashSet<>();

    /** The model answers are presented with. */
    @NotNull
    private Model model = Model.MEDIUM;

    /** The permission mode. */
    @NotNull
    private PermissionMode mode = PermissionMode.DEFAULT;

    /** The tokens used so far. */
    @NotNull
    private Usage usage = Usage.NONE;

    /** When the session started. */
    @NotNull
    private final Instant startedAt;

    /** The settings of the session. */
    @NotNull
    private final Settings settings = new Settings();

    /** How many times each tool ran, by tool name. */
    @NotNull
    private final Map<String, Integer> toolRuns = new TreeMap<>();

    /** How many prompts went to the assistant. */
    private int prompts;

    /** How many slash commands ran. */
    private int commands;

    /** How many characters of answers were streamed. */
    private long streamedCharacters;

    /** The current todo list. */
    @NotNull
    private List<TodoItem> todos = List.of();

    /**
     * Creates a session with a welcome banner.
     *
     * @param workingDirectory the directory the tools read from; must not be {@code null}
     * @param startedAt        when the session started; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    public Session(@NotNull final Path workingDirectory, @NotNull final Instant startedAt) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
        this.startedAt = Objects.requireNonNull(startedAt, "startedAt");
        this.entries.add(new Entry.Welcome(workingDirectory, this.model));
    }

    /**
     * Returns the directory the tools read from.
     *
     * @return the absolute working directory; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Path workingDirectory() {
        return this.workingDirectory;
    }

    /**
     * Returns when the session started.
     *
     * @return the start; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Instant startedAt() {
        return this.startedAt;
    }

    /**
     * Returns the settings of the session.
     *
     * @return the settings, which callers may change; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Settings settings() {
        return this.settings;
    }

    /**
     * Counts a prompt that went to the assistant.
     */
    public void countPrompt() {
        this.prompts++;
    }

    /**
     * Counts a slash command that ran.
     */
    public void countCommand() {
        this.commands++;
    }

    /**
     * Counts a run of a tool.
     *
     * @param tool the tool name; must not be {@code null}
     * @throws NullPointerException if {@code tool} is {@code null}
     */
    public void countToolRun(@NotNull final String tool) {
        this.toolRuns.merge(Objects.requireNonNull(tool, "tool"), 1, Integer::sum);
    }

    /**
     * Counts streamed characters of an answer.
     *
     * @param characters the characters; zero or positive
     */
    public void countStreamed(@Range(from = 0, to = Long.MAX_VALUE) final long characters) {
        this.streamedCharacters += Math.max(0, characters);
    }

    /**
     * Returns how many prompts went to the assistant.
     *
     * @return the count; zero or positive
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int promptCount() {
        return this.prompts;
    }

    /**
     * Returns how many slash commands ran.
     *
     * @return the count; zero or positive
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int commandCount() {
        return this.commands;
    }

    /**
     * Returns how many times each tool ran.
     *
     * @return an unmodifiable snapshot by tool name, sorted by name; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public Map<String, Integer> toolRuns() {
        return Collections.unmodifiableMap(new TreeMap<>(this.toolRuns));
    }

    /**
     * Returns how many characters of answers were streamed.
     *
     * @return the count; zero or positive
     */
    @Contract(pure = true)
    @Range(from = 0, to = Long.MAX_VALUE)
    public long streamedCharacters() {
        return this.streamedCharacters;
    }

    /**
     * Returns the transcript.
     *
     * @return an unmodifiable snapshot, oldest block first; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<Entry> entries() {
        return List.copyOf(this.entries);
    }

    /**
     * Appends a block to the transcript.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * int index = session.append(new Entry.AssistantText("", true));
     * session.replace(index, new Entry.AssistantText("Hello", true));
     * }</pre>
     *
     * @param entry the block; must not be {@code null}
     * @return the index of the block, for {@link #replace(int, Entry)}
     * @throws NullPointerException if {@code entry} is {@code null}
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int append(@NotNull final Entry entry) {
        this.entries.add(Objects.requireNonNull(entry, "entry"));
        return this.entries.size() - 1;
    }

    /**
     * Replaces a block of the transcript.
     *
     * <p>An index that is no longer valid - because {@link #clear()} ran in between - is ignored, so
     * a late update of a cleared block does not resurrect it.</p>
     *
     * @param index the index {@link #append(Entry)} returned
     * @param entry the new block; must not be {@code null}
     * @throws NullPointerException if {@code entry} is {@code null}
     */
    public void replace(final int index, @NotNull final Entry entry) {
        Objects.requireNonNull(entry, "entry");
        if (index >= 0 && index < this.entries.size()) {
            this.entries.set(index, entry);
        }
    }

    /**
     * Clears the transcript and the todo list, keeping the welcome banner, the model, the mode, the
     * usage, the history, the allowed tools, the settings and the counters.
     */
    public void clear() {
        this.entries.clear();
        this.entries.add(new Entry.Welcome(this.workingDirectory, this.model));
        this.todos = List.of();
    }

    /**
     * Returns the model answers are presented with.
     *
     * @return the model; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Model model() {
        return this.model;
    }

    /**
     * Changes the model.
     *
     * @param newModel the model; must not be {@code null}
     * @throws NullPointerException if {@code newModel} is {@code null}
     */
    public void setModel(@NotNull final Model newModel) {
        this.model = Objects.requireNonNull(newModel, "newModel");
    }

    /**
     * Returns the permission mode.
     *
     * @return the mode; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public PermissionMode mode() {
        return this.mode;
    }

    /**
     * Switches to the next permission mode, as Shift+Tab does.
     *
     * @return the new mode; never {@code null}
     */
    @NotNull
    public PermissionMode cycleMode() {
        this.mode = this.mode.next();
        return this.mode;
    }

    /**
     * Returns the tokens used so far.
     *
     * @return the usage; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Usage usage() {
        return this.usage;
    }

    /**
     * Records tokens sent to the model.
     *
     * @param tokens the tokens; zero or positive
     */
    public void addInputTokens(@Range(from = 0, to = Long.MAX_VALUE) final long tokens) {
        this.usage = this.usage.plusInput(tokens);
    }

    /**
     * Records tokens the model produced.
     *
     * @param tokens the tokens; zero or positive
     */
    public void addOutputTokens(@Range(from = 0, to = Long.MAX_VALUE) final long tokens) {
        this.usage = this.usage.plusOutput(tokens);
    }

    /**
     * Returns the size of the simulated context window.
     *
     * @return the window in tokens; positive
     */
    @Contract(pure = true)
    public static long contextWindow() {
        return CONTEXT_WINDOW;
    }

    /**
     * Returns how much of the context window is still free.
     *
     * @return the free share in percent, from 0 to 100
     */
    @Contract(pure = true)
    @Range(from = 0, to = 100)
    public int contextLeftPercent() {
        final long used = Math.min(CONTEXT_WINDOW, this.usage.total());
        return (int) (100 - used * 100 / CONTEXT_WINDOW);
    }

    /**
     * Returns the current todo list.
     *
     * @return the todos in order; unmodifiable; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<TodoItem> todos() {
        return this.todos;
    }

    /**
     * Replaces the todo list.
     *
     * @param newTodos the todos in order; must not be {@code null}
     * @throws NullPointerException if {@code newTodos} or an item is {@code null}
     */
    public void setTodos(@NotNull final List<TodoItem> newTodos) {
        this.todos = List.copyOf(newTodos);
    }

    /**
     * Returns whether a tool runs without asking for the rest of the session.
     *
     * @param tool the tool name; must not be {@code null}
     * @return {@code true} if the user chose "don't ask again" for it
     */
    @Contract(pure = true)
    public boolean isAlwaysAllowed(@NotNull final String tool) {
        return this.alwaysAllowed.contains(tool);
    }

    /**
     * Allows a tool without asking for the rest of the session.
     *
     * @param tool the tool name; must not be {@code null}
     * @throws NullPointerException if {@code tool} is {@code null}
     */
    public void allowAlways(@NotNull final String tool) {
        this.alwaysAllowed.add(Objects.requireNonNull(tool, "tool"));
    }

    /**
     * Returns the prompt history.
     *
     * @return the submitted lines, oldest first; unmodifiable snapshot; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<String> history() {
        return List.copyOf(this.history);
    }

    /**
     * Adds a submitted line to the history, dropping the oldest line beyond the limit and ignoring a
     * repeat of the previous line.
     *
     * @param line the submitted line; must not be {@code null}
     * @throws NullPointerException if {@code line} is {@code null}
     */
    public void remember(@NotNull final String line) {
        Objects.requireNonNull(line, "line");
        if (!this.history.isEmpty() && this.history.getLast().equals(line)) {
            return;
        }
        this.history.add(line);
        if (this.history.size() > HISTORY_LIMIT) {
            this.history.removeFirst();
        }
    }
}
