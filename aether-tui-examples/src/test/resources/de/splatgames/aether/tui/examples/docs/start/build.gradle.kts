plugins {
    application
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    implementation(
        platform("de.splatgames.aether.tui:aether-tui-bom:0.1.0")
    )
    implementation("de.splatgames.aether.tui:aether-tui-widgets")
}

application {
    mainClass = "Tasks"
    applicationDefaultJvmArgs =
        listOf("--enable-native-access=ALL-UNNAMED")
}
