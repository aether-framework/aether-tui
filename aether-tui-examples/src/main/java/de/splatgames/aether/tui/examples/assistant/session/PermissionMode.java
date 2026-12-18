package de.splatgames.aether.tui.examples.assistant.session;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

/**
 * How much the assistant may do without asking.
 *
 * <p>The mode is cycled with Shift+Tab in the prompt and shown in the footer. It decides which tool
 * calls stop for a permission dialog:</p>
 * <ul>
 *   <li>{@link #DEFAULT} - read-only tools run at once, every edit and every shell command asks;</li>
 *   <li>{@link #ACCEPT_EDITS} - edits run without asking, shell commands still ask;</li>
 *   <li>{@link #PLAN} - the assistant only reads and proposes a plan; it never edits or runs
 *       commands.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>An enum; immutable and safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public enum PermissionMode {

    /** Asks before every edit and every shell command. */
    DEFAULT(""),

    /** Applies edits without asking; shell commands still ask. */
    ACCEPT_EDITS("⏵⏵ accept edits on"),

    /** Reads and plans only; nothing is changed or executed. */
    PLAN("⏸ plan mode on");

    /** The footer label of the mode; empty for the default mode, which shows no label. */
    @NotNull
    private final String label;

    /**
     * Creates a mode constant.
     *
     * @param label the footer label; empty for no label
     */
    PermissionMode(@NotNull final String label) {
        this.label = label;
    }

    /**
     * Returns the footer label of this mode.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * PermissionMode.PLAN.label();   // "⏸ plan mode on"
     * }</pre>
     *
     * @return the label; empty for {@link #DEFAULT}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String label() {
        return this.label;
    }

    /**
     * Returns the mode Shift+Tab switches to from this one.
     *
     * <p>The order is {@link #DEFAULT}, {@link #ACCEPT_EDITS}, {@link #PLAN}, then back to
     * {@link #DEFAULT}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * PermissionMode.PLAN.next();   // DEFAULT
     * }</pre>
     *
     * @return the next mode; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public PermissionMode next() {
        return switch (this) {
            case DEFAULT -> ACCEPT_EDITS;
            case ACCEPT_EDITS -> PLAN;
            case PLAN -> DEFAULT;
        };
    }
}
