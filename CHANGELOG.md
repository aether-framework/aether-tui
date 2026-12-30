# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Each release's section is also the body of its
[GitHub Release](https://github.com/aether-framework/aether-tui/releases) — the release workflow
reads it out of this file, so there is one copy of it and it cannot drift.

## [Unreleased]

### Added

- User documentation with a tutorial, guides, and a reference, for
  <https://docs.splatgames.de/user/aether/tui>.

## [0.1.1] - Unreleased

### Added

- `EventLoop.MAX_COLUMNS` and `EventLoop.MAX_ROWS`, the largest size a session renders.
- `RawModeHandle.beforeTerminalClose(Runnable)`: an action that `Terminal.close()` runs while the
  channel still accepts writes, so that output modes can be reset when another thread closes the
  terminal.
- `Cell.MAX_SYMBOL_CODE_POINTS`: the most code points one cell holds (32).
- `InputDecoder.PASTE_TIMEOUT`: a paste that receives nothing for 10 seconds ends, and keys arrive
  again.

### Changed

- The message of a `CommandException` and `HelpText.plainText()` write every control character,
  U+2028, U+2029, character that changes the direction of text, and unpaired surrogate as a
  `\uXXXX` escape. A mistyped command, option or value no longer reaches standard error with the
  control characters it held. A message that a handler passes is escaped the same way, so a
  handler message with line breaks prints as one line, with `\u000A` in place of each break.

### Fixed

- Parsing a command line takes time linear in its number of words. A rest argument or a repeatable
  option copied all earlier values for every new one, so a pasted line of 80,000 words held the
  event loop for about 13 seconds.
- A converter that rejects its text with a `DateTimeException`, such as `LocalDate::parse`,
  `Duration::parse` or `ZoneId::of`, is reported like one that throws
  `IllegalArgumentException`: `due tomorrow` gives
  `invalid value 'tomorrow' for argument <day>: Text 'tomorrow' could not be parsed at index 0`
  instead of ending the application with a stack trace.
- Completion no longer offers, for an argument before `--`, a value that starts with a dash and
  has two or more characters, such as a file named `--force`. The completed line read it as an
  option, also in quotes. After `--` such values are offered.
- `ScreenBuffer.putString` draws U+2028 LINE SEPARATOR and U+2029 PARAGRAPH SEPARATOR as U+FFFD,
  like a control character, instead of writing them to the terminal; `Cell` refuses them, and so
  does `Spinner.Frames` (#11).
- The list, table and tab bar draw a long text in time proportional to the part that is shown, not
  to the whole text: a row of a million characters costs about as much as a row of a hundred.
  They read at most 64 characters per column of a row, so a long run of zero-width characters
  or one over-long cluster before the visible part no longer slows a frame either.
- A key in a text field segments only the text around the edit, not the whole line: after a paste
  of five million characters a key took about half a second, now about ten milliseconds, the time
  to copy the line. Drawing the field costs the same for any length of its text, also after a long
  run of zero-width characters.
- One cell holds at most `Cell.MAX_SYMBOL_CODE_POINTS` (32) code points. `putString` and
  `TextWidth` keep the first 32 code points of a longer grapheme cluster, such as a letter followed
  by thousands of combining marks, and `Cell` refuses a longer symbol.
- `Terminal.close()` during an event loop session no longer leaves the terminal on the alternate
  screen, without a cursor and with bracketed paste on: the loop resets the session modes before
  the channel closes, and `run` returns normally instead of throwing `ClosedChannelException`.
- The terminal leaves the session modes (alternate screen, hidden cursor, bracketed paste, mouse
  reports) when the JVM shuts down while the event loop is inside a write the terminal does not
  accept at that moment: the shutdown hook waits up to five seconds for that write and the loop's
  reset instead of one poll interval.
- A terminal that reports a huge size no longer ends the session with an `OutOfMemoryError`: the
  event loop limits the size to `EventLoop.MAX_COLUMNS` and `EventLoop.MAX_ROWS` (2048 each), in
  the `ResizeEvent` and in the screen buffer.
  ([#12](https://github.com/aether-framework/aether-tui/issues/12))
- F1 to F5 on the Linux text console (`TERM=linux`) arrive as `FunctionKey` 1 to 5 instead of the
  letters A to E. ([#14](https://github.com/aether-framework/aether-tui/issues/14))
- An escape sequence whose rest arrives after the escape timeout, such as a delayed mouse report
  or the start of a paste, still decodes as that sequence, also when the pause falls directly
  after its first or second byte; only the Escape or Alt+`[` reported at the timeout remains, and
  the rest no longer arrives as key presses. A sequence still decodes after two such pauses. Text
  typed after an Escape arrives as keys. After a sequence with parameters whose rest never comes,
  the next letter typed, however much later, is taken as the end of that sequence, together with
  digits or punctuation typed directly before it.
- A paste whose end marker never comes no longer takes every later key: it ends after
  `InputDecoder.PASTE_TIMEOUT`. A paste of more than 1 MiB arrives as several `PasteEvent`s, so the
  decoder holds at most 1 MiB of it.
- The rest of a paste that arrives after a pause of `InputDecoder.PASTE_TIMEOUT` is delivered as a
  further `PasteEvent` when it follows with its end marker, without another pause of the escape
  timeout and within one second, instead of as key presses. Other input after such a pause arrives
  as keys, at the latest one second late.

## [0.1.0] - 2026-12-18

The first release. Everything below is new, so this entry describes the shape of the framework
rather than a list of changes.

### Added

#### 🖥️ Terminal access — `aether-tui-terminal`

- **`Terminal`** — the terminal attached to standard input and output: its size, its capabilities,
  raw input mode and unbuffered byte I/O. `Terminal.open()` picks the backend from `os.name` and
  `os.arch` and fails with a message naming both when there is none.
- **Native backends on the Foreign Function & Memory API**, with no JNI, no JNA and no native
  library to ship: POSIX `termios` for Linux (`amd64`, `aarch64`) and macOS (`aarch64`, `x86_64`),
  and the Win32 console API for Windows (`amd64`), including virtual-terminal input and output.
- **`RawModeHandle`** — raw mode as a value that puts back exactly the captured mode when it is
  closed, and on normal JVM shutdown if nobody closed it.
- **`RawByteChannel`** — unbuffered reads with a timeout and writes, straight to the terminal.
- **`TerminalCapabilities`** and **`ColorDepth`** — color support derived from `NO_COLOR`,
  `COLORTERM` and `TERM`, without querying the terminal.
- `aether-tui-terminal` is the only module that imports `java.lang.foreign`. Everything above it
  is platform-neutral Java.

#### 🎨 Rendering — `aether-tui-engine`

- **`ScreenBuffer`** — a grid of styled cells that a render pass draws into, with a text cursor.
  Text is clipped silently rather than throwing at the edge of the screen.
- **`TextWidth`** — column widths per grapheme cluster: wide East Asian characters and emoji take
  two columns, combining marks none, following the `wcwidth` tables of the GNU C library.
- **`Color`**, **`Style`** and **`Theme`** — the terminal default, the 256-color palette and
  24-bit RGB; six text attributes; a small named palette with dark and light variants.
- **`Frame`**, **`Diff`** and **`AnsiWriter`** — immutable snapshots, the operations between two
  of them, and their encoding as xterm-compatible escape sequences. A frame that did not change
  writes nothing.

#### ⌨️ Input — `aether-tui-engine`

- **`InputDecoder`** — a byte-at-a-time state machine that turns raw terminal input into
  `KeyEvent`, `MouseEvent`, `PasteEvent` and `ResizeEvent`. It decodes UTF-8 (malformed input
  becomes U+FFFD, following the WHATWG decoder), Alt as an ESC prefix, cursor and editing keys and
  F1–F20 in their `CSI` and `SS3` forms with xterm modifiers, SGR mouse reports and bracketed
  paste. No input makes it throw.
- **An escape timeout** that tells the Escape key from the start of a sequence, driven by an
  injectable clock so tests never sleep.

#### 🔁 The event loop — `aether-tui-engine`

- **`EventLoop`** runs a **`Program`** — `init`, `update(Msg)`, `render(ScreenBuffer)` — on one
  thread that owns the application state, fed by a message queue every other thread can
  `post` to.
- **`Cmd`** describes side effects instead of performing them: `run` for background work on a
  virtual thread, `tick` and `every` for timers, `batch`, `mouseMode` and `quit`.
- **Session modes** — raw mode, the alternate screen, bracketed paste and a hidden cursor — are
  entered for the session and **restored on every way out**: a normal return, an exception, and
  JVM shutdown through a shutdown hook.
- **`AetherContext`** makes the theme and the terminal's capabilities available to code running on
  behalf of the loop without passing them through every call.

#### 🪟 Views — `aether-tui-api`

- **`ViewStack`** and **`View`** — the main screen at the bottom, pages, dialogs and toasts above
  it. Views can be modal and opaque, get enter, exit, suspend and resume callbacks, and declare the
  mouse mode they need; the stack reconciles those and switches the terminal itself.
- **`TeaView`** and **`TeaViewHost`** — the Elm Architecture as an optional way to write a view:
  an immutable model, a message type, a pure `update` and a `render` of the model.
- **`FocusRing`** and **`Focusable`** — view-local keyboard focus with Tab and Shift+Tab.
- **`HoverTracker`** and **`Hoverable`** — hover enter, hover exit and click from the raw mouse
  stream.
- **`Keymap`** and **`KeyBinding`** — declarative shortcuts with descriptions for help output.
- **`Region`**, **`Layout`** and **`Align`** — rectangles, alignment and centering arithmetic.

#### 🧾 Commands — `aether-tui-api`

- **`Command`**, **`CommandSpec`** and **`CommandRegistry`** — a reflection-free command model
  with aliases, subcommands, typed options (`Flag`, `Value`, `Repeatable`) and typed positional
  arguments (`Single`, `Rest`).
- **One model, two frontends.** The same command runs from process arguments and from a line typed
  into a running application, which is split with a subset of POSIX shell quoting.
- **Live completion** through `CompletionProvider`, with per-argument completers.
- **`HelpRenderer`** — help as structured, styled text generated from the command model, with a
  plain-text form for standard output.
- **`CommandSource`** — a group of commands that enters and leaves a registry together.

#### 🧩 Widgets — `aether-tui-widgets`

- **`TextInput`** — a single-line field: editing and cursor movement by user-perceived character,
  bracketed paste, horizontal scrolling and a placeholder.
- **`ListWidget`**, **`Table`** and **`TabBar`** — selection by keyboard and mouse, scrolling
  windows that follow the selection, column widths that are fixed or proportional, and listeners
  for selection changes and Enter.
- **`Spinner`** — an animated activity indicator that schedules its own ticks, with an optional
  smooth blend between two styles.

#### 🧪 Examples — `aether-tui-examples`

- **Ten runnable demos**, one per layer: raw input, rendering, input events, the event loop, the
  view stack, TEA views, commands, text input, collections and spinners.
- **An interactive assistant** assembled from all of them — a scripted, offline mock of an
  AI coding assistant with a streaming transcript, tool calls, permission prompts, slash commands
  with completion, a scrollable history with pinned prompts, an animated header and a tabbed
  settings screen. Its read, glob and grep tools read the working directory for real; editing and
  running commands are simulated, so it never writes a file and never starts a process.
- The examples module is not published.

#### 📦 Distribution and build

- **`aether-tui-bom`** versions every artifact from one import.
- **No third-party dependency reaches a consumer's runtime classpath.** The JetBrains annotations
  the framework compiles against have CLASS retention and `provided` scope.
- **A class-path library.** No `module-info.java` anywhere and no `Automatic-Module-Name` in any
  manifest. Native access is granted with `--enable-native-access=ALL-UNNAMED`.
- **Complete JavaDoc** on every production type and member regardless of visibility, enforced
  while compiling by Aether Style Guard, with doclint and Error Prone warnings failing the build.
- **Reproducible builds** — a fixed output timestamp, and CI compares two clean builds jar by jar.
- CI builds on Linux, Windows and macOS, under a non-English locale and timezone, and tries the next
  JDK's early-access build without failing on it.

### Known limitations

Stated here because a first release that hides its edges is worse than one that names them.

- **The detected color depth is not applied.** `TerminalCapabilities` reports it, but the renderer
  writes colors as the program chose them; a program that wants to honor `NO_COLOR` or a
  256-color terminal has to pick its colors accordingly.
- **Keyboard protocols beyond xterm's are not decoded.** The kitty keyboard protocol,
  `modifyOtherKeys`, focus reports and non-SGR mouse encodings are dropped silently, so key
  combinations only those protocols can express do not arrive.
- **Resizes are polled, not signaled.** A size change is noticed between reads, so it arrives
  within the loop's poll interval (100 ms by default).
- **Windows on ARM is not supported.** `Terminal.open()` refuses `os.arch` values other than the
  ones listed above.
- **Interactive behavior was checked in real terminals on Linux only.** The macOS and Windows
  backends are built from the platforms' own headers and documentation and are covered by native
  tests that run on those operating systems; they have not yet been exercised by hand in the
  terminal emulators of those platforms.
- **There is no GraalVM native-image configuration yet.**

[0.1.0]: https://github.com/aether-framework/aether-tui/releases/tag/v0.1.0
