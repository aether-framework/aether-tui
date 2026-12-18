package de.splatgames.aether.tui.examples.assistant.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.assistant.agent.AgentRunner;
import de.splatgames.aether.tui.examples.assistant.agent.PermissionDecision;
import de.splatgames.aether.tui.examples.assistant.agent.PermissionRequest;
import de.splatgames.aether.tui.examples.assistant.ui.Boxes;
import de.splatgames.aether.tui.examples.assistant.ui.Line;
import de.splatgames.aether.tui.examples.assistant.ui.Palette;
import de.splatgames.aether.tui.examples.assistant.ui.Span;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Asks whether a tool call may run.
 *
 * <p>The dialog takes the place of the prompt at the bottom of the screen and shows what the call
 * would do - the command, or the diff of the edit - with three choices:</p>
 * <ol>
 *   <li>allow this call;</li>
 *   <li>allow it and every later call of the same tool for the rest of the session;</li>
 *   <li>refuse it, which stops the assistant.</li>
 * </ol>
 * <p>Up and Down move the selection and Enter confirms it; {@code 1}, {@code 2} and {@code 3} choose
 * directly; Esc refuses. The dialog closes itself and reports the answer to the {@link AgentRunner},
 * which ignores it if the run was interrupted in the meantime.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Confined to the event loop thread, like every view.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class PermissionDialog implements View {

    /** The most preview lines the dialog shows. */
    private static final int MAX_PREVIEW = 10;

    /** The call waiting for an answer. */
    @NotNull
    private final PermissionRequest request;

    /** The runner the answer goes to. */
    @NotNull
    private final AgentRunner runner;

    /** The context of the current stay; {@code null} while not on the stack. */
    @Nullable
    private ViewContext context;

    /** The index of the selected choice, from 0 to 2. */
    private int selected;

    /**
     * Creates a dialog.
     *
     * @param request the call waiting for an answer; must not be {@code null}
     * @param runner  the runner the answer goes to; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    public PermissionDialog(@NotNull final PermissionRequest request, @NotNull final AgentRunner runner) {
        this.request = Objects.requireNonNull(request, "request");
        this.runner = Objects.requireNonNull(runner, "runner");
    }

    /**
     * Remembers the context so an answer can close the dialog.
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
     * Moves the selection or answers.
     *
     * @param msg the message; must not be {@code null}
     * @return consumed for keys, with the command the answer produces; ignored for everything else;
     *         never {@code null}
     */
    @Override
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        if (!(msg instanceof Msg.Input(final InputEvent event)) || !(event instanceof final KeyEvent key)) {
            return DispatchResult.ignored();
        }
        return switch (key) {
            case KeyEvent.CharKey(final int codePoint, final Modifiers modifiers)
                    when codePoint >= '1' && codePoint <= '3' && modifiers.isNone() ->
                    DispatchResult.consumed(decide(codePoint - '1'));
            case KeyEvent.CharKey(final int codePoint, final Modifiers modifiers)
                    when codePoint == 'c' && modifiers.control() -> DispatchResult.consumed(decide(2));
            case KeyEvent.SpecialKey(final KeyEvent.SpecialKeyType type, final Modifiers modifiers) -> switch (type) {
                case UP -> {
                    this.selected = (this.selected + 2) % 3;
                    yield DispatchResult.consumed();
                }
                case DOWN, TAB -> {
                    this.selected = (this.selected + 1) % 3;
                    yield DispatchResult.consumed();
                }
                case ENTER -> DispatchResult.consumed(decide(this.selected));
                case ESCAPE -> DispatchResult.consumed(decide(2));
                default -> DispatchResult.consumed();
            };
            case KeyEvent.CharKey ignoredChar -> DispatchResult.consumed();
            case KeyEvent.FunctionKey ignoredFunction -> DispatchResult.consumed();
        };
    }

    /**
     * Closes the dialog and reports a choice.
     *
     * @param choice the index of the choice, from 0 to 2
     * @return the command the runner returns for the answer; never {@code null}
     */
    @NotNull
    private Cmd decide(final int choice) {
        final ViewContext current = this.context;
        if (current != null) {
            current.close();
        }
        final PermissionDecision decision = switch (choice) {
            case 0 -> PermissionDecision.ALLOW_ONCE;
            case 1 -> PermissionDecision.ALLOW_ALWAYS;
            default -> PermissionDecision.DENY;
        };
        return this.runner.answer(this.request.run(), decision);
    }

    /**
     * Draws the dialog over the bottom of the screen.
     *
     * @param screen the full-screen buffer; must not be {@code null}
     */
    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        final Palette palette = new Palette(AetherContext.current().theme());
        final int width = Math.max(0, screen.width());
        final List<Line> body = body(palette, Math.max(1, width - 4));
        final int height = Math.min(screen.height(), body.size() + 2);
        final Region box = new Region(0, Math.max(0, screen.height() - height), width, height);
        Boxes.box(screen, box, palette.highlight(), palette.base(),
                this.request.edit() ? "Edit file" : this.request.tool() + " command");
        for (int row = 0; row < body.size() && row < height - 2; row++) {
            body.get(row).draw(screen, box.x() + 2, box.y() + 1 + row, box.width() - 4);
        }
        screen.hideCursor();
    }

    /**
     * Builds the lines inside the dialog.
     *
     * @param palette the styles; must not be {@code null}
     * @param width   the inner width
     * @return the lines; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private List<Line> body(@NotNull final Palette palette, final int width) {
        final List<Line> lines = new ArrayList<>();
        lines.add(Line.of(this.request.target(), palette.base().withBold(true)));
        if (!this.request.preview().isEmpty()) {
            lines.add(Line.EMPTY);
            final List<String> preview = this.request.preview();
            for (int i = 0; i < Math.min(MAX_PREVIEW, preview.size()); i++) {
                final String text = preview.get(i);
                final Style style = !this.request.edit() ? palette.muted()
                        : text.startsWith("+") ? palette.base().withBackground(Palette.DIFF_ADDED)
                        : text.startsWith("-") ? palette.base().withBackground(Palette.DIFF_REMOVED)
                        : palette.muted();
                lines.add(Line.of(text + " ".repeat(Math.max(0, width - TextWidth.of(text))), style));
            }
            if (preview.size() > MAX_PREVIEW) {
                lines.add(Line.of("… +" + (preview.size() - MAX_PREVIEW) + " lines", palette.muted()));
            }
        }
        lines.add(Line.EMPTY);
        lines.add(Line.of(this.request.edit() ? "Do you want to make this edit?" : "Do you want to proceed?",
                palette.base()));
        final List<String> choices = List.of(
                "Yes",
                this.request.edit() ? "Yes, allow all edits during this session"
                        : "Yes, and don't ask again for " + this.request.tool() + " commands this session",
                "No, and tell the assistant what to do differently (esc)");
        for (int i = 0; i < choices.size(); i++) {
            final boolean current = i == this.selected;
            final Style style = current ? palette.highlight().withBold(true) : palette.base();
            lines.add(new Line(List.of(new Span(current ? "❯ " : "  ", palette.highlight()),
                    new Span((i + 1) + ". " + choices.get(i), style))));
        }
        return lines;
    }

    /**
     * Returns {@code true}: the dialog takes all input until it is answered.
     *
     * @return {@code true}
     */
    @Override
    @Contract(pure = true)
    public boolean isModal() {
        return true;
    }

    /**
     * Returns {@code false}: the conversation stays visible above the dialog.
     *
     * @return {@code false}
     */
    @Override
    @Contract(pure = true)
    public boolean isOpaque() {
        return false;
    }
}
