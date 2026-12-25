package de.splatgames.aether.tui.examples.docs.loop;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.examples.docs.harness.MemoryTerminal;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class TracedTasksTest {

    @Test
    void messagesThatWaitShareOneRender() throws IOException {
        StringBuilder trace = new StringBuilder();
        MemoryTerminal terminal = new MemoryTerminal(40, 5);
        try (terminal; EventLoop loop = EventLoop.builder(terminal).build()) {
            TracedTasks program = new TracedTasks(line -> {
                trace.append(line).append('\n');
                if (line.equals("render: 2 tasks")) {
                    terminal.type("q");
                }
            });
            // @start region="how-the-event-loop-works-post"
            loop.post(new TracedTasks.TaskAdded("Buy milk"));
            loop.post(new TracedTasks.TaskAdded("Call Ada"));
            loop.run(program);
            // @end
            assertFalse(loop.post(new TracedTasks.TaskAdded("Too late")));
        }
        assertEquals(Screens.expected("loop/trace.txt"), trace.toString());
        assertFalse(terminal.isRaw());
    }
}
