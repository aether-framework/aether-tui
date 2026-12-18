package de.splatgames.aether.tui.examples.assistant.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.assistant.ui.Boxes;
import de.splatgames.aether.tui.examples.assistant.ui.Line;
import de.splatgames.aether.tui.examples.assistant.ui.Palette;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/**
 * A modal box of read-only information, used by {@code /help}, {@code /status}, {@code /cost},
 * {@code /todos} and the {@code ?} shortcut list.
 *
 * <p>The box is centered over the conversation, which stays visible around it. Up, Down, Page Up and
 * Page Down, and the mouse wheel, scroll a text taller than the box; every other key closes it.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Confined to the event loop thread, like every view.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class InfoOverlay implements View {

    /** The title in the top border. */
    @NotNull
    private final String title;

    /** The content lines. */
    @NotNull
    @Unmodifiable
    private final List<Line> lines;

    /** The context of the current stay; {@code null} while not on the stack. */
    @Nullable
    private ViewContext context;

    /** The index of the first visible content line. */
    private int scroll;

    /** The number of content rows visible in the last frame. */
    private int visibleRows = 1;

    /**
     * Creates an overlay.
     *
     * @param title the title in the top border; must not be {@code null}
     * @param lines the content lines; must not be {@code null}
     * @throws NullPointerException if {@code title}, {@code lines} or a line is {@code null}
     */
    public InfoOverlay(@NotNull final String title, @NotNull final List<Line> lines) {
        this.title = Objects.requireNonNull(title, "title");
        this.lines = List.copyOf(lines);
    }

    /**
     * Remembers the context so a key can close the overlay.
     *
     * @param context the context of this stay; must not be {@code null}
     * @return {@link Cmd#none()}; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onEnter(@NotNull final ViewContext context) {
        this.context = context;
        return Cmd.none();
    }

    /**
     * Scrolls on the navigation keys and the mouse wheel, and closes on every other key.
     *
     * @param msg the message; must not be {@code null}
     * @return consumed for keys and mouse actions, ignored for everything else; never {@code null}
     */
    @Override
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        if (!(msg instanceof Msg.Input(final InputEvent event))) {
            return DispatchResult.ignored();
        }
        final int maxScroll = Math.max(0, this.lines.size() - this.visibleRows);
        if (event instanceof final MouseEvent mouse) {
            switch (mouse.action()) {
                case SCROLL_UP -> this.scroll = Math.max(0, this.scroll - 1);
                case SCROLL_DOWN -> this.scroll = Math.min(maxScroll, this.scroll + 1);
                case PRESS, RELEASE, DRAG, MOVE, SCROLL_LEFT, SCROLL_RIGHT -> {
                }
            }
            return DispatchResult.consumed();
        }
        if (!(event instanceof final KeyEvent key)) {
            return DispatchResult.ignored();
        }
        if (key instanceof KeyEvent.SpecialKey(final KeyEvent.SpecialKeyType type, final var modifiers)) {
            switch (type) {
                case UP -> {
                    this.scroll = Math.max(0, this.scroll - 1);
                    return DispatchResult.consumed();
                }
                case DOWN -> {
                    this.scroll = Math.min(maxScroll, this.scroll + 1);
                    return DispatchResult.consumed();
                }
                case PAGE_UP -> {
                    this.scroll = Math.max(0, this.scroll - this.visibleRows);
                    return DispatchResult.consumed();
                }
                case PAGE_DOWN -> {
                    this.scroll = Math.min(maxScroll, this.scroll + this.visibleRows);
                    return DispatchResult.consumed();
                }
                default -> {
                }
            }
        }
        final ViewContext current = this.context;
        if (current != null) {
            current.close();
        }
        return DispatchResult.consumed();
    }

    /**
     * Draws the box with the visible part of the content and a hint.
     *
     * @param screen the full-screen buffer; must not be {@code null}
     */
    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        final Palette palette = new Palette(AetherContext.current().theme());
        int widest = this.title.length() + 6;
        for (final Line line : this.lines) {
            widest = Math.max(widest, line.width() + 4);
        }
        final int width = Math.min(Math.max(20, widest), Math.max(0, screen.width() - 4));
        final int height = Math.min(this.lines.size() + 4, Math.max(0, screen.height() - 2));
        final Region box = Layout.center(new Region(0, 0, screen.width(), screen.height()), width, height);
        Boxes.box(screen, box, palette.highlight(), palette.base(), this.title);
        this.visibleRows = Math.max(1, box.height() - 4);
        this.scroll = Math.min(this.scroll, Math.max(0, this.lines.size() - this.visibleRows));
        for (int row = 0; row < this.visibleRows && this.scroll + row < this.lines.size(); row++) {
            this.lines.get(this.scroll + row).draw(screen, box.x() + 2, box.y() + 1 + row, box.width() - 4);
        }
        final String hint = this.lines.size() > this.visibleRows
                ? "↑↓ scroll · any key to close" : "any key to close";
        Line.of(hint, palette.muted()).draw(screen, box.x() + 2, box.y() + box.height() - 2, box.width() - 4);
    }

    /**
     * Asks for wheel reports, so the wheel scrolls the text.
     *
     * @return {@link MouseMode#BUTTONS}; never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public MouseMode mouseMode() {
        return MouseMode.BUTTONS;
    }

    /**
     * Returns {@code true}: the overlay takes all input while shown.
     *
     * @return {@code true}
     */
    @Override
    @Contract(pure = true)
    public boolean isModal() {
        return true;
    }

    /**
     * Returns {@code false}: the conversation stays visible around the box.
     *
     * @return {@code false}
     */
    @Override
    @Contract(pure = true)
    public boolean isOpaque() {
        return false;
    }
}
