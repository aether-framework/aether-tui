package de.splatgames.aether.tui.examples.docs.untrusted;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Takes a paste with one task per line, and adds the tasks after the user has seen them. */
public final class PasteTasks implements Program {

    private final List<String> tasks = new ArrayList<>();
    private List<String> pasted = List.of();
    private String status = "Paste tasks, one per line. Ctrl+C: quit";

    // @start region="show-text-you-do-not-trust-paste"
    @Override
    public Cmd update(Msg msg) {
        switch (msg) {
            case Msg.Input(PasteEvent(String text)) -> check(text);
            case Msg.Input(KeyEvent.SpecialKey(SpecialKeyType key, _))
                    when key == SpecialKeyType.ENTER && !pasted.isEmpty() -> {
                tasks.addAll(pasted);
                status = pasted.size() + " added";
                pasted = List.of();
            }
            case Msg.Input(KeyEvent.SpecialKey(SpecialKeyType key, _))
                    when key == SpecialKeyType.ESCAPE && !pasted.isEmpty() -> {
                status = "Nothing added";
                pasted = List.of();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'c' && modifiers.control() -> {
                return Cmd.quit();
            }
            default -> { }
        }
        return Cmd.none();
    }

    private void check(String text) {
        List<String> lines = text.lines()
                .filter(line -> !line.isBlank())
                .limit(21)   // one more than allowed, to notice too many
                .map(line -> PlainText.clean(line.strip(), 60))
                .toList();
        if (lines.isEmpty()) {
            return;
        }
        boolean tooMany = lines.size() > 20;
        pasted = tooMany ? List.of() : lines;
        status = tooMany ? "At most 20 tasks at once"
                : "Enter: add these " + lines.size() + ", Escape: discard";
    }
    // @end

    List<String> tasks() {
        return List.copyOf(tasks);
    }

    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", style));
        screen.putString(0, 0, status, style.withBold(true));
        List<String> shown = pasted.isEmpty() ? tasks : pasted;
        for (int row = 0; row < shown.size(); row++) {
            screen.putString(2, row + 1, shown.get(row), style);
        }
    }

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new PasteTasks());
        }
    }
}
