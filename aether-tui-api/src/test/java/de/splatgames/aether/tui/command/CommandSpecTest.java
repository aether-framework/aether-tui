package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandSpecTest {

    @NotNull
    private static final Optional<CommandHandler> HANDLER = Optional.of(context -> Cmd.none());

    @NotNull
    private static CommandSpec spec(@NotNull final String name, @NotNull final List<String> aliases,
                                    @NotNull final List<OptionSpec> options,
                                    @NotNull final List<PositionalSpec> positionals,
                                    @NotNull final List<CommandSpec> subcommands,
                                    @NotNull final Optional<CommandHandler> handler) {
        return new CommandSpec(name, aliases, "", options, positionals, subcommands, handler);
    }

    @NotNull
    private static CommandSpec leaf(@NotNull final String name, @NotNull final String... aliases) {
        return spec(name, List.of(aliases), List.of(), List.of(), List.of(), HANDLER);
    }

    @NotNull
    private static String message(@NotNull final Runnable action) {
        return assertThrows(IllegalArgumentException.class, action::run).getMessage();
    }

    @Test
    void handlerOrSubcommandsRequired() {
        assertEquals("command 'x' has neither a handler nor subcommands",
                message(() -> spec("x", List.of(), List.of(), List.of(), List.of(), Optional.empty())));
        CommandSpec group = spec("group", List.of(), List.of(), List.of(), List.of(leaf("a")), Optional.empty());
        assertTrue(group.handler().isEmpty());
    }

    @Test
    void argumentsAndSubcommandsExclusive() {
        assertEquals("command 'x' cannot have both arguments and subcommands",
                message(() -> spec("x", List.of(), List.of(), List.of(PositionalSpec.single("a")),
                        List.of(leaf("sub")), HANDLER)));
    }

    @Test
    void requiredAfterOptionalThrows() {
        assertEquals("required argument <b> follows optional argument <a> in 'x'",
                message(() -> spec("x", List.of(), List.of(),
                        List.of(PositionalSpec.single("a").withRequired(false), PositionalSpec.single("b")),
                        List.of(), HANDLER)));
        assertEquals("required argument <c> follows optional argument <a> in 'x'",
                message(() -> spec("x", List.of(), List.of(),
                        List.of(PositionalSpec.single("a").withDefault("d"),
                                PositionalSpec.single("b").withRequired(false), PositionalSpec.single("c")),
                        List.of(), HANDLER)));
        CommandSpec valid = spec("x", List.of(), List.of(),
                List.of(PositionalSpec.single("a"), PositionalSpec.single("b").withRequired(false),
                        PositionalSpec.rest("c").withRequired(true)), List.of(), HANDLER);
        assertEquals(3, valid.positionals().size());
    }

    @Test
    void restMustBeLast() {
        assertEquals("argument <a> must be the last in 'x'",
                message(() -> spec("x", List.of(), List.of(),
                        List.of(PositionalSpec.rest("a"), PositionalSpec.single("b")), List.of(), HANDLER)));
        assertEquals("argument <a> must be the last in 'x'",
                message(() -> spec("x", List.of(), List.of(),
                        List.of(PositionalSpec.rest("a"), PositionalSpec.rest("b")), List.of(), HANDLER)));
    }

    @Test
    void duplicateOptionNameAcrossOptionsThrows() {
        assertEquals("duplicate option name: '--json' in 'x'",
                message(() -> spec("x", List.of(),
                        List.of(OptionSpec.flag("-j").withAliases("--json"), OptionSpec.value("--json")),
                        List.of(), List.of(), HANDLER)));
    }

    @Test
    void duplicateLabelThrows() {
        assertEquals("duplicate argument label: <a> in 'x'",
                message(() -> spec("x", List.of(), List.of(),
                        List.of(PositionalSpec.single("a"), PositionalSpec.rest("a")), List.of(), HANDLER)));
    }

    @Test
    void duplicateSubcommandNamesThrow() {
        assertEquals("duplicate subcommand name: 'b' in 'x'",
                message(() -> spec("x", List.of(), List.of(), List.of(), List.of(leaf("a", "b"), leaf("b")),
                        Optional.empty())));
    }

    @Test
    void aliasEqualToNameThrows() {
        assertEquals("duplicate command name: 'x'", message(() -> leaf("x", "x")));
        assertEquals("duplicate command name: 'y'", message(() -> leaf("x", "y", "y")));
        assertEquals("invalid command name: '-y'", message(() -> leaf("x", "-y")));
        assertEquals("invalid command name: 'a b'", message(() -> leaf("a b")));
    }

    @Test
    void checksRunInOrder() {
        assertEquals("invalid command name: ''", message(() -> spec("", List.of(), List.of(),
                List.of(PositionalSpec.single("a")), List.of(leaf("s")), Optional.empty())));
        assertEquals("command 'x' cannot have both arguments and subcommands", message(() -> spec("x", List.of(),
                List.of(), List.of(PositionalSpec.single("a")), List.of(leaf("s"), leaf("s")), Optional.empty())));
    }

    @Test
    void nullComponentsThrow() {
        assertEquals("name", assertThrows(NullPointerException.class,
                () -> spec(null, List.of(), List.of(), List.of(), List.of(), HANDLER)).getMessage());
        assertEquals("handler", assertThrows(NullPointerException.class,
                () -> spec("x", List.of(), List.of(), List.of(), List.of(), null)).getMessage());
        List<OptionSpec> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> spec("x", List.of(), withNull, List.of(), List.of(), HANDLER));
    }

    @Test
    void lookups() {
        OptionSpec.Flag json = OptionSpec.flag("-j").withAliases("--json");
        CommandSpec add = leaf("add", "a");
        CommandSpec group = spec("remote", List.of(), List.of(json), List.of(), List.of(add), Optional.empty());
        assertEquals(Optional.of(json), group.option("-j"));
        assertEquals(Optional.of(json), group.option("--json"));
        assertEquals(Optional.empty(), group.option("--js"));
        assertEquals(Optional.of(add), group.subcommand("add"));
        assertEquals(Optional.of(add), group.subcommand("a"));
        assertEquals(Optional.empty(), group.subcommand("Add"));
        assertEquals(Optional.empty(), add.option("-j"));
        assertTrue(add.hasName("a"));
        assertFalse(add.hasName("remote"));
        assertThrows(NullPointerException.class, () -> group.option(null));
        assertThrows(NullPointerException.class, () -> group.subcommand(null));
        assertThrows(NullPointerException.class, () -> group.hasName(null));
    }

    @Test
    void namesListsNameThenAliases() {
        CommandSpec spec = leaf("config", "cfg", "settings");
        assertEquals(List.of("config", "cfg", "settings"), spec.names());
        assertThrows(UnsupportedOperationException.class, () -> spec.names().add("x"));
    }

    @Test
    void listsAreCopiedAndUnmodifiable() {
        List<String> aliases = new ArrayList<>(List.of("cfg"));
        CommandSpec spec = spec("config", aliases, List.of(), List.of(), List.of(), HANDLER);
        aliases.add("other");
        assertEquals(List.of("cfg"), spec.aliases());
        assertThrows(UnsupportedOperationException.class, () -> spec.aliases().add("x"));
        assertThrows(UnsupportedOperationException.class, () -> spec.options().clear());
    }
}
