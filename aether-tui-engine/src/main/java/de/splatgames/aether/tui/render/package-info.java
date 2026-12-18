/**
 * The rendering model of Aether TUI: the cell grid ({@link de.splatgames.aether.tui.render.ScreenBuffer}),
 * its immutable snapshot ({@link de.splatgames.aether.tui.render.Frame}), the styling model
 * ({@link de.splatgames.aether.tui.render.Color}, {@link de.splatgames.aether.tui.render.Style},
 * {@link de.splatgames.aether.tui.render.Theme}), display-width measurement
 * ({@link de.splatgames.aether.tui.render.TextWidth}), frame diffing
 * ({@link de.splatgames.aether.tui.render.Diff}) and ANSI encoding
 * ({@link de.splatgames.aether.tui.render.AnsiWriter}).
 *
 * <p>Plain, platform-neutral Java without native interop or threads.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * ScreenBuffer buffer = new ScreenBuffer(40, 3);
 * buffer.putString(0, 0, "Hello", Theme.dark().baseStyle());
 * Frame frame = buffer.toFrame();
 * AnsiWriter.write(Diff.full(frame), System.out);
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.render;
