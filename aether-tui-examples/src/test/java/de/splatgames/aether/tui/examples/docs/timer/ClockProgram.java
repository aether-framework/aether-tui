package de.splatgames.aether.tui.examples.docs.timer;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class ClockProgram implements Program {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final ZoneId zone;
    private String time = "";

    ClockProgram(ZoneId zone) {
        this.zone = zone;
    }

    // @start region="update-the-screen-on-a-timer-clock"
    record Second(Instant at) implements Msg { }

    private static Cmd nextSecond() {
        return Cmd.every(Duration.ofSeconds(1), Second::new);
    }

    @Override
    public Cmd init() {
        return nextSecond();
    }

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Second(Instant at) -> {
                time = LocalTime.ofInstant(at, zone).format(TIME);
                yield nextSecond();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) ->
                    Cmd.quit();
            default -> Cmd.none();
        };
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, "Tasks  " + time, Style.DEFAULT.withBold(true));
        screen.putString(0, 2, "q: quit", Style.DEFAULT);
    }

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new ClockProgram(ZoneId.systemDefault()));
        }
    }
}
