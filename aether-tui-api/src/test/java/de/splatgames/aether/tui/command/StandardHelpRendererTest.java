package de.splatgames.aether.tui.command;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StandardHelpRendererTest {

    @NotNull
    private static final CommandHandler NONE = context -> Cmd.none();
    @NotNull
    private static final HelpRenderer RENDERER = HelpRenderer.standard();

    @NotNull
    private static CommandSpec configSpec() {
        return Command.named("config").alias("cfg").description("Show or edit configuration")
                .positional(PositionalSpec.single("key").withDescription("the key"))
                .positional(PositionalSpec.single("value").withDescription("the new value").withRequired(false))
                .option(OptionSpec.flag("-j").withAliases("--json").withDescription("machine-readable output"))
                .option(OptionSpec.value("--scope").withDescription("where to write").withDefault("user"))
                .handler(NONE).build();
    }

    @NotNull
    private static CommandSpec remote() {
        CommandSpec add = Command.named("add").description("Add a remote")
                .positional(PositionalSpec.single("name").withDescription("the remote name")).handler(NONE).build();
        CommandSpec remove = Command.named("remove").alias("rm").description("Remove a remote")
                .positional(PositionalSpec.single("name")).handler(NONE).build();
        return Command.named("remote").description("Manage remotes")
                .option(OptionSpec.flag("--verbose").withDescription("more output"))
                .subcommand(add).subcommand(remove).build();
    }

    @NotNull
    private static HelpText.Span span(@NotNull final String text, @NotNull final HelpText.Role role) {
        return new HelpText.Span(text, role);
    }

    @Test
    void workedExample() {
        assertEquals("""
                Usage: config [options] <key> [<value>]

                Show or edit configuration

                Aliases: cfg

                Arguments:
                  <key>    the key
                  <value>  the new value

                Options:
                  -j, --json       machine-readable output
                  --scope <scope>  where to write (default: user)
                """, RENDERER.renderCommand(List.of(configSpec())).plainText());
    }

    @Test
    void rolesOfUsageParts() {
        HelpText help = RENDERER.renderCommand(List.of(configSpec()));
        assertEquals(List.of(span("Usage:", HelpText.Role.HEADING), span(" ", HelpText.Role.TEXT),
                span("config", HelpText.Role.COMMAND), span(" [options]", HelpText.Role.TEXT),
                span(" ", HelpText.Role.TEXT), span("<key>", HelpText.Role.ARGUMENT),
                span(" ", HelpText.Role.TEXT), span("[<value>]", HelpText.Role.ARGUMENT)),
                help.lines().getFirst().spans());
        assertEquals(List.of(span("Aliases:", HelpText.Role.HEADING), span(" ", HelpText.Role.TEXT),
                span("cfg", HelpText.Role.COMMAND)), help.lines().get(4).spans());
        assertEquals(List.of(span("Options:", HelpText.Role.HEADING)), help.lines().get(10).spans());
        assertEquals(List.of(span("  ", HelpText.Role.TEXT), span("-j", HelpText.Role.OPTION),
                span(", ", HelpText.Role.TEXT), span("--json", HelpText.Role.OPTION),
                span("       ", HelpText.Role.TEXT), span("machine-readable output", HelpText.Role.TEXT)),
                help.lines().get(11).spans());
        assertEquals(List.of(span("  ", HelpText.Role.TEXT), span("--scope", HelpText.Role.OPTION),
                span(" ", HelpText.Role.TEXT), span("<scope>", HelpText.Role.ARGUMENT),
                span("  ", HelpText.Role.TEXT), span("where to write (default: user)", HelpText.Role.TEXT)),
                help.lines().get(12).spans());
        assertEquals(List.of(), help.lines().get(1).spans());
    }

    @Test
    void subcommandPathSynopsis() {
        CommandSpec remote = remote();
        CommandSpec add = remote.subcommand("add").orElseThrow();
        assertEquals("""
                Usage: remote add <name>

                Add a remote

                Arguments:
                  <name>  the remote name
                """, RENDERER.renderCommand(List.of(remote, add)).plainText());
        assertEquals(span("remote add", HelpText.Role.COMMAND),
                RENDERER.renderCommand(List.of(remote, add)).lines().getFirst().spans().get(2));
    }

    @Test
    void parentWithSubcommands() {
        assertEquals("""
                Usage: remote [options] <command>

                Manage remotes

                Options:
                  --verbose  more output

                Commands:
                  add         Add a remote
                  remove, rm  Remove a remote
                """, RENDERER.renderCommand(List.of(remote())).plainText());
    }

    @Test
    void restAndOptionalSynopsisForms() {
        CommandSpec optionalRest = Command.named("x").positional(PositionalSpec.single("a"))
                .positional(PositionalSpec.single("b").withRequired(false)).positional(PositionalSpec.rest("c"))
                .handler(NONE).build();
        assertEquals("""
                Usage: x <a> [<b>] [<c>...]

                Arguments:
                  <a>
                  <b>
                  <c>...
                """, RENDERER.renderCommand(List.of(optionalRest)).plainText());
        CommandSpec requiredRest = Command.named("y").positional(PositionalSpec.single("a"))
                .positional(PositionalSpec.rest("c").withRequired(true)).handler(NONE).build();
        assertEquals("Usage: y <a> <c>...", RENDERER.renderCommand(List.of(requiredRest)).lines().getFirst().text());
        CommandSpec bare = Command.named("quit").handler(NONE).build();
        assertEquals("Usage: quit\n", RENDERER.renderCommand(List.of(bare)).plainText());
    }

    @Test
    void requiredAndRepeatableSuffixes() {
        CommandSpec spec = Command.named("x")
                .option(OptionSpec.value("--user").withDescription("who").withRequired(true))
                .option(OptionSpec.repeatable("--tag"))
                .option(OptionSpec.value("--level", Integer::parseInt).withDefault(3))
                .option(OptionSpec.flag("-q"))
                .positional(PositionalSpec.single("branch").withDescription("the branch").withDefault("main"))
                .handler(NONE).build();
        assertEquals("""
                Usage: x [options] [<branch>]

                Arguments:
                  <branch>  the branch (default: main)

                Options:
                  --user <user>    who (required)
                  --tag <tag>      (repeatable)
                  --level <level>  (default: 3)
                  -q
                """, RENDERER.renderCommand(List.of(spec)).plainText());
    }

    @Test
    void suffixReplacesEmptyLastLine() {
        CommandSpec spec = Command.named("x")
                .option(OptionSpec.value("--user").withDescription("who\n").withRequired(true))
                .handler(NONE).build();
        assertEquals("""
                Usage: x [options]

                Options:
                  --user <user>  who
                                 (required)
                """, RENDERER.renderCommand(List.of(spec)).plainText());
    }

    @Test
    void multiLineDescriptionAlignment() {
        CommandSpec spec = Command.named("x").description("Line one\r\n\nLine three")
                .option(OptionSpec.flag("-j").withDescription("json"))
                .option(OptionSpec.value("--scope").withDescription("where to write\r\nsecond line")
                        .withDefault("user"))
                .handler(NONE).build();
        assertEquals("""
                Usage: x [options]

                Line one

                Line three

                Options:
                  -j               json
                  --scope <scope>  where to write
                                   second line (default: user)
                """, RENDERER.renderCommand(List.of(spec)).plainText());
    }

    @Test
    void noTrailingSpacesWithoutDescription() {
        CommandSpec spec = Command.named("x").positional(PositionalSpec.single("a"))
                .positional(PositionalSpec.single("bb").withDescription("x\n\ny")).handler(NONE).build();
        HelpText help = RENDERER.renderCommand(List.of(spec));
        assertEquals("""
                Usage: x <a> <bb>

                Arguments:
                  <a>
                  <bb>  x

                        y
                """, help.plainText());
        for (HelpText.Line line : help.lines()) {
            assertFalse(line.text().endsWith(" "), line.text());
        }
    }

    @Test
    void wideCharacterAlignment() {
        CommandSpec japanese = Command.named("日本").description("Japan").handler(NONE).build();
        CommandSpec letters = Command.named("abcde").description("letters").handler(NONE).build();
        assertEquals("""
                Commands:
                  日本   Japan
                  abcde  letters
                """, RENDERER.renderOverview(List.of(japanese, letters)).plainText());
    }

    @Test
    void invalidPathThrows() {
        CommandSpec remote = remote();
        assertEquals("path is empty",
                assertThrows(IllegalArgumentException.class, () -> RENDERER.renderCommand(List.of())).getMessage());
        assertEquals("'config' is not a subcommand of 'remote'", assertThrows(IllegalArgumentException.class,
                () -> RENDERER.renderCommand(List.of(remote, configSpec()))).getMessage());
        assertThrows(NullPointerException.class, () -> RENDERER.renderCommand(null));
        List<CommandSpec> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> RENDERER.renderCommand(withNull));
        assertThrows(NullPointerException.class, () -> RENDERER.renderOverview(null));
        assertThrows(NullPointerException.class, () -> RENDERER.renderOverview(withNull));
    }

    @Test
    void emptyOverview() {
        HelpText help = RENDERER.renderOverview(List.of());
        assertEquals(List.of(), help.lines());
        assertEquals("", help.plainText());
    }

    @Test
    void overviewListsNamesAndAliases() {
        CommandSpec config = Command.named("config").alias("cfg").description("Show or edit configuration\nmore")
                .handler(NONE).build();
        CommandSpec quit = Command.named("quit").description("Leave").handler(NONE).build();
        HelpText help = RENDERER.renderOverview(List.of(config, quit));
        assertEquals("""
                Commands:
                  config, cfg  Show or edit configuration
                               more
                  quit         Leave
                """, help.plainText());
        assertEquals(List.of(span("  ", HelpText.Role.TEXT), span("config", HelpText.Role.COMMAND),
                span(", ", HelpText.Role.TEXT), span("cfg", HelpText.Role.COMMAND), span("  ", HelpText.Role.TEXT),
                span("Show or edit configuration", HelpText.Role.TEXT)), help.lines().get(1).spans());
    }

    @Test
    void defaultValueWithLineBreakIsSplit() {
        CommandSpec option = Command.named("x")
                .option(OptionSpec.value("--sep").withDefault("a\nb"))
                .handler(NONE).build();
        assertEquals("""
                Usage: x [options]

                Options:
                  --sep <sep>  (default: a
                               b)
                """, RENDERER.renderCommand(List.of(option)).plainText());
        CommandSpec positional = Command.named("y")
                .positional(PositionalSpec.single("branch").withDefault("main\nfallback"))
                .handler(NONE).build();
        assertEquals("""
                Usage: y [<branch>]

                Arguments:
                  <branch>  (default: main
                            fallback)
                """, RENDERER.renderCommand(List.of(positional)).plainText());
    }

    @Test
    void standardIsShared() {
        assertSame(HelpRenderer.standard(), HelpRenderer.standard());
    }
}
