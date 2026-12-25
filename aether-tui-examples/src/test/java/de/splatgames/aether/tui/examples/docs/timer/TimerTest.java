package de.splatgames.aether.tui.examples.docs.timer;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TimerTest {

    private static final Msg SAVE = new Msg.Input(new KeyEvent.CharKey('s', Modifiers.NONE));

    @Test
    void theClockShowsTheTimeOfTheTick() throws IOException {
        ClockProgram clock = new ClockProgram(ZoneOffset.UTC);
        // @start region="update-the-screen-on-a-timer-test"
        Cmd next = clock.update(
                new ClockProgram.Second(Instant.parse("2026-05-04T09:30:07Z")));
        assertInstanceOf(Cmd.Tick.class, next);
        assertEquals(Screens.expected("timer/clock.txt"),
                Screens.draw(20, 3, clock::render));
        // @end
    }

    @Test
    void theClockGoesOn() {
        try (ProgramRun run = ProgramRun.start(new ClockProgram(ZoneOffset.UTC), 20, 3)) {
            String first = run.await("Tasks  ");
            String second = run.await(shown -> shown.contains(":") && !shown.equals(first), "a time");
            run.await(shown -> !shown.equals(second), "a later time");
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void anOldTimerDoesNotRemoveANewNotice() {
        NoticeProgram program = new NoticeProgram();
        Cmd first = program.update(SAVE);
        assertEquals(Duration.ofSeconds(3), assertInstanceOf(Cmd.Tick.class, first).delay());
        Cmd second = program.update(SAVE);
        fire(program, first);
        assertTrue(Screens.draw(20, 2, program::render).contains("Saved 2"));
        fire(program, second);
        assertEquals("s: save  q: quit\n", Screens.draw(20, 2, program::render));
    }

    private static void fire(NoticeProgram program, Cmd timer) {
        program.update(assertInstanceOf(Cmd.Tick.class, timer).message().apply(Instant.EPOCH));
    }

    @Test
    void aPauseLeavesOneTimerRunning() {
        PausableRefresh refresh = new PausableRefresh();
        refresh.togglePause();
        assertInstanceOf(Cmd.Tick.class, refresh.togglePause());
        assertInstanceOf(Cmd.None.class, refresh.refresh(new PausableRefresh.Refresh(0)));
        assertInstanceOf(Cmd.Tick.class, refresh.refresh(new PausableRefresh.Refresh(2)));
        assertEquals(1, refresh.refreshes());
    }
}
