package de.splatgames.aether.tui.examples.docs.commands;

// @start region="show-help-view"
import de.splatgames.aether.tui.command.HelpText;
import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;

final class HelpView implements View {

    private static final KeyEvent ESCAPE =
            new KeyEvent.SpecialKey(SpecialKeyType.ESCAPE, Modifiers.NONE);
    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final HelpText help;
    private ViewContext context;

    HelpView(HelpText help) {
        this.help = help;
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return Cmd.none();
    }

    @Override
    public DispatchResult handle(Msg msg) {
        if (!(msg instanceof Msg.Input(KeyEvent key))) {
            return DispatchResult.ignored();
        }
        if (key.equals(CTRL_C)) {
            return DispatchResult.consumed(Cmd.quit());
        }
        if (key.equals(ESCAPE)) {
            context.close();
        }
        return DispatchResult.consumed();
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        screen.fill(0, 0, screen.width(), screen.height(),
                new Cell(" ", theme.baseStyle()));
        int last = screen.height() - 1;
        for (int row = 0; row < Math.min(last, help.lines().size()); row++) {
            int column = 0;
            for (HelpText.Span span : help.lines().get(row).spans()) {
                column = screen.putString(column, row, span.text(),
                        style(span.role(), theme));
            }
        }
        if (last >= 0) {
            screen.putString(0, last, "Esc: back",
                    theme.baseStyle().withDim(true));
        }
    }

    private static Style style(HelpText.Role role, Theme theme) {
        Style base = theme.baseStyle();
        return switch (role) {
            case HEADING -> base.withBold(true);
            case COMMAND, OPTION, ARGUMENT ->
                    base.withForeground(theme.accent());
            case TEXT -> base;
        };
    }
}
// @end
