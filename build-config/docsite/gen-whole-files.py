#!/usr/bin/env python3
"""Write the complete files that the tutorial shows from its compiled sources.

Usage:
  gen-whole-files.py

A tutorial page shows parts of a class as regions and the whole class at its end. A region cannot hold the whole class, because
regions do not nest. This command copies the classes that WholeFilesTest names, without the package line and the region markers, to
src/test/resources/.../docs/tutorial/partN/NAME.txt. The test fails if a copy differs from its source.
Run extract-snippets.py afterwards. To show another class, add its name to the test first.
"""
from __future__ import annotations

from pathlib import Path
import re

SOURCES = Path(__file__).resolve().parents[2] / "aether-tui-examples/src/test"
TUTORIAL = "de/splatgames/aether/tui/examples/docs/tutorial"
NAME_RE = re.compile(r'"(part\d+/\w+\.java)"')


def whole_file(source: str) -> str:
    """Return a source without its package line, region markers, and repeated blank lines."""
    lines = [line for line in source.splitlines() if not line.startswith("package ") and not line.strip().startswith("// @")]
    return re.sub(r"\n{3,}", "\n\n", "\n".join(lines).strip()) + "\n"


def main() -> None:
    """Write every file that the test compares."""
    java, resources = SOURCES / "java" / TUTORIAL, SOURCES / "resources" / TUTORIAL
    names = NAME_RE.findall((java / "WholeFilesTest.java").read_text(encoding="utf-8"))
    if not names:
        raise SystemExit("WholeFilesTest.java names no files")
    for name in names:
        target = (resources / name).with_suffix(".txt")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(whole_file((java / name).read_text(encoding="utf-8")), encoding="utf-8")
    print(f"gen-whole-files: {len(names)} files written")


if __name__ == "__main__":
    main()
