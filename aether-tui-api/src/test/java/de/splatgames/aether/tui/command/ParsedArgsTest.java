package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParsedArgsTest {

    @NotNull
    private static final CommandHandler HANDLER = context -> Cmd.none();
    @NotNull
    private static final OptionSpec.Flag VERBOSE = OptionSpec.flag("-v");
    @NotNull
    private static final OptionSpec.Value<Integer> TIMES =
            OptionSpec.value("--times", Integer::parseInt).withDefault(1);
    @NotNull
    private static final OptionSpec.Repeatable<String> TAG = OptionSpec.repeatable("--tag");
    @NotNull
    private static final PositionalSpec.Rest<String> WORDS = PositionalSpec.rest("words");
    @NotNull
    private static final PositionalSpec.Single<Integer> COUNT =
            PositionalSpec.single("count", Integer::parseInt).withRequired(false);

    @NotNull
    private static final CommandSpec ECHO = Command.named("echo").option(VERBOSE).option(TIMES).option(TAG)
            .positional(COUNT).positional(WORDS).handler(HANDLER).build();

    @Test
    void flagFalseWhenAbsent() throws CommandException {
        assertFalse(ECHO.parse(List.of()).flag(VERBOSE));
        assertTrue(ECHO.parse(List.of("-v")).flag(VERBOSE));
    }

    @Test
    void valueFallsBackToDefault() throws CommandException {
        assertEquals(Optional.of(1), ECHO.parse(List.of()).value(TIMES));
        assertEquals(Optional.of(5), ECHO.parse(List.of("--times=5")).value(TIMES));
        assertEquals(Optional.empty(), ECHO.parse(List.of()).value(COUNT));
        assertEquals(Optional.of(2), ECHO.parse(List.of("2")).value(COUNT));
    }

    @Test
    void valuesUnmodifiable() throws CommandException {
        ParsedArgs args = ECHO.parse(List.of("--tag", "a", "1", "x", "y"));
        assertEquals(List.of("a"), args.values(TAG));
        assertEquals(List.of("x", "y"), args.values(WORDS));
        assertThrows(UnsupportedOperationException.class, () -> args.values(TAG).add("b"));
        assertThrows(UnsupportedOperationException.class, () -> args.values(WORDS).add("z"));
        ParsedArgs empty = ECHO.parse(List.of());
        assertThrows(UnsupportedOperationException.class, () -> empty.values(TAG).add("b"));
        assertThrows(UnsupportedOperationException.class, () -> empty.values(WORDS).add("b"));
        assertThrows(UnsupportedOperationException.class, () -> empty.path().clear());
    }

    @Test
    void undeclaredOptionThrows() throws CommandException {
        ParsedArgs args = ECHO.parse(List.of());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> args.flag(OptionSpec.flag("-q").withAliases("--quiet")));
        assertEquals("option '-q' is not declared by 'echo'", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> args.value(OptionSpec.value("--other")));
        assertThrows(IllegalArgumentException.class, () -> args.values(OptionSpec.repeatable("--other")));
        assertThrows(NullPointerException.class, () -> args.flag(null));
    }

    @Test
    void separatelyBuiltMethodRefSpecThrows() throws CommandException {
        ParsedArgs args = ECHO.parse(List.of());
        OptionSpec.Value<Integer> lookalike = OptionSpec.value("--times", Integer::parseInt).withDefault(1);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> args.value(lookalike));
        assertEquals("option '--times' is not declared by 'echo'", e.getMessage());
        assertEquals(Optional.of(1), args.value(TIMES));
    }

    @Test
    void leafWinsForSharedSpec() throws CommandException {
        CommandSpec add = Command.named("add").option(VERBOSE).handler(HANDLER).build();
        CommandSpec remote = Command.named("remote").option(VERBOSE).option(TIMES).subcommand(add).build();
        ParsedArgs parentOnly = remote.parse(List.of("-v", "--times", "3", "add"));
        assertFalse(parentOnly.flag(VERBOSE));
        assertEquals(Optional.of(3), parentOnly.value(TIMES));
        ParsedArgs leafOnly = remote.parse(List.of("add", "-v"));
        assertTrue(leafOnly.flag(VERBOSE));
        assertEquals(Optional.of(1), leafOnly.value(TIMES));
    }

    @Test
    void undeclaredPositionalThrows() throws CommandException {
        CommandSpec add = Command.named("add").positional(PositionalSpec.single("name")).handler(HANDLER).build();
        CommandSpec remote = Command.named("remote").subcommand(add).build();
        ParsedArgs args = remote.parse(List.of("add", "origin"));
        IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> args.values(PositionalSpec.rest("words")));
        assertEquals("argument <words> is not declared by 'remote add'", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> args.value(PositionalSpec.single("other")));
        assertEquals(Optional.of("origin"), args.value(PositionalSpec.single("name")));
        assertThrows(NullPointerException.class, () -> args.value((PositionalSpec.Single<String>) null));
    }

    @Test
    void pathAndCommandAndHandler() throws CommandException {
        CommandHandler addHandler = context -> Cmd.quit();
        CommandSpec add = Command.named("add").handler(addHandler).build();
        CommandSpec remote = Command.named("remote").subcommand(add).handler(HANDLER).build();
        ParsedArgs args = remote.parse(List.of("add"));
        assertEquals(List.of(remote, add), args.path());
        assertSame(add, args.command());
        assertSame(addHandler, args.handler());
    }

    @Test
    void constructorCopiesAndChecksSlots() {
        CommandSpec quit = Command.named("quit").option(VERBOSE).handler(HANDLER).build();
        Object[] options = {Boolean.TRUE};
        List<Object[]> optionValues = new ArrayList<>();
        optionValues.add(options);
        ParsedArgs args = new ParsedArgs(List.of(quit), optionValues, new Object[0]);
        options[0] = null;
        assertTrue(args.flag(VERBOSE));

        assertThrows(IllegalArgumentException.class, () -> new ParsedArgs(List.of(), List.of(), new Object[0]));
        assertThrows(IllegalArgumentException.class, () -> new ParsedArgs(List.of(quit), List.of(), new Object[0]));
        assertThrows(IllegalArgumentException.class,
                () -> new ParsedArgs(List.of(quit), List.of(new Object[][]{new Object[2]}), new Object[0]));
        assertThrows(IllegalArgumentException.class,
                () -> new ParsedArgs(List.of(quit), List.of(new Object[][]{new Object[1]}), new Object[1]));

        CommandSpec group = Command.named("g").subcommand(quit).build();
        ParsedArgs withoutHandler = new ParsedArgs(List.of(group), List.of(new Object[][]{new Object[0]}),
                new Object[0]);
        assertThrows(NoSuchElementException.class, withoutHandler::handler);
    }
}
