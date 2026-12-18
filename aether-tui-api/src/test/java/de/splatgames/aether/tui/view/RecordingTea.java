package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * A TEA view test double over an integer model that appends "name.method:model" to a log shared
 * with {@link RecordingView}s, so the order of callbacks across views can be asserted. Every method
 * is a replaceable function that runs after the log entry, so a test can change the stack from
 * inside init, route or a hook to provoke the host's re-entrancy handling, or return null to
 * provoke its checks.
 */
final class RecordingTea implements TeaView<Integer, RecordingTea.TestMsg> {

    sealed interface TestMsg extends Msg {

        record Bump() implements TestMsg {
        }

        record Close() implements TestMsg {
        }

        record Loaded(@NotNull String text) implements TestMsg {
        }

        record Tick(@NotNull Instant at) implements TestMsg {
        }
    }

    @NotNull
    final String name;
    @NotNull
    final List<String> log;
    @NotNull
    final List<Msg> routed = new ArrayList<>();
    @NotNull
    final List<TestMsg> updated = new ArrayList<>();
    @Nullable
    ViewContext context;
    boolean modal = true;
    boolean opaque = true;
    @Nullable
    MouseMode mouse = MouseMode.OFF;
    @NotNull
    Function<ViewContext, Next<Integer>> init = context -> Next.of(0);
    @NotNull
    BiFunction<Integer, Msg, Route<TestMsg>> router =
            (model, msg) -> msg instanceof TestMsg own ? Route.update(own) : Route.ignore();
    @NotNull
    BiFunction<Integer, TestMsg, Next<Integer>> updater = (model, msg) -> Next.of(model + 1);
    @NotNull
    Function<Integer, Next<Integer>> suspend = Next::of;
    @NotNull
    Function<Integer, Next<Integer>> resume = Next::of;
    @NotNull
    Function<Integer, Cmd> exit = model -> Cmd.none();
    @NotNull
    BiConsumer<Integer, ScreenBuffer> renderer = (model, screen) -> { };

    RecordingTea(@NotNull final String name, @NotNull final List<String> log) {
        this.name = name;
        this.log = log;
    }

    @Override
    @Nullable
    public Next<Integer> init(@NotNull final ViewContext context) {
        this.log.add(this.name + ".init");
        this.context = context;
        return this.init.apply(context);
    }

    @Override
    @Nullable
    public Route<TestMsg> route(@NotNull final Integer model, @NotNull final Msg msg) {
        this.log.add(this.name + ".route:" + model);
        this.routed.add(msg);
        return this.router.apply(model, msg);
    }

    @Override
    @Nullable
    public Next<Integer> update(@NotNull final Integer model, @NotNull final TestMsg msg) {
        this.log.add(this.name + ".update:" + model);
        this.updated.add(msg);
        return this.updater.apply(model, msg);
    }

    @Override
    public void render(@NotNull final Integer model, @NotNull final ScreenBuffer screen) {
        this.log.add(this.name + ".render:" + model);
        this.renderer.accept(model, screen);
    }

    @Override
    @Nullable
    public Next<Integer> onSuspend(@NotNull final Integer model) {
        this.log.add(this.name + ".onSuspend:" + model);
        return this.suspend.apply(model);
    }

    @Override
    @Nullable
    public Next<Integer> onResume(@NotNull final Integer model) {
        this.log.add(this.name + ".onResume:" + model);
        return this.resume.apply(model);
    }

    @Override
    @Nullable
    public Cmd onExit(@NotNull final Integer model) {
        this.log.add(this.name + ".onExit:" + model);
        return this.exit.apply(model);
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
            throw new IllegalStateException(this.name + " has not been initialized");
        }
        return this.context;
    }
}
