package de.splatgames.aether.tui.terminal;

/**
 * The number of colors a terminal is assumed to display.
 *
 * <p>The constants are declared in ascending order of capability, so {@link #compareTo(Enum)}
 * answers "at least": {@code depth.compareTo(ColorDepth.INDEXED_256) >= 0} is true for
 * {@link #INDEXED_256} and {@link #TRUE_COLOR}. This order is part of the contract and will not
 * change.</p>
 *
 * <h2>Constants</h2>
 * <ul>
 *   <li>{@link #NONE} - no color output at all;</li>
 *   <li>{@link #BASIC_16} - the 16 standard ANSI colors;</li>
 *   <li>{@link #INDEXED_256} - the 256-color xterm palette;</li>
 *   <li>{@link #TRUE_COLOR} - 24-bit RGB color.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Enum constants are immutable and safe to share between threads.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = Terminal.open()) {
 *     ColorDepth depth = terminal.capabilities().colorDepth();
 *     boolean canUsePalette = depth.compareTo(ColorDepth.INDEXED_256) >= 0;
 *     boolean plainText = depth == ColorDepth.NONE;
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see TerminalCapabilities#colorDepth()
 * @since 0.1.0
 */
public enum ColorDepth {

    /**
     * No color: output must not contain color escape sequences.
     */
    NONE,

    /**
     * The 16 standard ANSI colors (8 normal and 8 bright).
     */
    BASIC_16,

    /**
     * The 256-color indexed palette (16 ANSI colors, a 6x6x6 cube and 24 grays).
     */
    INDEXED_256,

    /**
     * 24-bit RGB color.
     */
    TRUE_COLOR
}
