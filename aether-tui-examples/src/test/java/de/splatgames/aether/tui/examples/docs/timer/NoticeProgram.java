package de.splatgames.aether.tui.examples.docs.timer;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;

import java.time.Duration;

final class NoticeProgram implements Program {

    private int saved;

    // @start region="update-the-screen-on-a-timer-notice"
    record NoticeExpired(int number) implements Msg { }

    private String notice = "";
    private int noticeNumber;

    private Cmd show(String text) {
        int number = ++noticeNumber;
        notice = text;
        return Cmd.tick(Duration.ofSeconds(3), at -> new NoticeExpired(number));
    }

    private void expire(NoticeExpired expired) {
        if (expired.number() == noticeNumber) {
            notice = "";
        }
    }
    // @end

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case NoticeExpired expired -> {
                expire(expired);
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers)) -> {
                if (key == 's') {
                    yield show("Saved " + ++saved);
                }
                yield key == 'q' || (key == 'c' && modifiers.control()) ? Cmd.quit() : Cmd.none();
            }
            default -> Cmd.none();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, "s: save  q: quit", Style.DEFAULT);
        screen.putString(0, 1, notice, Style.DEFAULT);
    }
}
