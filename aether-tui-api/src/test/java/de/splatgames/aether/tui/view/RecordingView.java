package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A view test double that appends "name.callback" to a log shared by all views of a test, so the
 * order of callbacks across views can be asserted. Every callback result, the three declared
 * properties and the render behavior can be replaced; the suppliers run after the log entry, so
 * they may change the stack or return null to provoke the stack's checks.
 */
final class RecordingView implements View {

    @NotNull
    final String name;
    @NotNull
    final List<String> log;
    @NotNull
    final List<Msg> received = new ArrayList<>();
    @Nullable
    ViewContext context;
    boolean modal = true;
    boolean opaque = true;
    @Nullable
    MouseMode mouse = MouseMode.OFF;
    @NotNull
    Supplier<Cmd> enter = Cmd::none;
    @NotNull
    Supplier<Cmd> exit = Cmd::none;
    @NotNull
    Supplier<Cmd> suspend = Cmd::none;
    @NotNull
    Supplier<Cmd> resume = Cmd::none;
    @NotNull
    Function<Msg, DispatchResult> handler = msg -> DispatchResult.ignored();
    @NotNull
    Consumer<ScreenBuffer> renderer = screen -> { };

    RecordingView(@NotNull final String name, @NotNull final List<String> log) {
        this.name = name;
        this.log = log;
    }

    @Override
    @NotNull
    public Cmd onEnter(@NotNull final ViewContext context) {
        this.log.add(this.name + ".onEnter");
        this.context = context;
        return this.enter.get();
    }

    @Override
    @NotNull
    public Cmd onExit() {
        this.log.add(this.name + ".onExit");
        return this.exit.get();
    }

    @Override
    @NotNull
    public Cmd onSuspend() {
        this.log.add(this.name + ".onSuspend");
        return this.suspend.get();
    }

    @Override
    @NotNull
    public Cmd onResume() {
        this.log.add(this.name + ".onResume");
        return this.resume.get();
    }

    @Override
    @NotNull
    public DispatchResult handle(@NotNull final Msg msg) {
        this.log.add(this.name + ".handle");
        this.received.add(msg);
        return this.handler.apply(msg);
    }

    @Override
    public void render(@NotNull final ScreenBuffer screen) {
        this.log.add(this.name + ".render");
        this.renderer.accept(screen);
    }

    @Override
    public boolean isModal() {
        return this.modal;
    }

    @Override
    public boolean isOpaque() {
        return this.opaque;
    }

    @Override
    @Nullable
    public MouseMode mouseMode() {
        return this.mouse;
    }

    @NotNull
    ViewContext context() {
        if (this.context == null) {
            throw new IllegalStateException(this.name + " has not been entered");
        }
        return this.context;
    }
}
