package de.splatgames.aether.tui.examples.docs.timer;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;

import java.time.Duration;

final class PausableRefresh {

    // @start region="update-the-screen-on-a-timer-pause"
    record Refresh(int run) implements Msg { }

    private boolean paused;
    private int run;
    private int refreshes;

    Cmd togglePause() {
        paused = !paused;
        run++;
        return paused ? Cmd.none() : nextRefresh();
    }

    Cmd refresh(Refresh msg) {
        if (msg.run() != run || paused) {
            return Cmd.none();
        }
        refreshes++;
        return nextRefresh();
    }

    private Cmd nextRefresh() {
        int current = run;
        return Cmd.every(Duration.ofSeconds(5), at -> new Refresh(current));
    }
    // @end

    int refreshes() {
        return refreshes;
    }
}
