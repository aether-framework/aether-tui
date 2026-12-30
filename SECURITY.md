# Security Policy

Aether TUI calls native functions of the operating system to control the terminal, and it turns
whatever bytes arrive on standard input into events for your application. That places it between
your code, the terminal emulator and whoever controls the text it shows. This policy says what the
framework guarantees there, what it leaves to you, and how to report a problem.

This file covers what is particular to Aether TUI. How Splatgames.de Software handles
vulnerabilities in all of its products is described, bindingly, by the
[security policy](https://software.splatgames.de/security/policy/) on our site
([Deutsch](https://software.splatgames.de/de/security/policy/)); where this file and the page
differ, the page applies. Published notices are listed under
[Security notices](https://software.splatgames.de/security/), each on its own page at
`https://software.splatgames.de/security/ghsa-<id>/`, and the contact is also given in
machine-readable form in [security.txt](https://software.splatgames.de/.well-known/security.txt).

---

## Supported Versions

| Version | Support status   | End of support |
|---------|------------------|----------------|
| 0.1.x   | ✅ Active support | -              |

You do not need to upgrade before you report: security holes are fixed in older versions too, as
long as their line has not reached its end of life. Bug fixes and all other support are for the
supported line only. A line at its end of life gets no support at all, but a CVE record still names
it as affected.

---

## Security model

### What the framework does on your behalf

**Native access is confined to one module.** `aether-tui-terminal` is the only artifact that
imports `java.lang.foreign`. It binds a fixed set of C library functions on Linux and macOS and of
`kernel32.dll` functions on Windows, looked up by name in the system libraries — it loads no native
library of its own and ships no binary. The JVM gates those calls: grant them with
`--enable-native-access=ALL-UNNAMED`, or deny them with `--illegal-native-access=deny`, in which
case opening a terminal fails with an `IllegalCallerException`.

**Text drawn through the screen buffer cannot inject escape sequences.** `ScreenBuffer.putString`
replaces every control character — `ESC`, newline and tab included —, U+2028 LINE SEPARATOR,
U+2029 PARAGRAPH SEPARATOR and every unpaired surrogate with U+FFFD before a cell is written, and a
`Cell` refuses these characters outright. A cell holds at most 32 code points; `putString` keeps the
first 32 of a longer grapheme cluster. Untrusted text such as file contents, a network response or
a paste can therefore be drawn without turning into terminal commands.

**Messages of the command layer are printable.** The message of a `CommandException` and
`HelpText.plainText()` write every control character, U+2028, U+2029, character that changes the
direction of text, and unpaired surrogate as a `\uXXXX` escape. Both are meant for standard error
and standard output, and a message repeats what the user typed.

**Input decoding does not fail on hostile input.** `InputDecoder` accepts any byte sequence:
malformed UTF-8 becomes U+FFFD, unsupported escape sequences are dropped, and no input makes it
throw. Pasted text arrives as `PasteEvent`s and is not decoded as key presses, within the limits
below, so a paste cannot trigger your key bindings. This depends on the terminal: it must support
bracketed paste and remove the end marker `ESC [ 201 ~` from the text it pastes, as such terminals
are expected to do; the decoder cannot tell a pasted end marker from the real one. A paste of more
than 1 MiB arrives as several events, and a paste that receives nothing for 10 seconds is ended,
so an end marker that never comes cannot hold the input. Pauses in the input do not turn pasted
text into key presses, within two limits. A pause inside the start marker `ESC [ 200 ~` can turn
marker bytes into keys (an Escape for a pause after `ESC`, an Alt+`[` after `ESC [`), but the
pasted text still arrives as a paste; this holds for up to two pauses inside the marker, and a third
makes the decoder decode the rest, the pasted text included, as keys, so that text typed by hand
after an Escape is never taken for a paste. After a paste has been ended by the 10-second pause,
its rest is still a paste only if it arrives with its end marker, without a further pause of the
escape timeout (50 ms by default) and within one second; otherwise it is decoded as keys up to
that point, because it cannot be told apart from keys typed after an end marker that was lost.

**The terminal is restored.** Raw mode and the session modes of the event loop are reset when the
loop returns or throws, and on JVM shutdown through a shutdown hook. A JVM that is killed cannot
restore anything; `stty sane` or `reset` recovers the shell.

### What is on you

- **Bytes written to the terminal directly are not sanitized.** `RawByteChannel` writes exactly
  what it is given. Only text that goes through `ScreenBuffer` is filtered; never write untrusted
  text to the channel yourself.
- **Other process output is not filtered.** What your application prints to `System.out` or
  `System.err` itself — the output of a command handler, a log line, the message of an exception
  other than `CommandException` — reaches the terminal as it is. Replace control characters in
  untrusted text before you print it.
- **A `PasteEvent` holds the pasted text as it was sent**, control characters included. Draw it
  through the screen buffer, and validate it before you execute, store or forward it.
- **Commands run what their handlers do.** The command registry parses and dispatches; it does not
  sandbox a handler. A command line typed by a user is input like any other.
- **The message queue is unbounded.** The event loop's queue grows with what arrives. An
  application that posts messages from untrusted sources should bound them itself.
- **`--enable-native-access=ALL-UNNAMED` grants native access to the whole class path**, not only
  to Aether TUI. That is how the JVM scopes the flag for class-path applications.

---

## Supply chain

### Artifact integrity

Release artifacts published to Maven Central are **GPG signed** in the release pipeline. Every
published file is accompanied by its `.asc` signature.

```bash
gpg --verify aether-tui-engine-0.1.0.jar.asc aether-tui-engine-0.1.0.jar
```

An unsigned or unverifiable artifact claiming to be an official release **must not be trusted**.

### Signing keys

The public key is in [`KEYS`](KEYS) at the root of this repository.

| | |
|---|---|
| Owner | `Splatgames.de Software CI Release Signing <release@splatgames.de>` |
| Fingerprint | `C6BE 25BF 2A46 39A6 7A49  1EBD 37B5 9B93 DC75 6EE8` |
| Key ID | `37B59B93DC756EE8` |
| Type | RSA 4096, created 2026-01-11, no expiry |

```bash
gpg --import KEYS
gpg --fingerprint 37B59B93DC756EE8
gpg --verify aether-tui-engine-0.1.0.jar.asc aether-tui-engine-0.1.0.jar
```

**Check the fingerprint against a source that is not this repository.** A `KEYS` file and the
signatures it validates can be replaced by the same person in the same push, so importing it and
verifying against it proves only that the two agree. The same key is published on
`keyserver.ubuntu.com`, one of the keyservers Maven Central validates a release against:

```bash
gpg --keyserver keyserver.ubuntu.com --recv-keys 37B59B93DC756EE8
```

- Releases are signed by a key that belongs to the release pipeline rather than to a person, and
  the [release runbook](.github/RELEASING.md) requires it to be generated for that purpose. The
  address on it is a role, not a mailbox a human reads; vulnerability reports go to
  `security@splatgames.de`.
- Private key material is never committed to this repository. It is held as a repository secret and
  reaches the build only as an environment variable. `KEYS` carries the public half alone.
- Rotating the key means replacing `KEYS`, this table and the fingerprint in the README in the
  same commit.

### Reproducible builds

The build is reproducible: two clean builds of the same sources produce byte-identical jars, and
CI fails the run if they do not. You can rebuild a release from its tag and compare hashes with
what Maven Central serves.

### Automated scanning

- **Error Prone and Aether Style Guard** — static analysis inside the compiler, on every build and
  with every warning an error.
- **Dependency Review** — flags a dependency change in a pull request that brings a known
  vulnerability or a license that does not fit the project.
- **Dependabot** — Maven and GitHub Actions updates, each at least two weeks old before it is
  proposed.

The framework itself ships no third-party runtime dependency: the annotations it compiles against
are `provided` and CLASS-retention, so nothing reaches your runtime classpath but Aether TUI.

---

## Reporting a Vulnerability

Report privately, in one of two ways. Do **not** open a public issue: it shows the hole to everyone
before a fix exists.

- **GitHub Security Advisories** — the normal way. **Report a vulnerability** in the Security tab of
  this repository opens a private advisory:
  https://github.com/aether-framework/aether-tui/security/advisories/new
- **Email** — `security@splatgames.de`, for any product of Splatgames.de Software. To keep it
  confidential, encrypt it (see [Encrypted reports](#encrypted-reports)).

Include the version, the operating system and terminal emulator, a minimal reproducer if you have
one — for input problems, the exact bytes — and what you believe the impact is.

Reports in English or German are welcome.

### Encrypted reports

A private advisory on GitHub stays the simplest way. If you write by mail, encrypt your report to
the security key:

| | |
|---|---|
| Owner | `Splatgames.de Software Security <security@splatgames.de>` |
| Fingerprint | `434C 19CE 0F88 D389 4802  9384 5A84 3365 F071 7052` |
| Download | https://software.splatgames.de/security/keys/splatgames-security.asc, or from [keys.openpgp.org](https://keys.openpgp.org/search?q=434C19CE0F88D389480293845A843365F0717052) |

Before you trust a downloaded key, compare its fingerprint with the one on the
[security policy](https://software.splatgames.de/security/policy/) page. The release signing key
above only signs releases and is not meant for encrypting reports.

### Response times

We confirm your report and release a fix within these times, by severity.

| Severity                 | Acknowledgment | Fix timeline |
|--------------------------|----------------|--------------|
| Critical (CVSS 9.0-10.0) | 24 hours       | 72 hours     |
| High (CVSS 7.0-8.9)      | 48 hours       | 14 days      |
| Medium (CVSS 4.0-6.9)    | 48 hours       | 30 days      |
| Low (CVSS 0.1-3.9)       | 72 hours       | Next release |

### Disclosure process

1. You report privately.
2. We confirm within the time above, check the issue and agree on a fix timeline with you.
3. A release closes the hole.
4. We publish an advisory on GitHub. It also appears under
   [Security notices](https://software.splatgames.de/security/), with its CVE ID once one is
   assigned, and names you as the finder if you want to be named.

We follow coordinated disclosure and do not publish before a fix is available, unless the issue is
already public. Our advisory texts may be freely reused.

---

## Out of scope

These are documented behavior rather than vulnerabilities:

- Untrusted bytes an application writes to `RawByteChannel` itself reaching the terminal.
- A command handler doing something harmful with arguments it was given.
- Memory growth from an application that posts messages faster than it handles them.
- A terminal left in raw mode after the JVM was killed.

A way to make text drawn through `ScreenBuffer` emit an escape sequence, to make `InputDecoder`
throw or misreport a paste as key presses beyond the limits stated above, or to leave the terminal unrestored after a normal
return, an exception or an orderly shutdown **is** in scope.

---

## Security Audits

Audits are welcome.

- Write to `security@splatgames.de` before you start.
- Follow responsible disclosure.
- Researchers are credited with their permission.

---

Thank you for helping keep **Aether TUI** secure.
