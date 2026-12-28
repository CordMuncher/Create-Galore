#!/usr/bin/env python3
"""Compile-checks every program of Daylite with glslangValidator (apt glslang-tools), the way Iris assembles it:
#include "/x" from shaders/, Iris's macros after #version, and stand-ins for what Colorwheel and Distant Horizons
add. Every program at each of the four levels (the profile lines of shaders.properties), with and without Distant
Horizons and an upscaler, and the options off that a player can turn off by themselves.

It also checks what Iris refuses or misreads when it loads the pack: more texture units or images than there are, more
than 16 custom images, storage buffers, an on/off option no file tests with #ifdef or #ifndef, work groups that are not
plain numbers once the preprocessor has run, and an image or a cg_ sampler that a program uses at a level where
shaders.properties doesn't make it. And that the files shared with Vector and the generated programs are up to date.
It doesn't catch a variable used before it is set.

  python3 daylite/tools/check.py [part of a program's path] [-j threads]"""
import argparse, concurrent.futures, os, pathlib, re, subprocess, sys, tempfile

args = argparse.ArgumentParser()
args.add_argument("only", nargs="?")
args.add_argument("-j", type=int, default=os.cpu_count() or 4)
args = args.parse_args()

TMP = tempfile.mkdtemp(prefix="daylite_check_")
pack = pathlib.Path(__file__).resolve().parent.parent
root = pack / "shaders"
IMAGE_UNITS = 8
CUSTOM_IMAGES = 16

IRIS = """#define MC_VERSION 12101
#define MC_GL_VERSION 460
#define MC_GLSL_VERSION 460
#define MC_RENDER_STAGE_MOON 5
#define MC_HAND_DEPTH 0.125
#define IS_IRIS
#define DH_BLOCK_UNKNOWN 0
#define DH_BLOCK_WOOD 3
#define DH_BLOCK_METAL 4
#define DH_BLOCK_LEAVES 1
#define DH_BLOCK_LAVA 6
#define DH_BLOCK_WATER 12
#define DH_BLOCK_GRASS 13
#define DH_BLOCK_ILLUMINATED 15
"""
CLRWL_DEFS = "#define CLRWL_OLD_LIGHTING\n"
CLRWL = """
void clrwl_computeFragment(vec4 sampleColor, out vec4 fragColor, out vec2 fragLight, out float fragAo, out vec4 overlayColor) {
    fragColor = sampleColor; fragLight = vec2(0.5); fragAo = 1.0; overlayColor = vec4(0.0);
}
float _clrwl_diffuseFactor() { return 1.0; }
"""

properties = (root / "shaders.properties").read_text()
settings = (root / "lib" / "settings.glsl").read_text()
fails = 0


def fail(text):
    global fails
    fails += 1
    print(text)


for script in ("shared.py", "programs.py"):
    r = subprocess.run([sys.executable, str(pack / script), "--check"], capture_output=True, text=True)
    if r.returncode:
        fail(f"{script}: {r.stdout}{r.stderr}".rstrip())


def with_options(text, options):
    """The settings file with these options: {name: True, False or a value}."""
    for name, to in options.items():
        if isinstance(to, bool):
            text, n = re.subn(rf"^(//)?#define {name}[ \t]*(?=$|//)", ("" if to else "//") + f"#define {name} ", text, flags=re.M)
        else:
            text, n = re.subn(rf"^((?:#define|const \w+) {name}(?: =)? )[-\w.]+", rf"\g<1>{to}", text, flags=re.M)
        if n != 1:
            fail(f"the option {name} is {n} times in lib/settings.glsl")
    return text


levels = {}
for name, line in re.findall(r"^profile\.(\w+)\s*=\s*(.*)$", properties, re.M):
    options = {}
    for word in line.split():
        if ":" in word:
            key, value = word.split(":")
            options[key] = value
        else:
            options[word.lstrip("!")] = not word.startswith("!")
    levels[name.lower()] = options

# Whoever puts the pack in gets lib/settings.glsl as it stands: that has to be one of the levels, or the menu says "Custom".
START_LEVEL = "medium"
if with_options(settings, levels[START_LEVEL]).split() != settings.split():
    fail(f"lib/settings.glsl doesn't start as the level {START_LEVEL} (shaders.properties)")

# (name, what Iris defines, level, other options)
VARIANTS = []
for level in levels:
    VARIANTS.append((level, [], level, {}))
    VARIANTS.append((level + "-dh-up", ["DISTANT_HORIZONS", "UPSCALING", "MC_GL_ARB_cull_distance"], level, {})) # (as on a card: dh.vsh)
VARIANTS += [
    ("medium-dh", ["DISTANT_HORIZONS"], "medium", {}),
    ("ultra-up", ["UPSCALING"], "ultra", {}),
    ("low-colored", [], "low", {"COLORED_LIGHT": True}),
    ("high-lamp-shadows", [], "high", {"LAMP_SHADOWS": True}),
    ("ultra-plain-light", [], "ultra", {"COLORED_LIGHT": False}),
    ("medium-shade0", ["DISTANT_HORIZONS"], "medium", {"SHADE_QUALITY": "0"}),
    ("low-shade0", [], "low", {"SHADE_QUALITY": "0"}),
    ("medium-mobs", ["DISTANT_HORIZONS"], "medium", {"SHADOW_MOBS": True}),
    ("medium-water3", ["DISTANT_HORIZONS"], "medium", {"WATER_QUALITY": "3"}),
    ("high-reflect", [], "high", {"SURFACE_REFLECTIONS": True}),
    ("ultra-few", [], "ultra", {"REAL_CLOUDS": False, "MOD_WEATHER": False, "HAND_LIGHT": False, "WET_GROUND": False,
                                "WATER_WAVES": "0.0", "SHADOW_MACHINES": False, "SUN_SHADOWS": False}),
    ("high-water0", [], "high", {"WATER_QUALITY": "0", "AO_QUALITY": "0"}),
] + [(f"debug-{n}", ["DISTANT_HORIZONS"], "ultra", {"DEBUG_VIEW": str(n)})
     for n in range(1, max(map(int, re.search(r"#define DEBUG_VIEW .*\[([\d ]+)\]", settings).group(1).split())) + 1)]
OTHER_WORLDS = [v for v in VARIANTS if "dh-up" in v[0] or v[0] in ("low", "ultra-few", "medium-shade0")]

settings_of = {v[0]: with_options(settings, {**levels[v[2]], **v[3]}) for v in VARIANTS}


def values(setting):
    """Every define and constant of the settings file as this variant leaves them, by name."""
    text = subprocess.run(["cpp", "-dM", "-undef", "-P", "-w"], input=setting, capture_output=True, text=True).stdout
    found = dict(re.findall(r"^#define (\w+)[ \t]*(.*)$", text, re.M))
    found.update(re.findall(r"^const \w+ (\w+) = ([^;]*);", setting, re.M))
    return found


values_in = {name: {world: values("".join(f"#define {d}\n" for d in [*defines, world] if d) + settings_of[name])
                    for world in ("", "WORLD_NETHER", "WORLD_END")} for name, defines, _, _ in VARIANTS}


SETTINGS_HERE = "// <the settings>"


def expand(path, setting):
    out = []
    for line in (setting if path.name == "settings.glsl" else path.read_text()).splitlines():
        m = re.match(r'\s*#include\s+"(/[^"]+)"', line)
        if m:
            out.append(expand(root / m.group(1).lstrip("/"), setting))
        else:
            out.append(line)
    return "\n".join(out)


def made(variant):
    """The images and samplers shaders.properties makes with these options, and the programs it turns off."""
    f = pathlib.Path(TMP) / "properties.comp"
    # (an option's own name, not what the preprocessor makes of it)
    text = settings_of[variant] + "\n" + re.sub(r"(\.enabled\s*=\s*)(?!true|false)(\w+)", r"\1option_\2", properties)
    text = "\n".join(l for l in text.splitlines() if not l.lstrip().startswith("#") or
                     re.match(r"\s*#\s*(define|undef|if|ifdef|ifndef|elif|else|endif)\b", l))
    f.write_text("#version 430 core\n" + text.replace("'", ""))
    text = subprocess.run(["glslangValidator", "-E", str(f)], capture_output=True, text=True).stdout
    text = re.sub(r" ([-/]) ", r"\1", text)  # (the preprocessor spaces world-1/deferred out)
    options = dict(re.findall(r"^#define (\w+)[ \t]*(\S*)", settings_of[variant], re.M))
    images = dict(re.findall(r"^\s*image\.(\w+)\s*=\s*(\w+)", text, re.M))
    samplers = {s for s in images.values() if s != "none"} | set(re.findall(r"^\s*customTexture\.(\w+)", text, re.M))
    off = {p for p, on in re.findall(r"^\s*program\.([\w/-]+)\.enabled\s*=\s*(\w+)", text, re.M)
           if on == "false" or (on != "true" and on.removeprefix("option_") not in options)}
    return set(images), samplers, off


makes = {v[0]: made(v[0]) for v in VARIANTS}

for name, (images, _, _) in makes.items():
    if len(images) > CUSTOM_IMAGES:
        fail(f"[{name}] {len(images)} custom images, over the {CUSTOM_IMAGES} Iris allows")
if re.search(r"^\s*bufferObject\.", properties, re.M):
    fail("a storage buffer in shaders.properties: Iris takes them only at bindings 0 to 8, which Flywheel binds over")

# Iris takes a bare #define on a menu screen as an on/off option only when some file tests it with #ifdef or #ifndef
# (#if defined doesn't count); otherwise it isn't an option at all, and #ifdef on it in shaders.properties is false.
on_screens = set(re.findall(r"\b[A-Za-z][A-Za-z0-9_]+\b", " ".join(re.findall(r"^screen\.?\w*\s*=(.*)$", properties, re.M))))
switches = set(re.findall(r"^\s*(?://\s*)?#define\s+([A-Z][A-Z0-9_]*)\s*(?://.*)?$", settings, re.M)) & on_screens
tested = set()
for path in root.rglob("*"):
    if path.suffix in (".glsl", ".vsh", ".gsh", ".fsh", ".csh"):
        tested.update(re.findall(r"^\s*#\s*if(?:n)?def\s+(\w+)", path.read_text(errors="ignore"), re.M))
for name in sorted(switches - tested):
    fail(f"the option {name} is never tested with #ifdef or #ifndef, so Iris doesn't take it as an option")
known = set(re.findall(r"^\s*(?://\s*)?(?:#define|const \w+)\s+(\w+)", settings, re.M))
lang = root / "lang" / "en_us.lang"
named = set(re.findall(r"^option\.(\w+)\s*=", lang.read_text(), re.M)) if lang.is_file() else set()
for name in sorted(on_screens - set(re.findall(r"^screen\.(\w+)", properties, re.M)) - {"profile", "empty"}):
    if name not in known:
        fail(f"the menu shows {name}, which lib/settings.glsl doesn't have")
    if name not in named:
        fail(f"the option {name} has no name in lang/en_us.lang")

RESERVED = ("common|partition|active|asm|class|union|enum|typedef|template|this|packed|resource|goto|inline|noinline|"
            "public|static|extern|external|interface|long|short|half|fixed|unsigned|superp|input|output|filter|sizeof|"
            "cast|namespace|using")


def texture_unit_limit(name):
    return 29 if name.startswith(("gbuffers", "dh_", "clrwl", "shadow")) else 30


jobs = {}
count = 0
for folder in (root, root / "world-1", root / "world1"):
    for prog in sorted(p for ext in ("vsh", "gsh", "fsh", "csh") for p in folder.glob("*." + ext)):
        rel = prog.relative_to(root)
        if args.only and args.only not in str(rel):
            continue
        # Expanded once, with a mark where the settings go: only those differ from variant to variant.
        whole = expand(prog, SETTINGS_HERE)
        bare = whole.replace(SETTINGS_HERE, "")
        named_here = set(re.findall(r"\w+", bare))
        reserved = re.search(r"\b(?:u?int|float|bool|[iu]?vec[234]|mat[234])\s+(" + RESERVED + r")\b", bare)
        if reserved:
            fail(f"== {rel}\na reserved word as a name: {reserved.group(1)}")
        if re.search(r"#\s*(el)?if.*__VERSION__", bare):
            fail(f"== {rel}\nan #if on __VERSION__, which Iris's preprocessor doesn't define")
        for vname, defines, _, _ in VARIANTS if folder == root else OTHER_WORLDS:
            if str(rel.with_suffix("")) in makes[vname][2]:
                continue
            src = whole.replace(SETTINGS_HERE, settings_of[vname])
            version, body = src.split("\n", 1)
            assert version.startswith("#version"), prog
            extra = IRIS + "".join(f"#define {d}\n" for d in defines)
            if prog.name.startswith("clrwl"):
                extra += CLRWL_DEFS
                if prog.suffix == ".fsh":
                    body = CLRWL + body  # Colorwheel puts its material code before the pack's own.
            if prog.name.startswith("dh_") and prog.suffix == ".vsh":
                body = "int dhMaterialId;\n" + body  # Iris declares it in Distant Horizons' vertex programs
            if "MC_GL_ARB_cull_distance" in defines and prog.name.startswith("dh_"):
                version = version.replace("430", "450")  # glslangValidator doesn't know the extension; from 4.5 on it is built in
            stage = {".vsh": "vert", ".gsh": "geom", ".fsh": "frag", ".csh": "comp"}[prog.suffix]
            if stage == "comp":
                version = version.replace("compatibility", "core")
            count += 1
            # A variant that changes nothing this program names is compiled once.
            world = {"world-1": "WORLD_NETHER", "world1": "WORLD_END"}.get(folder.name, "")
            seen_values = tuple(sorted((k, v) for k, v in values_in[vname][world].items() if k in named_here))
            key = (str(rel), tuple(d for d in defines if d in named_here), seen_values, tuple(sorted(makes[vname][0] & named_here)))
            jobs.setdefault(key, []).append((rel, vname, stage, version + "\n" + extra + body))


def run(job):
    rel, vname, stage, text = job[1][0]
    with tempfile.NamedTemporaryFile("w", suffix="." + stage, dir=TMP, delete=False) as f:
        f.write(text)
    r = subprocess.run(["glslangValidator", "-l", "-q", f.name], capture_output=True, text=True)
    problems = []
    if stage == "comp" and r.returncode == 0:
        pre = subprocess.run(["glslangValidator", "-E", f.name], capture_output=True, text=True).stdout
        number = r"\s*[0-9.]+\s*"
        for m in re.finditer(r"const\s+(ivec3|vec2)\s+(workGroups\w*)\s*=\s*([^;]*);", pre):
            if not re.fullmatch(rf"{m.group(1)}\({number}(,{number})*\)", m.group(3).strip()):
                problems.append(f"{m.group(2)} is not plain numbers: {m.group(3).strip()}")
    os.unlink(f.name)
    samplers, images = set(), set()
    if r.returncode == 0:
        declared_samplers = set(re.findall(r"uniform\s+(?:\w+\s+)?\w*sampler\w*\s+(\w+)", text))
        declared_images = set(re.findall(r"\b[iu]?image[123]D\w*\s+(\w+)\s*;", text))
        section = False
        for line in r.stdout.splitlines():
            if line.endswith("reflection:"):
                section = line.startswith("Uniform reflection")
            elif section:
                name = line.split(":")[0].strip()
                samplers |= {name} & declared_samplers
                images |= {name} & declared_images
    made_images, made_samplers, _ = makes[vname]
    for name in sorted(n for n in images - made_images if not re.fullmatch(r"colorimg\d+", n)):
        problems.append(f"uses the image {name}, which shaders.properties doesn't make")
    for name in sorted(s for s in samplers if s.startswith("cg_") and s not in made_samplers):
        problems.append(f"uses the sampler {name}, which shaders.properties doesn't make")
    if len(samplers) > texture_unit_limit(rel.name):
        problems.append(f"{len(samplers)} texture units, over the {texture_unit_limit(rel.name)} Iris has for it")
    if len(images) > IMAGE_UNITS:
        problems.append(f"{len(images)} images, over the {IMAGE_UNITS} units: {sorted(images)}")
    return rel, vname, r, samplers, images, problems


most = []
seen = set()
with concurrent.futures.ThreadPoolExecutor(args.j) as pool:
    for rel, vname, r, samplers, images, problems in pool.map(run, jobs.items()):
        text = "\n".join(problems)
        if r.returncode != 0:
            text = "\n".join([l for l in r.stdout.splitlines() if "ERROR" in l or "error" in l][:6]) + r.stderr
        if text:
            fails += 1
            short = re.sub(r"ERROR: \S+:\d+:", "", text)
            if short not in seen:  # the same fault in many programs is told once
                seen.add(short)
                print(f"== {rel} [{vname}]\n{text}")
        most.append((len(samplers), len(images), str(rel), vname))
print(f"{count} programs, {len(jobs)} different, {fails} faults")
for n, i, rel, vname in sorted(most, reverse=True)[:2]:
    print(f"{n} samplers, {i} images: {rel} [{vname}]")
sys.exit(1 if fails else 0)
