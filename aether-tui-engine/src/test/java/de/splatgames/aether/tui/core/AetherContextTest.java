package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AetherContextTest {

    @NotNull
    private final AetherContext dark =
            new AetherContext(new TerminalCapabilities(ColorDepth.TRUE_COLOR), Theme.dark());
    @NotNull
    private final AetherContext light =
            new AetherContext(new TerminalCapabilities(ColorDepth.NONE), Theme.light());

    @Test
    void rejectsNullComponents() {
        NullPointerException capabilities = assertThrows(NullPointerException.class,
                () -> new AetherContext(null, Theme.dark()));
        assertEquals("capabilities", capabilities.getMessage());
        NullPointerException theme = assertThrows(NullPointerException.class,
                () -> new AetherContext(new TerminalCapabilities(ColorDepth.NONE), null));
        assertEquals("theme", theme.getMessage());
        NullPointerException run = assertThrows(NullPointerException.class, () -> this.dark.run(null));
        assertEquals("operation", run.getMessage());
        NullPointerException call = assertThrows(NullPointerException.class, () -> this.dark.call(null));
        assertEquals("operation", call.getMessage());
    }

    @Test
    void currentUnboundThrowsIllegalState() {
        IllegalStateException e = assertThrows(IllegalStateException.class, AetherContext::current);
        assertEquals("no AetherContext is bound to the current thread", e.getMessage());
    }

    @Test
    void findUnboundIsEmpty() {
        assertEquals(Optional.empty(), AetherContext.find());
    }

    @Test
    void runBindsForDuration() {
        AtomicReference<AetherContext> seen = new AtomicReference<>();
        AtomicReference<Optional<AetherContext>> found = new AtomicReference<>();
        this.dark.run(() -> {
            seen.set(AetherContext.current());
            found.set(AetherContext.find());
        });
        assertSame(this.dark, seen.get());
        assertEquals(Optional.of(this.dark), found.get());
        assertEquals(Optional.empty(), AetherContext.find());
        assertThrows(IllegalStateException.class, AetherContext::current);
    }

    @Test
    void runUnbindsAfterException() {
        IllegalArgumentException thrown = new IllegalArgumentException("boom");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.dark.run(() -> {
            throw thrown;
        }));
        assertSame(thrown, e);
        assertEquals(Optional.empty(), AetherContext.find());
    }

    @SuppressWarnings("ReferenceEquality")
    @Test
    void callReturnsValue() {
        String value = this.dark.call(() -> AetherContext.current() == this.dark ? "dark" : "other");
        assertEquals("dark", value);
        assertNull(this.dark.call(() -> null));
        assertEquals(Optional.empty(), AetherContext.find());
    }

    @Test
    void callPropagatesCheckedException() {
        IOException failure = new IOException("io");
        IOException e = assertThrows(IOException.class, () -> this.dark.<String, IOException>call(() -> {
            throw failure;
        }));
        assertSame(failure, e);
        assertEquals(Optional.empty(), AetherContext.find());
    }

    @Test
    void nestedBindingRestoresOuter() {
        AtomicReference<AetherContext> inner = new AtomicReference<>();
        AtomicReference<AetherContext> afterInner = new AtomicReference<>();
        this.dark.run(() -> {
            this.light.run(() -> inner.set(AetherContext.current()));
            afterInner.set(AetherContext.current());
        });
        assertSame(this.light, inner.get());
        assertSame(this.dark, afterInner.get());
    }

    @Test
    void plainChildThreadDoesNotInherit() {
        AtomicReference<Optional<AetherContext>> virtualChild = new AtomicReference<>();
        AtomicReference<Optional<AetherContext>> platformChild = new AtomicReference<>();
        this.dark.run(() -> {
            Thread virtual = Thread.ofVirtual().start(() -> virtualChild.set(AetherContext.find()));
            Thread platform = Thread.ofPlatform().start(() -> platformChild.set(AetherContext.find()));
            try {
                assertTrue(virtual.join(Duration.ofMinutes(2)));
                assertTrue(platform.join(Duration.ofMinutes(2)));
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        });
        assertEquals(Optional.empty(), virtualChild.get());
        assertEquals(Optional.empty(), platformChild.get());
    }
}
