package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandExceptionTest {

    @NotNull
    private static final CommandSpec QUIT = Command.named("quit").handler(context -> Cmd.quit()).build();

    @Test
    void pathEmptyByDefault() {
        CommandException plain = new CommandException("nothing to undo");
        assertEquals("nothing to undo", plain.getMessage());
        assertEquals(List.of(), plain.path());
        assertNull(plain.getCause());
        assertEquals(List.of(), new CommandException("x", new IllegalStateException()).path());
    }

    @Test
    void pathCopied() {
        List<CommandSpec> path = new ArrayList<>(List.of(QUIT));
        CommandException e = new CommandException("failed", path);
        path.clear();
        assertEquals(List.of(QUIT), e.path());
        assertThrows(UnsupportedOperationException.class, () -> e.path().add(QUIT));
    }

    @Test
    void causeKept() {
        IllegalStateException cause = new IllegalStateException("io");
        assertSame(cause, new CommandException("cannot read", cause).getCause());
        CommandException withPath = new CommandException("bad", List.of(QUIT), cause);
        assertSame(cause, withPath.getCause());
        assertEquals(List.of(QUIT), withPath.path());
    }

    @Test
    void nullArgumentsThrow() {
        assertEquals("message", assertThrows(NullPointerException.class,
                () -> new CommandException((String) null)).getMessage());
        assertEquals("cause", assertThrows(NullPointerException.class,
                () -> new CommandException("m", (Throwable) null)).getMessage());
        assertEquals("path", assertThrows(NullPointerException.class,
                () -> new CommandException("m", (List<CommandSpec>) null)).getMessage());
        List<CommandSpec> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> new CommandException("m", withNull));
        assertThrows(NullPointerException.class, () -> new CommandException("m", List.of(QUIT), null));
    }

    @Test
    void pathEmptyAfterSerialization() throws IOException, ClassNotFoundException {
        CommandException original = new CommandException("failed", List.of(QUIT));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(original);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            CommandException copy = (CommandException) in.readObject();
            assertEquals("failed", copy.getMessage());
            assertEquals(List.of(), copy.path());
        }
    }
}
