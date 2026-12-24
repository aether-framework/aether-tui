package de.splatgames.aether.tui.examples.docs.background;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Stands for a calculation that keeps a processor busy for long. */
final class LongestTitle implements Program {

    record Calculated(String result) implements Msg { }

    record Failed(Exception cause) implements Msg { }

    private final List<String> titles;
    private String status = "Calculating";

    LongestTitle(List<String> titles) {
        this.titles = List.copyOf(titles);
    }

    // @start region="load-data-in-the-background-calculate"
    private static final ExecutorService CALCULATIONS =
            Executors.newSingleThreadExecutor(
                    Thread.ofPlatform().daemon().factory());

    private Cmd calculate() {
        List<String> copy = List.copyOf(titles);
        return Cmd.run(
                () -> CALCULATIONS.submit(() -> longest(copy)).get(),
                Calculated::new, Failed::new);
    }
    // @end

    static String longest(List<String> titles) {
        if (Thread.currentThread().isVirtual()) {
            throw new IllegalStateException("a calculation needs a platform thread");
        }
        return titles.stream().max(Comparator.comparingInt(String::length)).orElse("");
    }

    @Override
    public Cmd init() {
        return calculate();
    }

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Calculated(String result) -> {
                status = "Longest: " + result;
                yield Cmd.none();
            }
            case Failed(Exception cause) -> {
                status = "Problem: " + cause;
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) -> Cmd.quit();
            default -> Cmd.none();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, status, Style.DEFAULT);
    }
}
