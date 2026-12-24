package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TasksCliTest {

    // @start region="run-commands-from-the-shell-test"
    @TempDir
    Path folder;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int tasks(String... args) {
        return TasksCli.run(folder.resolve("tasks.txt"), List.of(args),
                new PrintStream(out, true, UTF_8),
                new PrintStream(err, true, UTF_8));
    }

    @Test
    void anUnknownNumberIsAnError() {
        assertEquals(0, tasks("add", "Buy", "milk"));
        assertEquals(2, tasks("done", "7"));
        assertTrue(err.toString(UTF_8).startsWith("error: there is no task 7"));
    }
    // @end

    @Test
    void addDoneAndListKeepTheFile() throws IOException {
        assertEquals(0, tasks("add", "Buy", "milk"));
        assertEquals(0, tasks("add", "Call Ada"));
        assertEquals(0, tasks("done", "1"));
        assertEquals(0, tasks("list"));
        assertEquals(Screens.expected("commands/shell-output.txt"), printed(out));
        assertEquals("", printed(err));
        assertEquals("[x] Buy milk\n[ ] Call Ada\n", printed(Files.readString(folder.resolve("tasks.txt"))));
        out.reset();
        assertEquals(0, tasks("list", "--open"));
        assertEquals("2 [ ] Call Ada\n", printed(out));
    }

    @Test
    void errorsGoToTheSecondStream() throws IOException {
        assertEquals(2, tasks("done", "x"));
        assertEquals(Screens.expected("commands/shell-error.txt"), printed(err));
        assertEquals("", printed(out));
        assertFalse(Files.exists(folder.resolve("tasks.txt")));
    }

    @Test
    void anEmptyTitleIsRefused() {
        assertEquals(2, tasks("add", " "));
        assertTrue(printed(err).startsWith("error: the title is empty\n"));
        assertFalse(Files.exists(folder.resolve("tasks.txt")));
    }

    @Test
    void aFileThatCannotBeReadIsAnError() throws IOException {
        Files.createDirectory(folder.resolve("tasks.txt"));
        assertEquals(1, tasks("list"));
        assertTrue(printed(err).startsWith("error: cannot read or write "));
    }

    @Test
    void aListFromSomebodyElseStaysOneLineForEachTask() throws IOException {
        Files.writeString(folder.resolve("tasks.txt"), "[ ] Buy\tmilk\u001b[2J\n");
        assertEquals(0, tasks("list"));
        assertEquals("1 [ ] Buy\uFFFDmilk\uFFFD[2J\n", printed(out));
    }

    @Test
    void importReadsAtOnce() throws IOException {
        Path file = Files.writeString(folder.resolve("more.txt"), "Pay the rent\nCall Ada\n");
        assertEquals(0, tasks("import", file.toString()));
        assertEquals("2 tasks added\n", printed(out));
        assertEquals(2, tasks("import", folder.resolve("missing.txt").toString()));
        assertTrue(printed(err).startsWith("error: cannot read "));
    }

    @Test
    void helpFromTheShell() throws Exception {
        CommandRegistry registry = withHelp();
        assertEquals(Screens.expected("commands/help-overview.txt"), help(registry, "help"));
        assertEquals(Screens.expected("commands/help-overview.txt"), help(registry, "--help"));
        assertEquals(Screens.expected("commands/help-done.txt"), help(registry, "done", "--help"));
        assertEquals(Screens.expected("commands/help-done.txt"), help(registry, "done", "3", "--help"));
        assertEquals(Screens.expected("commands/help-done.txt"), help(registry, "help", "done"));
        assertEquals("Usage: tag add <name>\n\nAdd a tag\n\nArguments:\n  <name>\n",
                help(registry, "tag", "add", "--help"));
        assertTrue(help(registry, "ls", "--open", "--help").startsWith("Usage: list [options]\n"));
        assertEquals("added: --help\n", help(registry, "add", "--", "--help"));
        List<String> plans = new ArrayList<>();
        registry.register(PlanCommand.create(plans::add));
        assertEquals("", help(registry, "plan", "--tag", "--help", "milk"));
        assertEquals("milk, 15 minutes, any day, last, tags [--help]", plans.getFirst());
        assertTrue(help(registry, "plan", "--tag", "home", "--help").startsWith("Usage: plan "));
        assertEquals("unknown command 'frob'",
                assertThrows(CommandException.class, () -> help(registry, "frob", "--help")).getMessage());
        assertEquals("unknown subcommand 'home' for 'tag'",
                assertThrows(CommandException.class, () -> help(registry, "help", "tag", "home")).getMessage());
        assertEquals("unknown option '--help' for 'done'", assertThrows(CommandException.class,
                () -> registry.parse(List.of("done", "--help"))).getMessage());
    }

    @Test
    @EnabledOnOs(value = OS.LINUX,
            disabledReason = "the message holds an errno of Linux, and Windows opens the console itself")
    void withoutATerminalAndWithoutArgumentsItSaysWhatToDo() throws Exception {
        assertEquals(Screens.expected("commands/no-terminal.txt"), runMain(2));
    }

    @Test
    void aFileThatCannotBeReadEndsTheScreenWithAnError() throws Exception {
        Files.createDirectory(folder.resolve("tasks.txt"));
        String printed = printed(runMain(1));
        assertTrue(printed.startsWith("error: java."), printed);
        assertEquals(1, printed.lines().count(), printed);
    }

    private String runMain(int status) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process process = new ProcessBuilder(java, "--enable-native-access=ALL-UNNAMED",
                "-cp", System.getProperty("java.class.path"), TasksMain.class.getName())
                .directory(folder.toFile()).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String printed = new String(process.getInputStream().readAllBytes(), UTF_8);
        assertEquals(status, process.waitFor());
        return printed;
    }

    static CommandRegistry withHelp() {
        CommandRegistry registry = new TaskCommands(new TaskStore(), line -> { }).registry();
        registry.register(TagCommand.create(Set.of()));
        // @start region="show-help-register"
        registry.register(HelpCommand.create(registry));
        // @end
        return registry;
    }

    private String help(CommandRegistry registry, String... args) throws CommandException {
        out.reset();
        PrintStream shell = new PrintStream(out, true, UTF_8);
        List<String> words = HelpCommand.helpFirst(registry, List.of(args));
        assertEquals(Cmd.none(), registry.execute(words, shell, shell));
        return printed(out);
    }

    private static String printed(ByteArrayOutputStream stream) {
        return printed(stream.toString(UTF_8));
    }

    private static String printed(String text) {
        return text.replace(System.lineSeparator(), "\n");
    }
}
