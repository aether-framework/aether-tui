package de.splatgames.aether.tui.examples.assistant.ui;

import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.Region;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Draws rounded boxes, the frame of the dialogs and the overlays.
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; call it on the thread that owns the screen buffer.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Boxes {

    /**
     * Prevents instantiation: this class only holds static drawing logic.
     */
    private Boxes() {
    }

    /**
     * Draws a rounded box on a region and clears its inside.
     *
     * <p>A region smaller than two columns or two rows draws nothing. A title, if not empty, is set
     * into the top border after the corner.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Boxes.box(screen, new Region(0, 10, screen.width(), 3), palette.muted(), palette.base(), "");
     * }</pre>
     *
     * @param screen the buffer; must not be {@code null}
     * @param region the cells of the box including its border; must not be {@code null}
     * @param border the style of the border and the title; must not be {@code null}
     * @param inside the style the inside is cleared with; must not be {@code null}
     * @param title  the title; empty for none; must not be {@code null}
     */
    public static void box(@NotNull final ScreenBuffer screen, @NotNull final Region region,
                           @NotNull final Style border, @NotNull final Style inside, @NotNull final String title) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(title, "title");
        if (region.width() < 2 || region.height() < 2) {
            return;
        }
        final int right = region.x() + region.width() - 1;
        final int bottom = region.y() + region.height() - 1;
        final String horizontal = "─".repeat(region.width() - 2);
        screen.putString(region.x(), region.y(), "╭" + horizontal + "╮", border);
        screen.putString(region.x(), bottom, "╰" + horizontal + "╯", border);
        for (int row = region.y() + 1; row < bottom; row++) {
            screen.putString(region.x(), row, "│", border);
            screen.putString(right, row, "│", border);
        }
        if (region.width() > 2 && region.height() > 2) {
            screen.fill(region.x() + 1, region.y() + 1, region.width() - 2, region.height() - 2,
                    new Cell(" ", inside));
        }
        if (!title.isEmpty() && region.width() > 6) {
            Line.of(" " + title + " ", border.withBold(true)).draw(screen, region.x() + 2, region.y(),
                    region.width() - 4);
        }
    }
}
