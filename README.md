<div align="center">

<img src="docs/images/logo.svg" width="96" alt="Aether TUI">

<h1>Aether TUI</h1>

<p><strong>Interactive terminal applications for the JVM,<br>
on the JDK's own Foreign Function &amp; Memory API, and nothing else.</strong></p>

<p>
  <a href="https://central.sonatype.com/artifact/de.splatgames.aether.tui/aether-tui-api"><img src="https://img.shields.io/maven-central/v/de.splatgames.aether.tui/aether-tui-api?label=Maven%20Central&color=0B7A3C" alt="Maven Central"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License: MIT"></a>
  <a href="https://openjdk.org/projects/jdk/25/"><img src="https://img.shields.io/badge/Java-25%2B-orange" alt="Java 25+"></a>
  <a href="https://github.com/aether-framework/aether-tui/actions/workflows/build.yml"><img src="https://github.com/aether-framework/aether-tui/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <a href="https://docs.splatgames.de/user/aether/tui"><img src="https://img.shields.io/badge/docs-docs.splatgames.de-0B7A3C" alt="Documentation"></a>
</p>

<p>
  <a href="#-quick-start">Quick start</a> ·
  <a href="https://docs.splatgames.de/user/aether/tui">Documentation</a> ·
  <a href="https://docs.splatgames.de/java/aether/tui">JavaDoc</a> ·
  <a href="https://github.com/aether-framework/aether-tui/releases">Releases</a>
</p>

</div>

## Overview

Aether TUI is a framework for full-screen, interactive terminal applications written in plain Java.

It opens the terminal through `java.lang.foreign` — no JNI, no JNA, no native library to ship —
puts it into raw mode, decodes keys, mouse and pastes into events, and runs your application on an
event loop that redraws only the cells that changed. On top of that sit views, a command registry
with completion and help, and a handful of ready-made widgets.

Every layer is usable on its own. A tool that only needs raw keystrokes can stop at the terminal
module; a full application uses all of them.

## 📋 Table of Contents

- [Why Aether TUI](#-why-aether-tui)
- [Quick Start](#-quick-start)
- [Installation](#-installation)
- [How It Works](#-how-it-works)
- [Modules](#-modules)
- [Commands](#-commands)
- [Examples](#-examples)
- [Platform Support](#-platform-support)
- [Building from Source](#-building-from-source)
- [Project Status](#-project-status)
- [Contributing](#-contributing)
- [Security](#-security)
- [License](#-license)

## ✨ Why Aether TUI

- **🧵 The JDK's own native interface, exclusively.** Terminal access goes through the Foreign
  Function & Memory API, final since JDK 22. There is no JNI glue, no JNA and no bundled `.so`,
  `.dylib` or `.dll`, and only one module imports `java.lang.foreign` at all.
- **🪶 Nothing reaches your runtime classpath but Aether TUI.** The annotations the framework
  compiles against have CLASS retention and `provided` scope.
- **🔁 One thread owns your state.** The event loop calls your program on a single thread and feeds
  it messages from every other thread. Side effects are described as commands — background work,
  timers, quitting — so `update` stays a plain function of its input.
- **🎯 Only what changed is written.** Rendering is immediate mode into a cell buffer; the loop
  diffs it against the frame on screen and writes the difference in one write.
- **🛟 The terminal comes back.** Raw mode, the alternate screen, bracketed paste and the cursor are
  restored on a normal return, on an exception and on JVM shutdown.
- **📦 A class-path library.** No `module-info.java` and nothing that needs the module path.

## 🚀 Quick Start

### 1. Add it to your build

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>de.splatgames.aether.tui</groupId>
            <artifactId>aether-tui-bom</artifactId>
            <version>0.1.0</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>

<dependencies>
    <dependency>
        <groupId>de.splatgames.aether.tui</groupId>
        <artifactId>aether-tui-engine</artifactId>
    </dependency>
</dependencies>
```

### 2. Write a program

```java
package demo;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;

public final class Counter implements Program {

    private int count;

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers)) when codePoint == '+' -> {
                count++;
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
                    when codePoint == 'q' || (codePoint == 'c' && modifiers.control()) -> Cmd.quit();
            default -> Cmd.none();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        screen.putString(0, 0, "count: " + count, theme.baseStyle().withBold(true));
        screen.putString(0, 1, "+ to count, q to quit", theme.baseStyle());
    }

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new Counter());
        }
    }
}
```

### 3. Run it in a terminal

```bash
java --enable-native-access=ALL-UNNAMED -cp <your class path> demo.Counter
```

> [!IMPORTANT]
> Run it in a real terminal window, not an IDE run console and not with input or output redirected:
> `Terminal.open()` refuses a process whose standard input or output is not a terminal. The
> `--enable-native-access=ALL-UNNAMED` flag — or `Enable-Native-Access: ALL-UNNAMED` in the
> manifest of an executable jar — grants the terminal module its native calls; without it the JVM
> prints a warning.

Ctrl+C does not end the program on its own: raw mode delivers it as a key, and the program above
decides that it means *quit*.

## 📦 Installation

The BOM keeps every Aether TUI version in one place. Import it as above, then declare the modules
you use without a `<version>`. Each module brings the ones below it, so depending on
`aether-tui-widgets` is enough for a full application.

<details>
<summary>Gradle (Kotlin / Groovy)</summary>

```kotlin
dependencies {
    implementation(platform("de.splatgames.aether.tui:aether-tui-bom:0.1.0"))
    implementation("de.splatgames.aether.tui:aether-tui-widgets")
}
```

```groovy
dependencies {
    implementation platform('de.splatgames.aether.tui:aether-tui-bom:0.1.0')
    implementation 'de.splatgames.aether.tui:aether-tui-widgets'
}
```

</details>

Requires **JDK 25** or newer.

## 🧩 How It Works

```mermaid
flowchart LR
    T["Terminal<br/>raw bytes"] --> D["InputDecoder"]
    D --> Q["Message queue"]
    B["Background work<br/>and timers"] --> Q
    Q --> U["Program.update"]
    U --> C["Cmd"]
    C --> B
    U --> R["Program.render"]
    R --> F["Frame diff"]
    F --> A["AnsiWriter"]
    A --> T
```

The event loop reads the terminal on its own thread and decodes the bytes into key, mouse, paste
and resize events. Every event, timer and finished piece of background work becomes a message in
one queue. The loop hands each message to `update`, executes the command it returns, and then
asks the program to `render` into a cleared cell buffer. It compares that buffer with the frame the
terminal shows and writes only the difference.

A `ViewStack` is itself a program: it routes key, paste and mouse input to the top view and the
views below it down to the first modal one, offers every other message to the views from the top
down, and draws the visible views bottom-up — so a dialog is a view you push, closing it is a pop,
and popping the last view ends the application.

## 📦 Modules

Four published modules and a BOM. The dependency arrow points one way —
`terminal <- engine <- api <- widgets` — and only the terminal module touches native code.

| Artifact | What it is |
|---|---|
| [`aether-tui-bom`](aether-tui-bom) | Bill of materials for every artifact below |
| [`aether-tui-terminal`](aether-tui-terminal) | Raw mode, terminal size, capabilities and byte I/O through `java.lang.foreign` |
| [`aether-tui-engine`](aether-tui-engine) | Cell buffer, styles, text width, frame diffing, ANSI output, input decoding and the event loop |
| [`aether-tui-api`](aether-tui-api) | The view stack, TEA views, focus, hover, key bindings, layout and the command registry |
| [`aether-tui-widgets`](aether-tui-widgets) | `TextInput`, `ListWidget`, `Table`, `TabBar` and `Spinner` |
| [`aether-tui-examples`](aether-tui-examples) | Runnable demos and an interactive assistant. Not published |

## 🧾 Commands

The command layer describes commands once and runs them from process arguments or from a line
typed into a running application, with completion and generated help.

```java
static final OptionSpec.Flag LOUD = OptionSpec.flag("-l").withAliases("--loud")
        .withDescription("shout the greeting");
static final PositionalSpec.Rest<String> NAMES = PositionalSpec.rest("names")
        .withDescription("who to greet").withRequired(true);

public static void main(String[] args) {
    CommandRegistry registry = new CommandRegistry();
    registry.register(Command.named("greet")
            .description("Greet somebody")
            .option(LOUD)
            .positional(NAMES)
            .handler(context -> {
                String line = "Hello, " + String.join(" and ", context.args().values(NAMES));
                if (context.args().flag(LOUD)) {
                    line = line.toUpperCase(Locale.ROOT);
                }
                if (context instanceof CommandContext.ProcessInvocation process) {
                    process.out().println(line);
                }
                return Cmd.none();
            })
            .build());
    try {
        registry.execute(List.of(args), System.out, System.err);
    } catch (CommandException e) {
        System.err.println("error: " + e.getMessage());
        System.err.print(HelpRenderer.standard().renderOverview(registry.commands()).plainText());
        System.exit(2);
    }
}
```

```
$ java -cp <your class path> Greet greet --loud Ada Grace
HELLO, ADA AND GRACE
```

No annotations and no reflection: options and arguments are typed values, and the handler reads
them back with the same objects it declared.

## 🧪 Examples

`aether-tui-examples` holds one demo per layer — `RawInputDemo`, `RenderDemo`, `InputEventDemo`,
`EventLoopDemo`, `ViewStackDemo`, `TeaViewDemo`, `CommandDemo`, `TextInputDemo`, `CollectionsDemo`
and `SpinnerDemo` — and **`assistant.AssistantDemo`**, a scripted, offline mock of an AI coding
assistant built from all of them: a streaming transcript, tool calls with permission prompts, slash
commands with completion, scrollback with pinned prompts and a tabbed settings screen.

```bash
mvn -B clean verify
CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
CP=$CP:aether-tui-api/target/classes:aether-tui-widgets/target/classes:aether-tui-examples/target/classes
java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.assistant.AssistantDemo
```

On Windows the class path separator is `;`.

## 🖥️ Platform Support

| Operating system | Architectures | Backend |
|---|---|---|
| Linux | `amd64`, `aarch64` | POSIX `termios` |
| macOS | `aarch64`, `x86_64` | POSIX `termios` |
| Windows | `amd64` | Win32 console API with virtual-terminal input and output |

Output is written as xterm-compatible escape sequences and input is decoded from the same family;
no terminfo database is consulted. `Terminal.open()` refuses any other operating system or
architecture with a message naming both.

## 🔨 Building from Source

```bash
git clone https://github.com/aether-framework/aether-tui.git
cd aether-tui
mvn -B clean verify
```

JDK 25 and Maven 3.9 or newer. `verify` is the whole gate: the enforcer, Checkstyle over main and
test sources, compilation under Error Prone and Aether Style Guard with every warning an error and
doclint on every production member, the test suites of all modules — over 1,500 tests, the native
ones for the operating system they run on — and the javadoc tool over every module.

CI additionally builds on Linux, Windows and macOS, proves the build is reproducible by comparing
two clean builds jar by jar, runs the suite under `tr-TR` / `Asia/Tokyo` to catch locale
assumptions, and tries the next JDK's early-access build without failing on it.

## 🧭 Project Status

**0.1.0 is the first release.** Every layer is complete and tested; the public API is what the
non-`internal` packages of the four published modules declare. Some edges are known, and
[CHANGELOG.md](CHANGELOG.md#known-limitations) names them — among them, the detected color depth is
reported but not applied by the renderer, and keyboard protocols beyond xterm's are not decoded.

Semantic versioning applies from 0.1.0 onward. Breaking changes are listed in
[CHANGELOG.md](CHANGELOG.md) with the migration step.

## 🤝 Contributing

Contributions are welcome — code, tests, documentation, or a reproducer that turns a vague report
into a fixable one.

Start with **[CONTRIBUTING.md](CONTRIBUTING.md)**: what to install, the one command that has to stay
green, and the rules the build enforces rather than trusting to review. Commits are signed off under
the [DCO](DCO), and AI-assisted work is welcome under [AI_USAGE.md](AI_USAGE.md).

Everyone taking part follows the [Code of Conduct](CODE_OF_CONDUCT.md).

## 🔒 Security

Aether TUI calls native functions of the operating system and reads whatever the terminal sends. The
[security policy](SECURITY.md) says what that means, what the framework guarantees, and what stays
your responsibility.

Release artifacts on Maven Central are GPG signed. The public key is in [`KEYS`](KEYS), and its
fingerprint is `C6BE 25BF 2A46 39A6 7A49  1EBD 37B5 9B93 DC75 6EE8`:

```bash
gpg --import KEYS
gpg --verify aether-tui-engine-0.1.0.jar.asc aether-tui-engine-0.1.0.jar
```

[Signing keys](SECURITY.md#signing-keys) has the rest, including why you should check that
fingerprint somewhere other than here.

Report vulnerabilities **privately** —
[GitHub Security Advisories](https://github.com/aether-framework/aether-tui/security/advisories/new)
or `security@splatgames.de`. Never in a public issue.

## 📄 License

Released under the [MIT License](LICENSE).

Copyright (c) 2026 [Splatgames.de Software](https://software.splatgames.de) and Contributors.
