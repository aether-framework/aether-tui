package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.function.Function;

/**
 * The syntax rules for command names, option names and labels, in one place.
 *
 * <p>The same rules are enforced by the option, argument and command records and relied on by the
 * parser and completion; keeping them here stops those places from drifting apart. The rules:</p>
 * <ul>
 *   <li>a command name or alias is non-empty, does not start with {@code -}, and contains no
 *       whitespace, no ISO control character and none of {@code " ' \ =};</li>
 *   <li>a short option name is {@code -} followed by one ASCII letter or digit;</li>
 *   <li>a long option name is {@code --} followed by an ASCII letter or digit and then any number
 *       of ASCII letters, digits, {@code -}, {@code _} and {@code .};</li>
 *   <li>a label is non-empty and contains no whitespace, no ISO control character and none of
 *       {@code < > [ ]}.</li>
 * </ul>
 *
 * <p>Stateless; safe to use from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
final class Names {

    /**
     * The converter of the option and argument factories that take no converter.
     *
     * <p>One shared instance, so that two specs created by the same factory with the same name
     * are equal: two separately written method references or lambdas never are.</p>
     */
    @NotNull
    static final Function<String, String> IDENTITY = Function.identity();

    /**
     * Prevents instantiation of this utility class.
     */
    private Names() {
    }

    /**
     * Checks a command name or alias.
     *
     * <p>The name is returned unchanged so that a compact constructor can check and assign in one
     * expression.</p>
     *
     * @param name the name to check; must not be {@code null}
     * @return {@code name}
     * @throws NullPointerException     if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} breaks the command name rules; the message is
     *                                  {@code invalid command name: '<name>'}
     */
    @NotNull
    static String requireCommandName(@NotNull final String name) {
        Objects.requireNonNull(name, "name");
        boolean valid = !name.isEmpty() && name.charAt(0) != '-';
        for (int index = 0; valid && index < name.length(); ) {
            final int codePoint = name.codePointAt(index);
            valid = !Character.isWhitespace(codePoint) && !Character.isISOControl(codePoint)
                    && codePoint != '"' && codePoint != '\'' && codePoint != '\\' && codePoint != '=';
            index += Character.charCount(codePoint);
        }
        if (!valid) {
            throw new IllegalArgumentException("invalid command name: '" + name + "'");
        }
        return name;
    }

    /**
     * Checks a short or long option name.
     *
     * @param name the name to check, including its leading dashes; must not be {@code null}
     * @return {@code name}
     * @throws NullPointerException     if {@code name} is {@code null}
     * @throws IllegalArgumentException if {@code name} is neither a valid short nor a valid long
     *                                  option name; the message is {@code invalid option name: '<name>'}
     */
    @NotNull
    static String requireOptionName(@NotNull final String name) {
        Objects.requireNonNull(name, "name");
        final boolean valid;
        if (name.length() == 2 && name.charAt(0) == '-') {
            valid = isAsciiLetterOrDigit(name.charAt(1));
        } else if (name.length() >= 3 && name.startsWith("--") && isAsciiLetterOrDigit(name.charAt(2))) {
            boolean rest = true;
            for (int index = 3; rest && index < name.length(); index++) {
                final char c = name.charAt(index);
                rest = isAsciiLetterOrDigit(c) || c == '-' || c == '_' || c == '.';
            }
            valid = rest;
        } else {
            valid = false;
        }
        if (!valid) {
            throw new IllegalArgumentException("invalid option name: '" + name + "'");
        }
        return name;
    }

    /**
     * Checks a label of an argument or of an option value.
     *
     * <p>Angle and square brackets are rejected because help output wraps labels in them; a label
     * containing them would make the synopsis ambiguous.</p>
     *
     * @param label the label to check; must not be {@code null}
     * @return {@code label}
     * @throws NullPointerException     if {@code label} is {@code null}
     * @throws IllegalArgumentException if {@code label} breaks the label rules; the message is
     *                                  {@code invalid label: '<label>'}
     */
    @NotNull
    static String requireLabel(@NotNull final String label) {
        Objects.requireNonNull(label, "label");
        boolean valid = !label.isEmpty();
        for (int index = 0; valid && index < label.length(); ) {
            final int codePoint = label.codePointAt(index);
            valid = !Character.isWhitespace(codePoint) && !Character.isISOControl(codePoint)
                    && codePoint != '<' && codePoint != '>' && codePoint != '[' && codePoint != ']';
            index += Character.charCount(codePoint);
        }
        if (!valid) {
            throw new IllegalArgumentException("invalid label: '" + label + "'");
        }
        return label;
    }

    /**
     * Returns whether a valid option name is a short one.
     *
     * @param name a name that passed {@link #requireOptionName(String)}; must not be {@code null}
     * @return {@code true} for a name of the form {@code -x}, {@code false} for {@code --name}
     */
    @Contract(pure = true)
    static boolean isShortOption(@NotNull final String name) {
        return !name.startsWith("--");
    }

    /**
     * Returns the label an option gets when none is given: its name without leading dashes.
     *
     * @param optionName the option name; must not be {@code null}
     * @return the name with every leading {@code -} removed, for example {@code theme} for
     *         {@code --theme}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static String defaultLabel(@NotNull final String optionName) {
        int start = 0;
        while (start < optionName.length() && optionName.charAt(start) == '-') {
            start++;
        }
        return optionName.substring(start);
    }

    /**
     * Returns whether a character is an ASCII letter or digit.
     *
     * <p>{@link Character#isLetterOrDigit(char)} would accept non-ASCII letters, which option names
     * exclude.</p>
     *
     * @param c the character
     * @return {@code true} for {@code A-Z}, {@code a-z} and {@code 0-9}
     */
    @Contract(pure = true)
    private static boolean isAsciiLetterOrDigit(final char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }
}
