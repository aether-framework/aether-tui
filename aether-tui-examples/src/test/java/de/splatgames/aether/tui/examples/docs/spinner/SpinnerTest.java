package de.splatgames.aether.tui.examples.docs.spinner;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpinnerTest {

    @Test
    void theSpinnerTurnsUntilTheResultArrives() throws IOException {
        CountDownLatch answer = new CountDownLatch(1);
        LoadingView view = new LoadingView(() -> {
            answer.await();
            return List.of("Buy milk", "Call Ada");
        });
        ViewStack stack = new ViewStack();
        stack.push(view);
        try (ProgramRun run = ProgramRun.start(stack, 40, 3)) {
            assertEquals(Screens.expected("spinner/loading.txt"), run.await("/ Loading"));
            run.await("- Loading");
            answer.countDown();
            assertEquals(Screens.expected("spinner/loaded.txt"), run.await("2 tasks"));
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void theSpinnerStopsAfterAFailure() {
        ViewStack stack = new ViewStack();
        stack.push(new LoadingView(() -> {
            throw new IOException("no connection");
        }));
        try (ProgramRun run = ProgramRun.start(stack, 60, 3)) {
            assertEquals("Cannot load: java.io.IOException: no connection\n", run.await("Cannot load"));
        }
    }

    @Test
    void theSpinnerTurnsInAProgram() {
        try (ProgramRun run = ProgramRun.start(new SpinningProgram(), 40, 1)) {
            run.await("/");
            run.await("-");
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void theBarFitsIntoTheWindow() throws IOException {
        assertEquals(Screens.expected("spinner/bar.txt"),
                Screens.draw(60, 1, screen -> ProgressBar.draw(screen, 0, 30, 120, Style.DEFAULT)));
        assertEquals(Screens.expected("spinner/bar-narrow.txt"),
                Screens.draw(20, 1, screen -> ProgressBar.draw(screen, 0, 30, 120, Style.DEFAULT)));
        assertTrue(Screens.draw(60, 1, screen -> ProgressBar.draw(screen, 0, 11, 10, Style.DEFAULT))
                .contains("#] 100 %"));
        Screens.draw(3, 1, screen -> ProgressBar.draw(screen, 0, 0, 0, Style.DEFAULT));
    }
}
