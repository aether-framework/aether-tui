package de.splatgames.aether.tui.examples.assistant.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.assistant.session.Model;
import de.splatgames.aether.tui.examples.assistant.session.Session;
import de.splatgames.aether.tui.examples.assistant.transcript.Entry;
import de.splatgames.aether.tui.examples.assistant.ui.Boxes;
import de.splatgames.aether.tui.examples.assistant.ui.Line;
import de.splatgames.aether.tui.examples.assistant.ui.Palette;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.ListWidget;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Lets the user choose a model, opened by {@code /model} without an argument.
 *
 * <p>The choices are a {@link ListWidget} with the current model selected. Up and Down move, Enter
 * switches the session to the selected model and closes the picker, Esc closes it without a
 * change.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Confined to the event loop thread, like every view.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class ModelPicker implements View {

    /** The session whose model is changed. */
    @NotNull
    private final Session session;

    /** The list of models. */
    @NotNull
    private final ListWidget<Model> list;

    /** The context of the current stay; {@code null} while not on the stack. */
    @Nullable
    private ViewContext context;

    /**
     * Creates a picker with the session's current model selected.
     *
     * @param session the session whose model is changed; must not be {@code null}
     * @throws NullPointerException if {@code session} is {@code null}
     */
    public ModelPicker(@NotNull final Session session) {
        this.session = Objects.requireNonNull(session, "session");
        this.list = new ListWidget<>(model -> (model == session.model() ? "✔ " : "  ")
                + String.format("%-15s %s", model.displayName(), model.description()));
        this.list.setItems(List.of(Model.values()));
        this.list.select(List.of(Model.values()).indexOf(session.model()));
        this.list.onSubmit(this::choose);
    }

    /**
     * Remembers the context and gives the list the focus.
     *
     * @param context the context of this stay; must not be {@code null}
     * @return the command the focus change produces; never {@code null}
     */
    @Override
    @NotNull
    public Cmd onEnter(@NotNull final ViewContext context) {
        this.context = context;
        return this.list.onFocusGained();
    }

    /**
     * Switches the session to a model and closes the picker.
     *
     * @param model the chosen model; must not be {@code null}
     * @return {@link Cmd#none()}; never {@code null}
     */
    @NotNull
    private Cmd choose(@NotNull final Model model) {
        this.session.setModel(model);
        this.session.append(new Entry.Notice("Set model to " + model.displayName(), Entry.Notice.Kind.SUCCESS));
        close();
        return Cmd.none();
    }

    /**
     * Closes the picker if it is on the stack.
     */
    private void close() {
        final ViewContext current = this.context;
        if (current != null) {
            current.close();
        }
    }

    /**
     * Passes keys to the list and closes on Esc.
     *
     * @param msg the message; must not be {@code null}
     * @return consumed for keys, ignored for everything else; never {@code null}
     */
    @Override
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        if (!(msg instanceof Msg.Input(final InputEvent event)) || !(event instanceof final KeyEvent key)) {
            return DispatchResult.ignored();
        }
        if (key instanceof KeyEvent.SpecialKey(final KeyEvent.SpecialKeyType type, final var modifiers)
                && type == KeyEvent.SpecialKeyType.ESCAPE) {
            close();
            return DispatchResult.consumed();
        }
        final DispatchResult result = this.list.handleKey(key);
        return result.isConsumed() ? result : DispatchResult.consumed();
    }

    /**
     * Draws the picker centered over the conversation.
     *
     * @param screen the full-screen buffer; must not be {@code null}
     */
    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        final Palette palette = new Palette(AetherContext.current().theme());
        final int width = Math.min(64, Math.max(0, screen.width() - 4));
        final int height = Math.min(Model.values().length + 6, Math.max(0, screen.height() - 2));
        final Region box = Layout.center(new Region(0, 0, screen.width(), screen.height()), width, height);
        Boxes.box(screen, box, palette.highlight(), palette.base(), "Select model");
        Line.of("Switch between models. Applies to this session.", palette.muted())
                .draw(screen, box.x() + 2, box.y() + 1, box.width() - 4);
        this.list.render(screen, new Region(box.x() + 2, box.y() + 3, Math.max(0, box.width() - 4),
                Model.values().length), AetherContext.current().theme());
        Line.of("↑↓ to move · enter to select · esc to cancel", palette.muted())
                .draw(screen, box.x() + 2, box.y() + box.height() - 2, box.width() - 4);
        screen.hideCursor();
    }

    /**
     * Returns {@code true}: the picker takes all input while shown.
     *
     * @return {@code true}
     */
    @Override
    @Contract(pure = true)
    public boolean isModal() {
        return true;
    }

    /**
     * Returns {@code false}: the conversation stays visible around the picker.
     *
     * @return {@code false}
     */
    @Override
    @Contract(pure = true)
    public boolean isOpaque() {
        return false;
    }
}
