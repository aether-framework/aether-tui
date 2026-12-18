## Summary

What this pull request changes, and why.

## Type of Change

- [ ] Bug fix
- [ ] New feature
- [ ] Breaking change
- [ ] Refactoring
- [ ] Documentation
- [ ] Build / CI

## Related Issues

Closes #…

## Changes

- …
- …

## Verification

- [ ] `mvn -B clean verify` passes (the reactor gate: enforcer, Checkstyle, Error Prone and Aether
      Style Guard, tests, javadoc)
- [ ] Tests were added or updated for the behavior this changes
- [ ] Every new or changed production member carries JavaDoc
- [ ] If `aether-tui-terminal` changed: the change was tried on the operating systems it affects

## Project Rules

Confirm none of these was worked around:

- [ ] No `module-info.java`, no `Automatic-Module-Name`, nothing that needs the module path
- [ ] `java.lang.foreign` is still used only inside `aether-tui-terminal`
- [ ] No compiler check was disabled; any `@SuppressWarnings` is on the narrowest declaration and
      says why
- [ ] No new dependency was added

## Breaking Changes

Any breaking change and the migration step a consumer has to take. Write "None" if there is none.

## AI Disclosure

- [ ] This pull request contains AI-generated or AI-assisted content
- If checked, which parts and which tool: …

See [AI Usage Guidelines](/AI_USAGE.md).

## Checklist

- [ ] The commit messages say what changed and why
- [ ] Commits are signed off (`git commit -s`), per the [DCO](/DCO)
- [ ] `CHANGELOG.md` has an entry under `Unreleased` for a user-visible change
