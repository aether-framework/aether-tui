package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandTest {

    @NotNull
    private static final CommandHandler HANDLER = context -> Cmd.none();

    @Test
    void buildsSpec() {
        OptionSpec.Flag json = OptionSpec.flag("--json");
        PositionalSpec.Single<String> key = PositionalSpec.single("key");
        CommandSpec spec = Command.named("config").alias("cfg").alias("settings").description("first")
                .description("Show config").option(json).positional(key).handler(context -> Cmd.quit())
                .handler(HANDLER).build();
        assertEquals(new CommandSpec("config", List.of("cfg", "settings"), "Show config", List.of(json),
                List.of(key), List.of(), Optional.of(HANDLER)), spec);

        CommandSpec sub = Command.named("add").handler(HANDLER).build();
        CommandSpec group = Command.named("remote").subcommand(sub).build();
        assertEquals(List.of(sub), group.subcommands());
        assertEquals(Optional.empty(), group.handler());
        assertEquals("", group.description());
    }

    @Test
    void fluentMethodsReturnThis() {
        Command builder = Command.named("x");
        assertSame(builder, builder.alias("y"));
        assertSame(builder, builder.description("d"));
        assertSame(builder, builder.option(OptionSpec.flag("-a")));
        assertSame(builder, builder.positional(PositionalSpec.single("a")));
        assertSame(builder, builder.handler(HANDLER));
        Command group = Command.named("g");
        assertSame(group, group.subcommand(Command.named("h").handler(HANDLER).build()));
    }

    @Test
    void nullArgumentsThrowImmediately() {
        Command builder = Command.named("x");
        assertEquals("name", assertThrows(NullPointerException.class, () -> Command.named(null)).getMessage());
        assertEquals("alias", assertThrows(NullPointerException.class, () -> builder.alias(null)).getMessage());
        assertEquals("description",
                assertThrows(NullPointerException.class, () -> builder.description(null)).getMessage());
        assertEquals("option", assertThrows(NullPointerException.class, () -> builder.option(null)).getMessage());
        assertEquals("positional",
                assertThrows(NullPointerException.class, () -> builder.positional(null)).getMessage());
        assertEquals("subcommand",
                assertThrows(NullPointerException.class, () -> builder.subcommand(null)).getMessage());
        assertEquals("handler", assertThrows(NullPointerException.class, () -> builder.handler(null)).getMessage());
    }

    @Test
    void validationHappensAtBuild() {
        Command invalidName = Command.named("").handler(HANDLER);
        assertEquals("invalid command name: ''",
                assertThrows(IllegalArgumentException.class, invalidName::build).getMessage());
        Command noHandler = Command.named("x");
        assertEquals("command 'x' has neither a handler nor subcommands",
                assertThrows(IllegalArgumentException.class, noHandler::build).getMessage());
        Command duplicate = Command.named("x").handler(HANDLER).option(OptionSpec.flag("-a"))
                .option(OptionSpec.flag("-a"));
        assertThrows(IllegalArgumentException.class, duplicate::build);
    }

    @Test
    void builderReusableAfterBuild() {
        Command builder = Command.named("status").handler(HANDLER);
        CommandSpec first = builder.build();
        CommandSpec second = builder.build();
        assertEquals(first, second);
        CommandSpec aliased = builder.alias("st").build();
        assertEquals(List.of("st"), aliased.aliases());
    }

    @Test
    void laterChangesDoNotAffectBuiltSpec() {
        Command builder = Command.named("status").handler(HANDLER);
        CommandSpec built = builder.build();
        builder.alias("st").description("changed").option(OptionSpec.flag("-v")).positional(PositionalSpec.rest("x"))
                .handler(context -> Cmd.quit());
        assertEquals(List.of(), built.aliases());
        assertEquals("", built.description());
        assertEquals(List.of(), built.options());
        assertEquals(List.of(), built.positionals());
        assertEquals(Optional.of(HANDLER), built.handler());
        assertNotEquals(built, builder.build());
    }
}
