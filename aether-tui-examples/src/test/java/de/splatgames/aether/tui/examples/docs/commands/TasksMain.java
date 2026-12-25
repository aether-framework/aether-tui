package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.examples.docs.untrusted.PlainText;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.ViewStack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public final class TasksMain {

    // @start region="add-an-interactive-mode-main"
    private static final Path FILE = Path.of("tasks.txt");

    public static void main(String[] args) {
        int status;
        try {
            status = args.length > 0
                    ? TasksCli.run(FILE, List.of(args), System.out, System.err)
                    : openScreen();
        } catch (IOException e) {
            System.err.println(
                    "error: " + PlainText.clean(e.toString(), 200));
            status = 1;
        }
        System.exit(status);
    }
    // @end

    // @start region="add-an-interactive-mode-screen"
    private static int openScreen() throws IOException {
        TaskStore tasks = TaskStore.load(FILE);
        ViewStack stack = new ViewStack();
        stack.push(new TasksView(tasks));
        Terminal terminal;
        try {
            terminal = Terminal.open();
        } catch (IOException e) {
            System.err.println("error: no terminal for the screen: "
                    + PlainText.clean(e.getMessage(), 200));
            System.err.println(
                    "Name a command instead, such as: tasks list");
            return 2;
        }
        try (terminal; EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
        tasks.saveIfChanged(FILE);
        long open = tasks.all().stream()
                .filter(task -> !task.done())
                .count();
        System.out.println(open + " open tasks");
        return 0;
    }
    // @end
}
