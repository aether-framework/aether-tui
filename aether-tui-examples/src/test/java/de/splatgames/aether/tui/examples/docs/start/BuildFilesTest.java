package de.splatgames.aether.tui.examples.docs.start;

import de.splatgames.aether.tui.examples.docs.harness.Screens;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The complete build files name the version that the site describes. */
final class BuildFilesTest {

    @ParameterizedTest
    @ValueSource(strings = {"start/pom.xml", "start/build.gradle.kts"})
    void nameTheVersionOfTheSite(String file) throws IOException {
        Path near = Path.of("docs/v.list");
        String variables = Files.readString(Files.exists(near) ? near : Path.of("../docs/v.list"));
        Matcher version = Pattern.compile("name=\"version\" value=\"([^\"]+)\"").matcher(variables);
        assertTrue(version.find());
        String build = Screens.expected(file).replaceAll("\\s+", "");
        assertTrue(build.contains("aether-tui-bom</artifactId><version>" + version.group(1) + "</version>")
                || build.contains("aether-tui-bom:" + version.group(1) + "\""), build);
    }
}
