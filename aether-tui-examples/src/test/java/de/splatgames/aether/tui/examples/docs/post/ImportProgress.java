package de.splatgames.aether.tui.examples.docs.post;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;

import java.util.concurrent.atomic.AtomicReference;

// @start region="send-messages-from-another-thread-latest"
final class ImportProgress {

    record Changed() implements Msg { }

    record Progress(int done, int total) { }

    private final AtomicReference<Progress> latest = new AtomicReference<>();

    /** Called by the importing thread, as often as it likes. */
    void report(EventLoop loop, int done, int total) {
        if (latest.getAndSet(new Progress(done, total)) == null) {
            loop.post(new Changed());
        }
    }

    /** Called by update when Changed arrives. */
    Progress take() {
        return latest.getAndSet(null);
    }
}
// @end
