# 🚢 Releasing Aether TUI

The maintainer's runbook. Everything here is done once per release except the first section, which
is done once ever.

A publication to Maven Central is **immutable** — there is no delete, no overwrite and no
re-publish of a botched version, only a new one. So the workflow checks everything it can, uploads,
and stops: the last step is a person pressing **Publish** in the Central Portal.

---

## 1. One-time setup

### The repository

The workflows, the badges, the pom's `scm` block and every link in the repository files point at
`github.com/aether-framework/aether-tui`. The repository has to live there, under that name.

### Maven Central

1. The namespace `de.splatgames` must be verified in the
   [Central Portal](https://central.sonatype.com/). A verified parent namespace covers every child,
   so `de.splatgames.aether.tui` needs no separate verification.
2. Generate a **user token** at <https://central.sonatype.com/usertoken>. It has a username half
   and a password half; both become secrets below.

### The signing key

Releases are signed by the Aether family's release key, which belongs to the release pipeline, not
to a person's laptop. Its public half is committed as [`KEYS`](../KEYS) at the repository root, and
its fingerprint is in [SECURITY.md](../SECURITY.md#signing-keys) and the README, so that consumers
can verify a signature without asking for it. Rotating the key means replacing all three in the same
commit.

Central looks the public key up on `keyserver.ubuntu.com`, `keys.openpgp.org` and `pgp.mit.edu`. It
is published to `keyserver.ubuntu.com`.

### Secrets

Organization secrets that this repository may read, or repository secrets of the same names
(`Settings → Secrets and variables → Actions`):

| Secret | What it is |
|---|---|
| `CENTRAL_USERNAME` | The user token's username half |
| `CENTRAL_TOKEN` | The user token's password half |
| `GPG_PRIVATE_KEY` | The armored private key, including the BEGIN and END lines |
| `GPG_PASSPHRASE` | That key's passphrase |

### Repository settings

- **Default branch `develop`**, the integration branch. `main` carries releases only.
- **Environment `maven-central`** (`Settings → Environments`). The publish job runs in it.
- **Branch protection on `main`**: require a pull request and the `Build` checks.
- **Private vulnerability reporting**: on. [SECURITY.md](../SECURITY.md) sends people to it.
- **Dependency graph**: on. The dependency review of pull requests reads it.
- **The DCO app** (<https://github.com/apps/dco>), which reads `.github/dco.yml`.
- **Description and topics**, since they are how the repository is found:

  > A framework for interactive terminal applications on the JVM, built on the Foreign Function &
  > Memory API.

  `java` `jvm` `terminal` `tui` `cli` `console` `ansi` `foreign-function-memory-api` `panama`
  `framework`

---

## 2. Cutting a release

### Step 1 — the release branch

Branch `release/x.y.z` from `develop`. The version is committed; the workflow refuses a tag that
disagrees with any of these places:

| File | What to change |
|---|---|
| Every `pom.xml` | `mvn org.codehaus.mojo:versions-maven-plugin:2.21.0:set -DnewVersion=x.y.z -DprocessAllModules=true -DgenerateBackupPoms=false` |
| `CHANGELOG.md` | Rename `## [Unreleased]` to `## [x.y.z] - <date>` and add the link definition at the bottom |
| `aether-tui-examples/…/assistant/ui/TranscriptPainter.java` | `private static final String VERSION = "vx.y.z";` — the version in the assistant's header |
| `aether-tui-examples/…/assistant/views/SettingsView.java` | `pair("Version", "x.y.z (Aether TUI example)", …)` — the version on the Status tab |

Also update the version in the README's installation snippets and add the release's contributors to
[CONTRIBUTORS.md](../CONTRIBUTORS.md).

### Step 2 — check it

```bash
mvn -B clean verify
```

The packaging, which builds the sources and JavaDoc jars without signing or uploading anything:

```bash
mvn -B -Prelease clean verify -DskipTests -Dgpg.skip
```

Push the branch and wait for the `Build` workflow. It is the only place the macOS and Windows
backends are tested, and the release workflow does not run those again.

Run the `Release` workflow by hand on the release branch with `dry_run` left on. It runs every check,
the full gate and the signed bundle, and publishes nothing. It finds a wrong secret before the tag
does.

Try the demos in a real terminal on each operating system whose backend changed. `RawInputDemo` shows
the bytes of every key, `InputEventDemo` the decoded events, `EventLoopDemo` the alternate screen, the
mouse modes and resizing. After each one the shell has to be as it was: the prompt echoes, and moving
the mouse prints nothing.

### Step 3 — merge and tag

Merge the release branch into `main` with a pull request, then tag the merge commit:

```bash
git tag -a v0.1.0 -m "Aether TUI 0.1.0"
git push origin v0.1.0
```

The tag triggers the release. Nothing else does.

### Step 4 — watch it

The `Release` workflow runs four jobs:

1. **Verify** — checks that every file agrees on the version and runs the full gate.
2. **Publish to Maven Central** — builds sources, JavaDoc and signatures, compares the bundle with the
   list of published artifacts, uploads it and waits until Central has validated it. The parent pom,
   the BOM, `aether-tui-terminal`, `aether-tui-engine`, `aether-tui-api` and `aether-tui-widgets` are
   published; `aether-tui-examples` is not.
3. **SBOM** — a CycloneDX bill of materials.
4. **GitHub Release** — created from this version's section of `CHANGELOG.md`, with the SBOM attached.

### Step 5 — publish

Open <https://central.sonatype.com/publishing/deployments>, look through the validated deployment and
press **Publish**. Until then nothing is public on Maven Central, and **Drop** removes it.

Artifacts usually appear on `repo1.maven.org` within minutes and in the search later.

### Step 6 — back to develop

Merge `main` into `develop` and set the poms there to the next `-SNAPSHOT` version with the command of
step 1, so a build from `develop` can never pass for a released artifact.

---

## 3. If something goes wrong

| Symptom | What it means |
|---|---|
| The verify job names a version mismatch | One of the files was not updated. Fix it, delete the tag, tag again |
| The bundle check lists files with `+` or `-` | A module is published by mistake or is missing. Compare the pom with `CENTRAL_ARTIFACTS` in `release.yml` |
| Central rejects the deployment | The portal lists the reasons. Nothing was published; drop the deployment, fix the cause, tag again |
| Signing fails, or the job hangs | The passphrase secret or the key secret is wrong. The key must be armored, whole, including its BEGIN and END lines |
| The upload passed, the GitHub Release did not | Re-run only the failed job. Re-running the publish job uploads a second deployment; drop one of the two |

Once **Publish** was pressed, a version is never released again. If it is wrong, release the next
patch version.

---

## 4. A pre-release

A qualifier makes it one: `v0.2.0-rc.1` becomes a pre-release on GitHub and an ordinary version on
Central, which has no notion of pre-releases. The workflow decides that from the version alone.
