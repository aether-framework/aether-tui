package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandContextTest {

    @NotNull
    private static ParsedArgs parsed(@NotNull final CommandHandler handler) throws CommandException {
        return Command.named("x").handler(handler).build().parse(List.of());
    }

    @Test
    void executeCallsLeafHandlerWithThis() throws CommandException {
        List<CommandContext> seen = new ArrayList<>();
        Cmd result = Cmd.quit();
        ParsedArgs args = parsed(context -> {
            seen.add(context);
            return result;
        });
        CommandContext.InteractiveInvocation interactive =
                new CommandContext.InteractiveInvocation(args, new ViewStack());
        assertSame(result, interactive.execute());
        PrintStream out = new PrintStream(new ByteArrayOutputStream());
        CommandContext.ProcessInvocation process = new CommandContext.ProcessInvocation(args, out, out);
        assertSame(result, process.execute());
        assertEquals(2, seen.size());
        assertSame(interactive, seen.get(0));
        assertSame(process, seen.get(1));
    }

    @Test
    void nullHandlerResultThrows() throws CommandException {
        ParsedArgs args = parsed(context -> null);
        NullPointerException e = assertThrows(NullPointerException.class,
                () -> new CommandContext.InteractiveInvocation(args, new ViewStack()).execute());
        assertEquals("handler returned null", e.getMessage());
    }

    @Test
    void handlerExceptionPropagates() throws CommandException {
        CommandException failure = new CommandException("no");
        IllegalStateException bug = new IllegalStateException("bug");
        ParsedArgs failing = parsed(context -> {
            throw failure;
        });
        assertSame(failure, assertThrows(CommandException.class,
                () -> new CommandContext.InteractiveInvocation(failing, new ViewStack()).execute()));
        ParsedArgs buggy = parsed(context -> {
            throw bug;
        });
        assertSame(bug, assertThrows(IllegalStateException.class,
                () -> new CommandContext.InteractiveInvocation(buggy, new ViewStack()).execute()));
    }

    @Test
    void exhaustiveSwitchCompiles() throws CommandException {
        ParsedArgs args = parsed(context -> Cmd.none());
        PrintStream out = new PrintStream(new ByteArrayOutputStream());
        List<String> kinds = new ArrayList<>();
        for (CommandContext context : List.of(new CommandContext.ProcessInvocation(args, out, out),
                new CommandContext.InteractiveInvocation(args, new ViewStack()))) {
            kinds.add(switch (context) {
                case CommandContext.ProcessInvocation process -> "process";
                case CommandContext.InteractiveInvocation interactive -> "interactive";
            });
        }
        assertEquals(List.of("process", "interactive"), kinds);
    }

    @Test
    void nullComponentsThrow() throws CommandException {
        ParsedArgs args = parsed(context -> Cmd.none());
        PrintStream out = new PrintStream(new ByteArrayOutputStream());
        assertEquals("args", assertThrows(NullPointerException.class,
                () -> new CommandContext.ProcessInvocation(null, out, out)).getMessage());
        assertEquals("out", assertThrows(NullPointerException.class,
                () -> new CommandContext.ProcessInvocation(args, null, out)).getMessage());
        assertEquals("err", assertThrows(NullPointerException.class,
                () -> new CommandContext.ProcessInvocation(args, out, null)).getMessage());
        assertEquals("args", assertThrows(NullPointerException.class,
                () -> new CommandContext.InteractiveInvocation(null, new ViewStack())).getMessage());
        assertEquals("stack", assertThrows(NullPointerException.class,
                () -> new CommandContext.InteractiveInvocation(args, null)).getMessage());
    }
}
