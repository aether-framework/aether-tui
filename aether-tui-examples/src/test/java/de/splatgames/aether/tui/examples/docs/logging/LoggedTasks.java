package de.splatgames.aether.tui.examples.docs.logging;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Shows how many tasks a file holds, and logs why it cannot be read. */
public final class LoggedTasks implements Program {

    record Loaded(List<String> titles) implements Msg {
    }

    record Failed(Exception reason) implements Msg {
    }

    // @start region="log-to-a-file-failure"
    private static final Logger LOG = Logger.getLogger("tasks");

    private Cmd load() {
        return Cmd.run(() -> Files.readAllLines(file), Loaded::new, Failed::new);
    }

    @Override
    public Cmd update(Msg msg) {
        switch (msg) {
            case Loaded(List<String> titles) -> {
                LOG.info("loaded " + titles.size() + " tasks");
                status = titles.size() + " tasks";
            }
            case Failed(Exception reason) -> {
                LOG.log(Level.WARNING, "cannot load the tasks", reason);
                status = "Cannot load the tasks. Details: tasks.log";
            }
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) -> {
                return Cmd.quit();
            }
            default -> { }
        }
        return Cmd.none();
    }
    // @end

    private static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final Path file;
    private String status = "Loading";

    LoggedTasks(Path file) {
        this.file = file;
    }

    @Override
    public Cmd init() {
        return load();
    }

    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        screen.putString(0, 0, status, style);
    }

    // @start region="log-to-a-file-main"
    public static void main(String[] args) throws IOException {
        logTo("tasks.log");
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new LoggedTasks(Path.of("tasks.txt")));
        }
    }

    /** Takes the console away from java.util.logging and gives it a file. */
    static void logTo(String file) throws IOException {
        FileHandler handler = new FileHandler(file, true);
        handler.setEncoding("UTF-8");
        handler.setFormatter(new SimpleFormatter());
        Logger root = Logger.getLogger("");
        for (Handler console : root.getHandlers()) {
            root.removeHandler(console);
        }
        root.addHandler(handler);
    }
    // @end

    // @start region="log-to-a-file-print"
    /** Runs the program while everything that is printed goes to a file. */
    static void runQuietly(EventLoop loop, Program program, Path file)
            throws IOException {
        PrintStream out = System.out;
        PrintStream err = System.err;
        try (var log = new PrintStream(new FileOutputStream(file.toFile(), true),
                true, StandardCharsets.UTF_8)) {
            System.setOut(log);
            System.setErr(log);
            loop.run(program);
        } finally {
            System.setOut(out);
            System.setErr(err);
        }
    }
    // @end

    // @start region="log-to-a-file-clean"
    /** Replaces line breaks, escape characters, and other control characters. */
    static String oneLine(String text) {
        return text.replaceAll("\\p{Cc}", "?");
    }
    // @end
}
