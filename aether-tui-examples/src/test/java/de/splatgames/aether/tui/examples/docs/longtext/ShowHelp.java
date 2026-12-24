package de.splatgames.aether.tui.examples.docs.longtext;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.Region;

import java.io.IOException;

/** Shows a text that can be longer than the window. */
public final class ShowHelp implements Program {

    /** A line for the text, sent from any thread with {@code loop.post}. */
    public record NewLine(String text) implements Msg {
    }

    // @start region="show-long-text-program"
    private final ScrollText text = new ScrollText();

    public ShowHelp(String content) {
        content.lines().forEach(text::add);
    }

    @Override
    public Cmd update(Msg msg) {
        switch (msg) {
            case NewLine(String line) -> text.add(line);
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) -> {
                return Cmd.quit();
            }
            case Msg.Input(KeyEvent key) -> text.handleKey(key);
            default -> { }
        }
        return Cmd.none();
    }

    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        Region all = new Region(0, 0, screen.width(), screen.height());
        text.render(screen, all, style);
    }
    // @end

    public static void main(String[] args) throws IOException {
        String help = """
                Space marks a task as done, and Delete removes it from the list.
                Type a title and press Enter to add a task.
                """.repeat(20);
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new ShowHelp(help));
        }
    }
}
