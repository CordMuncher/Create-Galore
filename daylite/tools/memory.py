#!/usr/bin/env python3
"""How much of the graphics card's memory a level takes: the pack's images, colour buffers (Iris keeps two of each), depth
copies, shadow maps and textures, at a window's size. Worked out from the pack's own declarations; what Minecraft, Distant
Horizons and the upscaler take comes on top and is the same for every pack.

    python3 daylite/tools/memory.py [--window 2560x1440] [--root SHADERS] [--levels low,ultra] [--list]"""
import argparse, pathlib, re, subprocess
from gpu_stats import PACK, expand, levels_of

BYTES = {"rgba32f": 16, "rgba32ui": 16, "rgba16f": 8, "rgba16": 8, "rg32f": 8, "rgba8": 4, "r32ui": 4, "r32f": 4, "rg16f": 4, "rg16": 4,
         "r11f_g11f_b10f": 4, "rgb10_a2": 4, "rg8": 2, "r16f": 2, "r8": 1}


def written(root, options):
    """shaders.properties and the declarations of lib/, once the preprocessor has run with a level's options."""
    settings = expand(root, root / "lib" / "settings.glsl", options)
    props = (root / "shaders.properties").read_text()
    # A bare on/off option would be replaced by nothing inside a line; only the #if lines need the options.
    asked = "\n".join(l for l in props.splitlines() if re.match(r"\s*(#|image\.|customTexture\.|size\.buffer)", l) and not re.match(r"\s*#\s", l))
    others = "\n".join(l for p in sorted((root / "lib").glob("*.glsl")) for l in p.read_text().splitlines()
                       if re.match(r"\s*const int (colortex|shadowcolor)\d+Format", l))
    out = subprocess.run(["cpp", "-P", "-undef", "-w"], input="#define UPSCALING\n#define IS_IRIS\n" + settings + "\n@@\n" + asked + "\n" + others,
                         capture_output=True, text=True).stdout
    return out


def memory(root, options, window):
    w, h = window
    text = written(root, options)
    head, body = text.split("@@", 1)
    parts = {}
    for name, line in re.findall(r"image\.(\w+)\s*=\s*(.*)", body):
        words = line.split()
        kind, relative, size = words[2].lower(), words[5] == "true", [float(x) for x in words[6:]]
        cells = size[0] * w * size[1] * h if relative else size[0] * size[1] * (size[2] if len(size) > 2 else 1)
        parts[name] = cells * BYTES[kind]
    sizes = dict(re.findall(r"size\.buffer\.(colortex\d+)\s*=\s*(\d+ \d+)", body))
    for name, kind in re.findall(r"const int (colortex\d+)Format\s*=\s*(\w+)", body):
        a, b = map(int, sizes[name].split()) if name in sizes else (w, h)
        parts[name] = 2 * a * b * BYTES[kind.lower()]
    parts["depth"] = 3 * w * h * 4
    if re.search(r"const int shadowMapResolution", head):
        side = int(re.search(r"const int shadowMapResolution\s*=\s*(\d+)", head).group(1))
        if options.get("SUN_SHADOWS", True) is not False:
            parts["shadow maps"] = side * side * (4 + 4 + sum(2 * BYTES[k.lower()] for k in re.findall(r"const int shadowcolor\d+Format\s*=\s*(\w+)", body)))
    for name, line in re.findall(r"customTexture\.(\w+)\s*=\s*(\S.*)", body):
        path = root / line.split()[0]
        parts[name] = path.stat().st_size if path.suffix == ".dat" else 0
    return parts


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--window", default="2560x1440")
    a.add_argument("--root", type=pathlib.Path, default=PACK / "shaders")
    a.add_argument("--levels")
    a.add_argument("--list", action="store_true")
    a = a.parse_args()
    root, window = a.root.resolve(), tuple(map(int, a.window.split("x")))
    levels = levels_of(root)
    for level in a.levels.split(",") if a.levels else levels:
        parts = memory(root, levels[level], window)
        print("%-12s %6.0f MB in %d images and %d other things" % (level, sum(parts.values()) / 2**20, sum(p.startswith("cg_") and p.endswith("img") for p in parts),
                                                       sum(not p.endswith("img") for p in parts)))
        if a.list:
            print("\n".join("    %-22s %7.1f" % (n, b / 2**20) for n, b in sorted(parts.items(), key=lambda p: -p[1])))


if __name__ == "__main__":
    main()
