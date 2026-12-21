#!/usr/bin/env python3
"""Convert OP-01 TOML card files to JSON (one-shot).

Reads   ./card-data/pos-llm-processing/sets/op-01/*.toml
Writes  ./card-data/pos-llm-processing/sets/op-01-json/*.json

Requires Python 3.11+ (uses stdlib tomllib).
For older Python: pip install tomli
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

try:
    import tomllib
except ImportError:
    try:
        import tomli as tomllib  # type: ignore[no-redef]
    except ImportError:
        sys.stderr.write(
            "No TOML parser available. Install Python 3.11+ or run: pip install tomli\n"
        )
        sys.exit(1)


def find_repo_root(start: Path) -> Path | None:
    cursor = start.resolve()
    while True:
        if (cursor / "card-data").is_dir():
            return cursor
        if cursor.parent == cursor:
            return None
        cursor = cursor.parent


def main() -> int:
    if len(sys.argv) > 1:
        src_dir = Path(sys.argv[1]).resolve()
        if src_dir.name.endswith("-json"):
            sys.stderr.write(f"Source dir should not end with '-json': {src_dir}\n")
            return 1
        dst_dir = src_dir.with_name(src_dir.name + "-json")
    else:
        root = find_repo_root(Path.cwd())
        if root is None:
            sys.stderr.write(
                "Could not locate repo root (folder containing 'card-data'). "
                "Pass the TOML folder as argument: "
                "python convert_op01_toml_to_json.py <path-to-op-01>\n"
            )
            return 1
        src_dir = root / "card-data" / "pos-llm-processing" / "sets" / "op-01"
        dst_dir = src_dir.with_name("op-01-json")

    if not src_dir.is_dir():
        sys.stderr.write(f"Source folder does not exist: {src_dir}\n")
        return 1

    dst_dir.mkdir(parents=True, exist_ok=True)

    print(f"Source: {src_dir}")
    print(f"Output: {dst_dir}")
    print()

    converted = 0
    failed = 0

    for toml_path in sorted(src_dir.glob("*.toml")):
        json_path = dst_dir / (toml_path.stem + ".json")
        try:
            text = toml_path.read_text(encoding="utf-8")
            data = tomllib.loads(text)
            json_path.write_text(
                json.dumps(data, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
                )
            converted += 1
            print(f"OK   {toml_path.name} -> {json_path.name}")
        except Exception as exc:
            failed += 1
            print(f"FAIL {toml_path.name}: {type(exc).__name__}: {exc}", file=sys.stderr)

    print()
    print(f"Converted: {converted}, Failed: {failed}")
    return 0 if failed == 0 else 2


if __name__ == "__main__":
    sys.exit(main())