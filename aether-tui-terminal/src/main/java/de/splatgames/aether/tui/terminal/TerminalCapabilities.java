package de.splatgames.aether.tui.terminal;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * What a terminal is assumed to support, derived without querying the terminal itself.
 *
 * <p>Aether TUI does not read a terminfo database. Capabilities come from the process
 * environment, following the conventions modern terminals and tools agree on. A
 * {@link Terminal} takes this snapshot once, when it is opened, and returns it from
 * {@link Terminal#capabilities()}.</p>
 *
 * <h2>Color Detection Rules</h2>
 * <p>{@link #fromEnvironment(Map)} applies these rules in order; the first match wins:</p>
 * <ol>
 *   <li>{@code NO_COLOR} is present and not empty (whatever its value, even {@code "0"}) -
 *       {@link ColorDepth#NONE};</li>
 *   <li>{@code TERM} equals {@code "dumb"} - {@link ColorDepth#NONE};</li>
 *   <li>{@code COLORTERM} equals {@code "truecolor"} or {@code "24bit"}, ignoring case -
 *       {@link ColorDepth#TRUE_COLOR};</li>
 *   <li>{@code TERM} contains {@code "256color"} - {@link ColorDepth#INDEXED_256};</li>
 *   <li>otherwise, including when {@code TERM} is absent or empty -
 *       {@link ColorDepth#BASIC_16}.</li>
 * </ol>
 * <p>A variable mapped to {@code null} counts as absent. Values are compared as given, without
 * trimming. Whether the output is a terminal at all is not decided here:
 * {@link Terminal#open()} refuses to open anything that is not a terminal.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Instances are immutable and safe to share between threads. {@link #fromEnvironment(Map)}
 * reads the given map once and keeps no reference to it.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * TerminalCapabilities fromProcess = TerminalCapabilities.fromEnvironment(System.getenv());
 * TerminalCapabilities forTest = TerminalCapabilities.fromEnvironment(
 *         Map.of("TERM", "xterm-256color"));
 * assert forTest.colorDepth() == ColorDepth.INDEXED_256;
 * }</pre>
 *
 * @param colorDepth the number of colors the terminal is assumed to display; never {@code null}
 * @author Erik Pförtner
 * @see Terminal#capabilities()
 * @see ColorDepth
 * @since 0.1.0
 */
public record TerminalCapabilities(@NotNull ColorDepth colorDepth) {

    /**
     * Creates a capability snapshot.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TerminalCapabilities monochrome = new TerminalCapabilities(ColorDepth.NONE);
     * }</pre>
     *
     * @param colorDepth the number of colors the terminal is assumed to display
     * @throws NullPointerException if {@code colorDepth} is {@code null}
     */
    public TerminalCapabilities {
        Objects.requireNonNull(colorDepth, "colorDepth");
    }

    /**
     * Derives capabilities from a set of environment variables.
     *
     * <p>This is a pure function of {@code environment}: it does not read
     * {@link System#getenv()} itself, so tests and embedders can pass any map. The rules are
     * listed in the class documentation. The map may contain keys mapped to {@code null}; such a
     * key is treated as if it were absent.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TerminalCapabilities.fromEnvironment(Map.of("COLORTERM", "TrueColor")).colorDepth();
     * // TRUE_COLOR
     * TerminalCapabilities.fromEnvironment(Map.of("NO_COLOR", "0", "COLORTERM", "24bit")).colorDepth();
     * // NONE
     * TerminalCapabilities.fromEnvironment(Map.of()).colorDepth();
     * // BASIC_16
     * }</pre>
     *
     * @param environment the environment variables to inspect, typically {@link System#getenv()};
     *                    must not be {@code null}
     * @return a new snapshot; never {@code null}
     * @throws NullPointerException if {@code environment} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static TerminalCapabilities fromEnvironment(@NotNull final Map<String, String> environment) {
        Objects.requireNonNull(environment, "environment");
        final String noColor = environment.get("NO_COLOR");
        final String term = environment.get("TERM");
        final String colorTerm = environment.get("COLORTERM");

        final ColorDepth depth;
        if (noColor != null && !noColor.isEmpty()) {
            depth = ColorDepth.NONE;
        } else if ("dumb".equals(term)) {
            depth = ColorDepth.NONE;
        } else if (colorTerm != null && isTrueColor(colorTerm.toLowerCase(Locale.ROOT))) {
            depth = ColorDepth.TRUE_COLOR;
        } else if (term != null && term.contains("256color")) {
            depth = ColorDepth.INDEXED_256;
        } else {
            depth = ColorDepth.BASIC_16;
        }
        return new TerminalCapabilities(depth);
    }

    /**
     * Tells whether a {@code COLORTERM} value announces 24-bit color.
     *
     * <p>The caller lower-cases the value once with {@link Locale#ROOT} before calling, so the
     * comparison here can be exact and is independent of the default locale. The value is not
     * trimmed: {@code " truecolor"} does not match.</p>
     *
     * @param lowerCaseColorTerm the {@code COLORTERM} value, already lower-cased; must not be
     *                           {@code null}
     * @return {@code true} if the value is {@code "truecolor"} or {@code "24bit"}, otherwise
     *         {@code false}
     */
    @Contract(pure = true)
    private static boolean isTrueColor(@NotNull final String lowerCaseColorTerm) {
        return lowerCaseColorTerm.equals("truecolor") || lowerCaseColorTerm.equals("24bit");
    }
}
