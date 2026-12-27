#!/usr/bin/env python3
"""Puts Daylite into the rig's client (shaderpack2/tools/rig), once per level, as the packs DL-low, DL-medium, DL-high and
DL-ultra: each a copy of the working tree with that level's profile written into its settings file. Then, in a running
game, `rig.py do "pack DL-high"` shows one.

    python3 daylite/tools/rig_levels.py [low medium high ultra] [OPTION=VALUE ...]"""
import os, pathlib, re, subprocess, sys

HERE = pathlib.Path(__file__).resolve().parent
SHADERS = HERE.parent / "shaders"
SYNC = HERE.parent.parent / "shaderpack2" / "tools" / "rig" / "sync.sh"
profiles = dict(re.findall(r"^profile\.(\w+)\s*=\s*(.*)$", (SHADERS / "shaders.properties").read_text(), re.M))
extra = [a for a in sys.argv[1:] if "=" in a]
for level in [a for a in sys.argv[1:] if "=" not in a] or ["low", "medium", "high", "ultra"]:
    options = [w.replace(":", "=") if ":" in w else f"{w.lstrip('!')}={'false' if w.startswith('!') else 'true'}"
               for w in profiles[level.upper()].split()]
    subprocess.run([str(SYNC), f"DL-{level}", str(SHADERS)], check=True,
                   env={**os.environ, "OPTS": " ".join(options + extra)})
    print(f"DL-{level}")
