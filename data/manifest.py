"""Remembers which posts the seeder made, so that cleaning never touches any other post."""

import json
from pathlib import Path

FILE = Path(__file__).parent / ".seeded.json"


def load() -> dict[str, list[str]]:
    return json.loads(FILE.read_text()) if FILE.exists() else {}


def add(user: str, post_id: str) -> None:
    seeded = load()
    seeded.setdefault(user, []).append(post_id)
    _write(seeded)


def remove(user: str, post_id: str) -> None:
    seeded = load()
    seeded[user].remove(post_id)
    _write({name: ids for name, ids in seeded.items() if ids})


def _write(seeded: dict[str, list[str]]) -> None:
    # Replaced in one step, so an interrupted run cannot leave half a file.
    partial = FILE.with_suffix(".tmp")
    partial.write_text(json.dumps(seeded, indent=2) + "\n")
    partial.replace(FILE)
