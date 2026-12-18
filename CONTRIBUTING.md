# 🤝 Contributing to Aether TUI

Thank you for being here. This page is the short version: what you need installed, the one command
that has to stay green, and the rules the build enforces rather than trusting to review.

The long form of the coding conventions — records, nullness, annotations, JavaDoc, threading — is
[CONVENTIONS.md](CONVENTIONS.md).

---

## 🔧 What you need

| | |
|---|---|
| JDK | **25 or newer** |
| Maven | **3.9 or newer** |
| A real terminal | for running the demos; the test suite does not need one |

The enforcer stops the build on anything older, with a message that says which rule you tripped.

---

## 🚀 Getting started

```bash
git clone https://github.com/aether-framework/aether-tui.git
cd aether-tui
mvn -B clean verify
```

That is the gate. A green run ends with a reactor summary of seven projects and one verdict, and it
runs everything: the enforcer, Checkstyle, compilation under Error Prone and Aether Style Guard with
every warning an error, every module's test suite, and the javadoc tool over every module.

While you work, run less:

| What you changed | What to run |
|---|---|
| Code in one module | `mvn -B -o -pl aether-tui-engine -am test` |
| Imports or formatting | `mvn -B -o validate` |
| A doc comment | `mvn -B -o verify` |
| Anything, before you push | `mvn -B -o clean verify` |

`-o` holds Maven offline; nothing in the reactor needs the network once your local repository has
the build's plugins.

The native tests of `aether-tui-terminal` run only on the operating system they bind to. A green
build on Linux says nothing about the Windows backend — CI runs all three. A change to a backend is
also tried by hand, with `RawInputDemo` and `EventLoopDemo` in a real terminal of that system.

---

## 📐 The rules the build enforces

These are not style preferences. Each has a plugin or a compiler check that fails the build, and
working around one is never the right fix.

1. **No JPMS, ever.** No `module-info.java` (Checkstyle rejects the file), no `Automatic-Module-Name`,
   and nothing that only works on the module path. Aether TUI is a class-path library; native access
   is granted with `--enable-native-access=ALL-UNNAMED`.
2. **Every production member carries JavaDoc** — every type, nested type, field, constant,
   constructor and method, whatever its visibility, and a `package-info.java` per package. Aether
   Style Guard reports a missing comment while compiling, and doclint rejects a broken one. Types
   carry `@author` and `@since`; members carry neither. Test sources carry no member JavaDoc.
3. **The house style is compiled, not reviewed.** `this.` on every field access and never on a
   method call, `final` on every parameter, and JetBrains nullness annotations on every reference
   type, placed as `@NotNull final Type name`. Error Prone's own checks run alongside, and every
   warning fails the build.
4. **No new dependency.** The published modules compile against the JetBrains annotations
   (`provided`) and nothing else, and tests use JUnit 5. A new dependency is a discussion in an
   issue first.

And one boundary that review holds: **`java.lang.foreign` is used only inside
`aether-tui-terminal`.** Every other module is plain, platform-neutral Java.

---

## 📝 Documentation is part of the change

JavaDoc is the reference documentation of this project, so a change to behavior is a change to
its comment in the same commit. A comment states what the code does, never what it used to do or is
meant to do one day.

One rule is the one most worth internalizing: **the past is not evidence.** Do not establish what
the code does from commit messages, older revisions or a deleted document. The current source is
the only source of truth. Where behavior is not visible in it, measure it again or leave it out — a
guess written into a specification is worse than a gap, because the next reader cannot tell it from
a fact.

---

## 🌿 Branching

The project follows the Aether family's Git Flow model.

| Branch | What it is |
|---|---|
| `main` | Released code. Protected; only release and hotfix branches merge into it |
| `develop` | The integration branch. **Open your pull request against this one** |
| `feature/<name>` | A new capability |
| `bugfix/<name>` | A fix for something on `develop` |
| `release/<version>` | Stabilizing a release |
| `hotfix/<version>` | An urgent fix on top of a release |

`develop` is the default branch, so a pull request starts out against the right one. One opened
against `main` by mistake is moved to `develop` automatically and told why; nothing is wrong with
your change when that happens.

---

## 🔁 How a change gets in

1. **Open an issue first** for anything larger than a fix. It is much cheaper to agree on the shape
   before the code exists.
2. **Fork and branch** from `develop`.
3. **Write the change, and the test that fails without it.** A test that passes both before and
   after a fix protects nothing. Revert the fix, watch the test fail, put it back.
4. **Document it.** Every new member needs JavaDoc; changed behavior needs its comment updated.
5. **Name it** under `## [Unreleased]` in [CHANGELOG.md](CHANGELOG.md) if a user notices it; add the
   heading if the last release took it.
6. **Run the gate.** `mvn -B clean verify`.
7. **Sign off your commits** — `git commit -s`, certifying the [DCO](DCO).
8. **Open the pull request** against `develop` and fill in the template.

### Commit messages

Write a subject line that says what the change does, in the imperative, as a sentence. The body
explains *why* — the diff already shows what. If a commit fixes an issue, name it.

```
<What the change does, as an imperative sentence>

<Why it was needed: the behavior before, the behavior now, and what a
reader of the diff could not tell on their own.>

Fixes #<issue>
Signed-off-by: <Your Name> <you@example.com>
```

---

## 🤖 AI-assisted contributions

This project is developed with AI assistance and says so. There are rules about it, and they are
about accountability rather than about the tool: see [AI_USAGE.md](AI_USAGE.md). The pull request
template has a disclosure checkbox — checking it tells a reviewer where to look hardest, and is
never held against a change.

---

## 🚫 What a change never does

- Deletes, skips or weakens a test to make a gate pass. If a gate fails for a reason that is not
  your change, say so and stop.
- Disables a compiler check to get past it. A genuine exception is suppressed with
  `@SuppressWarnings("CheckName")` on the narrowest declaration, with a comment saying why.
- Changes code to make a comment correct.
- Adds a dependency without an issue that agreed to it.

---

## 📢 Need help?

- The JavaDoc of each package starts with an overview and a worked example.
- The demos in [`aether-tui-examples`](aether-tui-examples) show every layer in use.
- [Open a question issue](https://github.com/aether-framework/aether-tui/issues/new/choose).
- Security problems go to `security@splatgames.de`, never to a public issue. See
  [SECURITY.md](SECURITY.md).

Everyone taking part is expected to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

🚀 **Happy hacking!**
