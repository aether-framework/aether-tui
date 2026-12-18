package de.splatgames.aether.tui.examples.assistant.session;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/**
 * A setting of the assistant, shown and changed on the Config tab of the settings screen.
 *
 * <p>Every setting has a fixed list of choices and a default among them; a switch has the choices
 * {@code true} and {@code false}. {@link Settings} holds the current choice of each one. All of them
 * change what the demo does right away:</p>
 * <ul>
 *   <li>{@link #SHOW_TIPS} - the tip below the status line;</li>
 *   <li>{@link #REDUCE_MOTION} - stops the mascot and the highlight on the status line's verb;</li>
 *   <li>{@link #SHOW_TURN_DURATION} - the line that closes a finished run;</li>
 *   <li>{@link #TIME_FORMAT} - the time in that line;</li>
 *   <li>{@link #VERBOSE_OUTPUT} - how many output lines a tool result shows;</li>
 *   <li>{@link #COMMAND_SUGGESTIONS} - the matching commands below the prompt;</li>
 *   <li>{@link #MOUSE_SCROLL} - whether the screen takes the mouse wheel, or leaves the mouse to the
 *       terminal for selecting text;</li>
 *   <li>{@link #THINKING} - whether answers pause to think;</li>
 *   <li>{@link #STREAMING_SPEED} - how fast answers stream in.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>An enum; immutable and safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public enum Setting {

    /** Whether a tip is shown below the status line. */
    SHOW_TIPS("Show tips", Choices.SWITCH, 0),

    /** Whether the mascot and the status line's verb stay still. */
    REDUCE_MOTION("Reduce motion", Choices.SWITCH, 1),

    /** Whether a finished run closes with how long it took. */
    SHOW_TURN_DURATION("Show turn duration", Choices.SWITCH, 0),

    /** The clock of the turn duration line: 12-hour, 24-hour or the locale's. */
    TIME_FORMAT("Time format", List.of("12h", "24h", "auto"), 0),

    /** Whether tool results show all of their output instead of a preview. */
    VERBOSE_OUTPUT("Verbose output", Choices.SWITCH, 1),

    /** Whether matching commands are listed below the prompt. */
    COMMAND_SUGGESTIONS("Command suggestions", Choices.SWITCH, 0),

    /** Whether the mouse wheel scrolls the conversation. */
    MOUSE_SCROLL("Scroll with the mouse wheel", Choices.SWITCH, 0),

    /** Whether answers begin with a thinking pause. */
    THINKING("Thinking mode", Choices.SWITCH, 0),

    /** How many characters one streaming tick reveals, relative to the model's pace. */
    STREAMING_SPEED("Streaming speed", List.of("slow", "normal", "fast"), 1);

    /** The name shown on the Config tab. */
    @NotNull
    private final String label;

    /**
     * The choices, in the order they are cycled through.
     *
     * <p>An unmodifiable copy made by {@link List#copyOf(java.util.Collection)}, so the enum stays
     * immutable even though Error Prone cannot see that from the declared type.</p>
     */
    @SuppressWarnings("ImmutableEnumChecker")
    @NotNull
    @Unmodifiable
    private final List<String> choices;

    /** The index of the default choice. */
    private final int defaultChoice;

    /**
     * Creates a setting.
     *
     * @param label         the name shown on the Config tab
     * @param choices       the choices in cycling order
     * @param defaultChoice the index of the default choice
     */
    Setting(@NotNull final String label, @NotNull final List<String> choices, final int defaultChoice) {
        this.label = Objects.requireNonNull(label, "label");
        this.choices = List.copyOf(choices);
        this.defaultChoice = Objects.checkIndex(defaultChoice, choices.size());
    }

    /**
     * Returns the name shown on the Config tab.
     *
     * @return the label, such as {@code Show tips}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String label() {
        return this.label;
    }

    /**
     * Returns the choices of this setting.
     *
     * @return the choices in cycling order, at least two; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<String> choices() {
        return this.choices;
    }

    /**
     * Returns the index of the default choice.
     *
     * @return an index into {@link #choices()}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int defaultChoice() {
        return this.defaultChoice;
    }

    /**
     * Returns whether this setting is a switch with the choices {@code true} and {@code false}.
     *
     * @return {@code true} for a switch
     */
    @Contract(pure = true)
    public boolean isSwitch() {
        return this.choices.equals(Choices.SWITCH);
    }

    /**
     * Holds the choices of a switch apart from the enum, whose constants are created before its own
     * static fields.
     */
    private static final class Choices {

        /** The choices of a switch. */
        @NotNull
        @Unmodifiable
        static final List<String> SWITCH = List.of("true", "false");

        /**
         * Prevents instantiation: this class only holds the constant.
         */
        private Choices() {
        }
    }
}
