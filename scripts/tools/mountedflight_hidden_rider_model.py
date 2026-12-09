#!/usr/bin/env python3
"""Write the hidden stand-in rider model from the visible one.

The hidden model has every node of Player_MountAnchor.blockymodel and no geometry. Mounted
flight sends it to the rider in place of the stand-in body while the rider's-eye view is on,
so the stand-in's head node stays where the view sits and nothing is drawn. Run this again
whenever Player_MountAnchor.blockymodel changes.
"""

from __future__ import annotations

import json
from pathlib import Path

RIDER_DIR = (
    Path(__file__).resolve().parents[2]
    / "src" / "main" / "resources" / "Common" / "Tamework" / "MountedFlight" / "Rider"
)
SOURCE = RIDER_DIR / "Player_MountAnchor.blockymodel"
TARGET = RIDER_DIR / "Player_MountAnchor_Hidden.blockymodel"


def empty_shape(shape: dict) -> dict:
    """The shape of a node that only groups its children."""
    return {
        "type": "none",
        "offset": shape.get("offset", {"x": 0, "y": 0, "z": 0}),
        "stretch": {"x": 1, "y": 1, "z": 1},
        "settings": {"isPiece": False},
        "visible": True,
        "doubleSided": False,
        "shadingMode": "flat",
        "unwrapMode": "custom",
        "textureLayout": {},
    }


def strip(node: dict) -> None:
    node["shape"] = empty_shape(node.get("shape", {}))
    for child in node.get("children", []):
        strip(child)


def main() -> None:
    model = json.loads(SOURCE.read_text(encoding="utf-8"))
    for node in model["nodes"]:
        strip(node)
    TARGET.write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"wrote {TARGET}")


if __name__ == "__main__":
    main()
