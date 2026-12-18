# 📐 Conventions

How code in Aether TUI is written. [CONTRIBUTING.md](CONTRIBUTING.md) says how a change gets in; this
page is the long form of its rules. Most of it is checked by the build: the compiler runs Error Prone
and Aether Style Guard with every warning an error, and Checkstyle runs before it.

---

## 🧱 Modules and packages

- **No JPMS.** No `module-info.java`, no `Automatic-Module-Name`, no module-path instructions and no
  API that works only on the module path. Native access is granted with
  `--enable-native-access=ALL-UNNAMED`.
- **`java.lang.foreign` is used only inside `aether-tui-terminal`.** Everything above it is
  platform-neutral Java.
- **Java 25, without preview features.** A user of the framework never needs `--enable-preview`.
- Implementation details live in `internal` sub-packages, and every type there carries
  `@ApiStatus.Internal`.
- Every production package has a `package-info.java`. One top-level type per file.

---

## ☕ Code

- **Value types are records.** The compact constructor checks the invariants. Arrays and mutable
  collections are copied on the way in and on the way out.
- **Closed hierarchies are `sealed`** and consumed with an exhaustive `switch` without a `default`
  branch, so a new case is a compile error rather than a silent fall-through.
- **Null.** Public parameters are non-null unless documented otherwise and are checked with
  `Objects.requireNonNull(value, "value")`. Public API expresses absence in the type (`Optional`, an
  empty collection, a case of its own) instead of returning `null`.
- **`final` by default.** Classes are `final` unless designed for extension, fields unless mutation
  is the point, parameters always.
- **`this.` on every instance field access**, and never on a method call.
- **Mutable state states its confinement.** A mutable field belongs to one thread or is guarded, and
  the type's JavaDoc says which. Views and models change only on the event loop thread; other threads
  post messages.
- **Resources.** What acquires native memory, changes the terminal or starts a thread is
  `AutoCloseable`. `close()` is idempotent and restores the state on every path, also when acquiring
  failed half way.
- **Bytes are signed in Java.** Code that reads terminal input or native memory masks with `& 0xFF`
  where an unsigned value is meant.
- **Time is injected.** What depends on elapsed time takes a time source.
- **Exceptions.** Programming errors throw the standard unchecked exceptions. An exception is never
  swallowed; a broad `catch` appears only at the top of a thread, where the failure is reported.
- **Platform facts are measured, not remembered.** Struct layouts, flag values, `ioctl` numbers and
  escape sequences come from the platform's headers, its documentation or a real terminal.
- **Comments** explain a *why* that is not obvious. No commented-out code and no `TODO`.

---

## 🏷️ Annotations

`org.jetbrains.annotations`, in main and test sources and in every visibility. An annotation states a
contract, so a wrong one is a bug.

- **`@NotNull` or `@Nullable`** on every parameter, return type, field and record component of a
  reference type. On parameters and record components the annotation comes first, then `final`, then
  the type: `@NotNull final byte[] buffer`, never `byte @NotNull []`. On fields and methods each
  annotation has its own line.
- **`@Contract`** where it states something true and useful, such as `pure = true` or `"_ -> new"`.
- **`@Unmodifiable` and `@UnmodifiableView`** on collections that are.
- **`@Range`** on numbers whose bounds are part of the contract.
- **`@Blocking`** on methods that can block the calling thread, **`@NonBlocking`** where the contract
  rules it out.
- **`@VisibleForTesting`** on members whose visibility was widened only for tests.

---

## 📝 JavaDoc

- In production sources it is on everything: types, nested types, fields, constants, constructors and
  methods, whatever their visibility. A production class without a constructor declares and documents
  one.
- `@author` and `@since` stand on every top-level type, `@since` also on every package. A member
  carries `@since` only if it came in a later version than its type.
- `@param`, `@return` and `@throws` are lower-case phrases without a closing period. Descriptions are
  in the third person: `Returns the cell`, never `Return the cell`.
- Every statement is true of the code: nullness, thrown exceptions, ordering, defaults, thread safety.
- Examples compile against the current signatures.
- Test sources are not documented member by member. A helper whose logic is not obvious gets a comment
  that says why it is there.

---

## 🧪 Tests

- JUnit 5, one `<Type>Test` in the same package for every type with logic.
- Pure logic is tested without a terminal: build the input by hand and assert the result.
- The edges are the point: empty input, boundaries, invalid input and its exception, `close()` twice, a
  failure half way through.
- A test that needs a terminal or one operating system guards itself with an assumption and is never
  the only coverage of a piece of logic.
- **No test depends on a fast machine.** No `Thread.sleep` to wait for something; wait for the event.
  A limit only catches a hang, so it is measured in minutes, and no test concludes anything from a
  call having been fast.
- A test is never deleted, disabled or weakened to make the build pass.

---

## 🌍 Language and layout

- American English in code, comments and documents.
- UTF-8, LF line endings and at most 120 columns.
