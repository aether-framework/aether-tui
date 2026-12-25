package de.splatgames.aether.tui.examples.docs.remote;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.examples.docs.start.Tasks;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

/** Starts the task list with more patience for keys that come over a network. */
public final class RemoteTasks {

    private RemoteTasks() {
    }

    // @start region="run-over-ssh-escape"
    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal)
                        .escapeTimeout(escapeTimeout(System.getenv()))
                        .build()) {
            loop.run(new Tasks());
        }
    }

    /** The server sets SSH_CONNECTION in every session over SSH. */
    static Duration escapeTimeout(Map<String, String> environment) {
        boolean remote = environment.containsKey("SSH_CONNECTION");
        return Duration.ofMillis(remote ? 200 : 50);
    }
    // @end
}
