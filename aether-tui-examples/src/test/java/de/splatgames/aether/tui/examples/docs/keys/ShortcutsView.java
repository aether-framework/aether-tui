package de.splatgames.aether.tui.examples.docs.keys;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.KeyBinding;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.ListWidget;
import de.splatgames.aether.tui.widgets.TextInput;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** A task list with a text field: Ctrl keys work everywhere, letters only outside the field. */
public final class ShortcutsView implements View {

    private final List<String> tasks =
            new ArrayList<>(List.of("Buy milk", "Call Ada", "Water the plants"));
    private final ListWidget<String> list = new ListWidget<>(task -> task);
    private final TextInput field = new TextInput();
    private final FocusRing focus = new FocusRing();

    // @start region="bind-keys-to-actions-keymaps"
    private final Keymap<Supplier<Cmd>> everywhere = new Keymap<>();
    private final Keymap<Supplier<Cmd>> letters = new Keymap<>();

    public ShortcutsView() {
        everywhere
                .bind(ctrl('n'), "Ctrl+N: new task", () -> focus.focus(field))
                .bind(ctrl('c'), "Ctrl+C: quit", Cmd::quit);
        letters
                .bind(letter('d'), "d: delete", this::delete)
                .bind(letter('q'), "q: quit", Cmd::quit);
        list.setItems(tasks);
        field.setPlaceholder("New task");
        field.onSubmit(this::add);
    }

    private static KeyEvent ctrl(char letter) {
        return new KeyEvent.CharKey(letter, Modifiers.CONTROL);
    }

    private static KeyEvent letter(char letter) {
        return new KeyEvent.CharKey(letter, Modifiers.NONE);
    }
    // @end

    @Override
    public Cmd onEnter(ViewContext context) {
        return Cmd.batch(focus.add(list), focus.add(field));
    }

    // @start region="bind-keys-to-actions-handle"
    @Override
    public DispatchResult handle(Msg msg) {
        if (msg instanceof Msg.Input(KeyEvent key)) {
            DispatchResult result = Keymap.dispatch(everywhere, key);
            if (!result.isConsumed()) {
                result = focus.dispatch(key);
            }
            if (!result.isConsumed()) {
                result = Keymap.dispatch(letters, key);
            }
            return result;
        }
        return msg instanceof Msg.Input(var event)
                ? focus.dispatch(event)
                : DispatchResult.ignored();
    }
    // @end

    private Cmd add(String title) {
        if (!title.isBlank()) {
            tasks.add(title);
            list.setItems(tasks);
            field.setText("");
        }
        return Cmd.none();
    }

    private Cmd delete() {
        list.selectedIndex().ifPresent(index -> tasks.remove(index));
        list.setItems(tasks);
        return Cmd.none();
    }

    // @start region="bind-keys-to-actions-help"
    private String help() {
        List<KeyBinding<Supplier<Cmd>>> active = new ArrayList<>();
        if (list.isFocused()) {
            active.addAll(letters.bindings());
        }
        active.addAll(everywhere.bindings());
        return active.stream()
                .map(KeyBinding::description)
                .collect(Collectors.joining("  "));
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        list.render(screen, new Region(0, 0, width, Math.max(0, height - 2)), theme);
        if (height > 1) {
            field.render(screen, new Region(0, height - 2, width, 1), theme);
        }
        screen.putString(0, height - 1, help(), theme.baseStyle().withDim(true));
    }
}
