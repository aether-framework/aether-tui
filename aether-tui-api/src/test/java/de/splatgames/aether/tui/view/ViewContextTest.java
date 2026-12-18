package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.ResizeEvent;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViewContextTest {

    @NotNull
    private final List<String> log = new ArrayList<>();
    @NotNull
    private final ViewStack stack = new ViewStack();

    @NotNull
    private RecordingView started(@NotNull final String name) {
        RecordingView view = new RecordingView(name, this.log);
        this.stack.push(view);
        return view;
    }

    @Test
    void contextIsOnStackWhileEntered() {
        RecordingView a = new RecordingView("A", this.log);
        List<Boolean> seen = new ArrayList<>();
        a.enter = () -> {
            ViewContext context = a.context();
            seen.add(context.isOnStack());
            seen.add(context.isTop());
            return Cmd.none();
        };
        this.stack.push(a);
        Cmd ignored = this.stack.init();
        assertEquals(List.of(true, true), seen);
        ViewContext context = a.context();
        assertSame(this.stack, context.stack());
        assertSame(a, context.view());
        assertTrue(context.isOnStack());
    }

    @Test
    void contextStaleAfterPopAndRepush() {
        RecordingView a = started("A");
        Cmd ignored = this.stack.init();
        ViewContext first = a.context();
        assertSame(a, this.stack.pop());
        assertFalse(first.isOnStack());
        assertFalse(first.isTop());
        this.stack.push(a);
        ViewContext second = a.context();
        assertNotSame(first, second);
        assertFalse(first.isOnStack());
        assertTrue(second.isOnStack());
        assertSame(a, first.view());
        assertEquals(List.of("A.onEnter", "A.onExit", "A.onEnter"), this.log);
    }

    @Test
    void isTopTracksStack() {
        RecordingView a = started("A");
        Cmd ignored = this.stack.init();
        assertTrue(a.context().isTop());
        RecordingView b = new RecordingView("B", this.log);
        this.stack.push(b);
        assertFalse(a.context().isTop());
        assertTrue(a.context().isOnStack());
        assertTrue(b.context().isTop());
        this.stack.pop();
        assertTrue(a.context().isTop());
        assertFalse(b.context().isTop());
    }

    @Test
    void closeRemovesOwnEntry() {
        RecordingView a = started("A");
        RecordingView b = started("B");
        RecordingView c = started("C");
        Cmd ignored = this.stack.init();
        this.log.clear();
        assertTrue(b.context().close());
        assertEquals(List.of("B.onExit"), this.log);
        assertEquals(List.of(a, c), this.stack.views());
        assertTrue(c.context().close());
        assertEquals(List.of("B.onExit", "C.onExit", "A.onResume"), this.log);
        assertEquals(List.of(a), this.stack.views());
    }

    @Test
    void closeOnStaleContextReturnsFalse() {
        RecordingView a = started("A");
        RecordingView b = started("B");
        Cmd ignored = this.stack.init();
        ViewContext stale = b.context();
        assertTrue(stale.close());
        this.log.clear();
        assertFalse(stale.close());
        this.stack.push(b);
        this.log.clear();
        assertFalse(stale.close());
        assertEquals(List.of(), this.log);
        assertEquals(List.of(a, b), this.stack.views());
    }

    @Test
    void sizeDelegatesToStack() {
        RecordingView a = started("A");
        Cmd ignored = this.stack.init();
        ViewContext context = a.context();
        assertEquals(0, context.columns());
        assertEquals(0, context.rows());
        ignored = this.stack.update(new Msg.Input(new ResizeEvent(120, 40)));
        assertEquals(120, context.columns());
        assertEquals(40, context.rows());
        assertEquals(this.stack.columns(), context.columns());
        assertEquals(this.stack.rows(), context.rows());
    }
}
