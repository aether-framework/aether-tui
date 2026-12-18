package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionSpecTest {

    @NotNull
    private static final CompletionProvider NO_CANDIDATES = request -> List.of();

    @Test
    void flagFactoryDefaults() {
        OptionSpec.Flag flag = OptionSpec.flag("--json");
        assertEquals(List.of("--json"), flag.names());
        assertEquals("", flag.description());
        assertEquals("--json", flag.name());
    }

    @Test
    void valueFactoryDefaults() {
        OptionSpec.Value<Integer> value = OptionSpec.value("--count", Integer::parseInt);
        assertEquals(List.of("--count"), value.names());
        assertEquals("", value.description());
        assertEquals("count", value.label());
        assertFalse(value.required());
        assertEquals(Optional.empty(), value.defaultValue());
        assertEquals(Optional.empty(), value.completer());
        assertEquals(42, value.converter().apply("42"));

        OptionSpec.Value<String> text = OptionSpec.value("-t");
        assertEquals("t", text.label());
        assertEquals("abc", text.converter().apply("abc"));

        OptionSpec.Repeatable<String> repeatable = OptionSpec.repeatable("--tag");
        assertEquals(List.of("--tag"), repeatable.names());
        assertEquals("", repeatable.description());
        assertEquals("tag", repeatable.label());
        assertEquals(Optional.empty(), repeatable.completer());
        assertEquals("x", repeatable.converter().apply("x"));
    }

    @Test
    void valueFactoriesWithoutConverterAreEqual() {
        assertEquals(OptionSpec.value("--x"), OptionSpec.value("--x"));
        assertEquals(OptionSpec.repeatable("--x"), OptionSpec.repeatable("--x"));
        assertEquals(OptionSpec.flag("--x"), OptionSpec.flag("--x"));
    }

    @Test
    void withAliasesReplacesAliases() {
        OptionSpec.Flag flag = OptionSpec.flag("-j").withAliases("--json").withAliases("--js", "--j");
        assertEquals(List.of("-j", "--js", "--j"), flag.names());
        OptionSpec.Value<String> value = OptionSpec.value("-o").withLabel("file").withAliases("--output");
        assertEquals(List.of("-o", "--output"), value.names());
        assertEquals("file", value.label());
        OptionSpec.Repeatable<String> repeatable = OptionSpec.repeatable("-t").withAliases("--tag");
        assertEquals(List.of("-t", "--tag"), repeatable.names());
        assertEquals("t", repeatable.label());
    }

    @Test
    void withAliasesEmptyRemovesAliases() {
        assertEquals(List.of("-j"), OptionSpec.flag("-j").withAliases("--json").withAliases().names());
        assertEquals(List.of("-v"), OptionSpec.value("-v").withAliases("--value").withAliases().names());
        assertEquals(List.of("-r"), OptionSpec.repeatable("-r").withAliases("--rep").withAliases().names());
    }

    @Test
    void withAliasesRejectsNulls() {
        assertThrows(NullPointerException.class, () -> OptionSpec.flag("-j").withAliases((String[]) null));
        assertThrows(NullPointerException.class, () -> OptionSpec.flag("-j").withAliases("--json", null));
    }

    @Test
    void duplicateNamesThrow() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> OptionSpec.flag("-j").withAliases("--json", "-j"));
        assertEquals("duplicate option name: '-j'", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> OptionSpec.value("--a").withAliases("--a"));
        assertThrows(IllegalArgumentException.class, () -> OptionSpec.repeatable("--a").withAliases("-b", "-b"));
    }

    @Test
    void invalidNamesThrow() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> OptionSpec.flag("json"));
        assertEquals("invalid option name: 'json'", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> OptionSpec.value("-"));
        assertThrows(IllegalArgumentException.class, () -> OptionSpec.repeatable("--"));
        assertThrows(IllegalArgumentException.class, () -> OptionSpec.flag("-j").withAliases("-ab"));
        assertThrows(IllegalArgumentException.class, () -> OptionSpec.value("--x").withLabel("<x>"));
    }

    @Test
    void emptyNamesThrow() {
        IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> new OptionSpec.Flag(List.of(), ""));
        assertEquals("an option needs at least one name", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new OptionSpec.Value<>(List.of(), "", "x",
                Function.identity(), false, Optional.empty(), Optional.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new OptionSpec.Repeatable<>(List.of(), "", "x", Function.identity(), Optional.empty()));
    }

    @Test
    void withDefaultMakesOptional() {
        OptionSpec.Value<String> value = OptionSpec.value("--scope").withRequired(true).withDefault("user");
        assertFalse(value.required());
        assertEquals(Optional.of("user"), value.defaultValue());
        assertThrows(NullPointerException.class, () -> OptionSpec.value("--scope").withDefault(null));
    }

    @Test
    void requiredWithDefaultThrows() {
        OptionSpec.Value<String> value = OptionSpec.value("--scope").withAliases("-s").withDefault("user");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> value.withRequired(true));
        assertEquals("a required option cannot have a default value: '--scope'", e.getMessage());
        assertTrue(OptionSpec.value("--scope").withRequired(true).required());
    }

    @Test
    void withDescriptionLabelAndCompleter() {
        OptionSpec.Value<String> value = OptionSpec.value("--scope").withDescription("where").withLabel("s")
                .withCompleter(NO_CANDIDATES);
        assertEquals("where", value.description());
        assertEquals("s", value.label());
        assertEquals(Optional.of(NO_CANDIDATES), value.completer());
        OptionSpec.Repeatable<String> repeatable = OptionSpec.repeatable("--tag").withDescription("a tag")
                .withLabel("name").withCompleter(NO_CANDIDATES);
        assertEquals("a tag", repeatable.description());
        assertEquals("name", repeatable.label());
        assertEquals(Optional.of(NO_CANDIDATES), repeatable.completer());
        assertEquals("quiet", OptionSpec.flag("-q").withDescription("quiet").description());
        assertThrows(NullPointerException.class, () -> OptionSpec.value("--x").withCompleter(null));
        assertThrows(NullPointerException.class, () -> OptionSpec.repeatable("--x").withCompleter(null));
    }

    @Test
    void nullComponentsThrow() {
        assertThrows(NullPointerException.class, () -> OptionSpec.flag(null));
        assertThrows(NullPointerException.class, () -> OptionSpec.value(null));
        assertThrows(NullPointerException.class, () -> OptionSpec.value("--x", null));
        assertThrows(NullPointerException.class, () -> OptionSpec.repeatable(null));
        assertThrows(NullPointerException.class, () -> OptionSpec.repeatable("--x", null));
        assertEquals("names",
                assertThrows(NullPointerException.class, () -> new OptionSpec.Flag(null, "")).getMessage());
        assertEquals("description",
                assertThrows(NullPointerException.class, () -> new OptionSpec.Flag(List.of("-a"), null)).getMessage());
        List<String> withNull = new ArrayList<>();
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> new OptionSpec.Flag(withNull, ""));
        assertEquals("label", assertThrows(NullPointerException.class, () -> new OptionSpec.Value<>(List.of("-a"), "",
                null, Function.identity(), false, Optional.empty(), Optional.empty())).getMessage());
        assertEquals("converter", assertThrows(NullPointerException.class, () -> new OptionSpec.Value<>(List.of("-a"),
                "", "a", null, false, Optional.empty(), Optional.empty())).getMessage());
        assertEquals("defaultValue", assertThrows(NullPointerException.class, () -> new OptionSpec.Value<>(
                List.of("-a"), "", "a", Function.identity(), false, null, Optional.empty())).getMessage());
        assertEquals("completer", assertThrows(NullPointerException.class, () -> new OptionSpec.Value<>(
                List.of("-a"), "", "a", Function.identity(), false, Optional.empty(), null)).getMessage());
        assertEquals("completer", assertThrows(NullPointerException.class, () -> new OptionSpec.Repeatable<>(
                List.of("-a"), "", "a", Function.identity(), null)).getMessage());
    }

    @Test
    void listsAreCopiedAndUnmodifiable() {
        List<String> names = new ArrayList<>(List.of("-j", "--json"));
        OptionSpec.Flag flag = new OptionSpec.Flag(names, "");
        names.add("--other");
        assertEquals(List.of("-j", "--json"), flag.names());
        assertThrows(UnsupportedOperationException.class, () -> flag.names().add("-x"));
        OptionSpec.Value<String> value = OptionSpec.value("-v").withAliases("--value");
        assertThrows(UnsupportedOperationException.class, () -> value.names().clear());
    }

    @Test
    void methodReferenceSpecsAreNotEqual() {
        OptionSpec.Value<Integer> first = OptionSpec.value("--count", Integer::parseInt);
        OptionSpec.Value<Integer> second = OptionSpec.value("--count", Integer::parseInt);
        assertNotEquals(first, second);
        Function<String, Integer> shared = Integer::parseInt;
        assertEquals(OptionSpec.value("--count", shared), OptionSpec.value("--count", shared));
        assertEquals(first, first.withDescription(""));
    }

    @Test
    void nameIsFirstName() {
        assertEquals("-j", OptionSpec.flag("-j").withAliases("--json").name());
        assertEquals("--scope", OptionSpec.value("--scope").withAliases("-s").name());
        assertEquals("-t", OptionSpec.repeatable("-t").withAliases("--tag").name());
    }

    @Test
    void exhaustiveSwitchOverKinds() {
        List<OptionSpec> options = List.of(OptionSpec.flag("-a"), OptionSpec.value("-b"), OptionSpec.repeatable("-c"));
        List<String> kinds = new ArrayList<>();
        for (OptionSpec option : options) {
            kinds.add(switch (option) {
                case OptionSpec.Flag flag -> "flag";
                case OptionSpec.Value<?> value -> "value";
                case OptionSpec.Repeatable<?> repeatable -> "repeatable";
            });
        }
        assertEquals(List.of("flag", "value", "repeatable"), kinds);
    }
}
