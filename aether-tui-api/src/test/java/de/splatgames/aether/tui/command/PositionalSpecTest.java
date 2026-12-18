package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PositionalSpecTest {

    @NotNull
    private static final CompletionProvider NO_CANDIDATES = request -> List.of();

    @Test
    void singleIsRequiredByDefault() {
        PositionalSpec.Single<String> single = PositionalSpec.single("key");
        assertEquals("key", single.label());
        assertEquals("", single.description());
        assertTrue(single.required());
        assertEquals(Optional.empty(), single.defaultValue());
        assertEquals(Optional.empty(), single.completer());
        assertEquals("v", single.converter().apply("v"));
        assertEquals(7, PositionalSpec.single("n", Integer::parseInt).converter().apply("7"));
        assertEquals(PositionalSpec.single("key"), PositionalSpec.single("key"));
    }

    @Test
    void restIsOptionalByDefault() {
        PositionalSpec.Rest<String> rest = PositionalSpec.rest("files");
        assertEquals("files", rest.label());
        assertEquals("", rest.description());
        assertFalse(rest.required());
        assertEquals(Optional.empty(), rest.completer());
        assertEquals("v", rest.converter().apply("v"));
        assertTrue(rest.withRequired(true).required());
        assertEquals(PositionalSpec.rest("files"), PositionalSpec.rest("files"));
        assertNotEquals(PositionalSpec.rest("n", Integer::parseInt), PositionalSpec.rest("n", Integer::parseInt));
    }

    @Test
    void withDefaultMakesOptional() {
        PositionalSpec.Single<String> single = PositionalSpec.single("branch").withDefault("main");
        assertFalse(single.required());
        assertEquals(Optional.of("main"), single.defaultValue());
        assertThrows(NullPointerException.class, () -> PositionalSpec.single("x").withDefault(null));
    }

    @Test
    void requiredWithDefaultThrows() {
        PositionalSpec.Single<String> single = PositionalSpec.single("branch").withDefault("main");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> single.withRequired(true));
        assertEquals("a required argument cannot have a default value: <branch>", e.getMessage());
    }

    @Test
    void invalidLabelThrows() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> PositionalSpec.single("a b"));
        assertEquals("invalid label: 'a b'", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> PositionalSpec.rest("<x>"));
        assertThrows(IllegalArgumentException.class, () -> PositionalSpec.single(""));
    }

    @Test
    void withersCopy() {
        PositionalSpec.Single<String> single = PositionalSpec.single("name").withDescription("the name")
                .withCompleter(NO_CANDIDATES).withRequired(false);
        assertEquals("the name", single.description());
        assertEquals(Optional.of(NO_CANDIDATES), single.completer());
        assertFalse(single.required());
        PositionalSpec.Rest<String> rest = PositionalSpec.rest("words").withDescription("words")
                .withCompleter(NO_CANDIDATES);
        assertEquals("words", rest.description());
        assertEquals(Optional.of(NO_CANDIDATES), rest.completer());
        assertThrows(NullPointerException.class, () -> PositionalSpec.rest("x").withCompleter(null));
    }

    @Test
    void nullComponentsThrow() {
        assertThrows(NullPointerException.class, () -> PositionalSpec.single(null));
        assertThrows(NullPointerException.class, () -> PositionalSpec.single("x", null));
        assertThrows(NullPointerException.class, () -> PositionalSpec.rest(null));
        assertThrows(NullPointerException.class, () -> PositionalSpec.rest("x", null));
        assertEquals("description", assertThrows(NullPointerException.class, () -> new PositionalSpec.Single<>("x",
                null, Function.identity(), true, Optional.empty(), Optional.empty())).getMessage());
        assertEquals("defaultValue", assertThrows(NullPointerException.class, () -> new PositionalSpec.Single<>("x",
                "", Function.identity(), false, null, Optional.empty())).getMessage());
        assertEquals("converter", assertThrows(NullPointerException.class, () -> new PositionalSpec.Rest<>("x",
                "", null, false, Optional.empty())).getMessage());
    }
}
