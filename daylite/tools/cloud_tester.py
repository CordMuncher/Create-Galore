#!/usr/bin/env python3
"""Daylite's sky and clouds without the game: runs the pack's own programs for the air's tables, the frame's light and the
clouds' maps in a stand-in for Iris, then draws each view over an open sea (its water only a dark floor) with the pack's
own sky, clouds_seen, haze and tone curve. Seconds a picture instead of the game's minutes; the game (shaderpack2/tools/rig)
stays the proof. Vector's own tester (shaderpack2/tools/view_tester) takes the same views, so the two can lie side by side.

    python3 daylite/tools/cloud_tester.py OUT.png view [view ...]
        view = name:time,yaw,pitch[,height[,rain[,fov[,day]]]]     as view_tester.py has it
env: LEVEL (0..3: CLOUD_QUALITY, default 1; "0,1,2,3" a column for each), VECTOR (1: Vector's picture in the first column), W, H
(default 1280 x 720), CROP ("x,y,w,h"), POS ("x,z"), WEATHER ("amount,dark,heaped": the Winds & Weather mod's, see view_tester.py),
DEFS ("A=1 B=off"), FRAMES (default 17: the maps fill in sixteen), READS (1: also say how many texture reads a pixel takes for
its clouds, and save them as OUT-reads.png; READS_OF: only of these textures, a|b), TIMING (1: how long the clouds take on this machine), RAW (1: also OUT.npy, the
linear pictures), MOVE ("dx,dy,dz,dyaw,dpitch": a step before each of FRAMES extra pictures, for what pops: see steady()),
MIRROR (a file: the clouds as water mirrors them), SHADOW (a file: their shadows' map), FLY ("dx,dy,dz,speed": first come to the
view's place from there, so many blocks a second, for the lane a craft leaves).
Needs numpy, Pillow, moderngl and an OpenGL 4.3 context (Mesa's llvmpipe will do), and glslang-tools."""
import math, os, pathlib, re, subprocess, sys, tempfile, time

import moderngl
import numpy as np
from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
ROOT = pathlib.Path(os.environ.get("ROOT", HERE.parent / "shaders"))
VECTOR_TESTER = HERE.parents[1] / "shaderpack2" / "tools" / "view_tester" / "view_tester.py"
W, H = int(os.environ.get("W", 1280)), int(os.environ.get("H", 720))
FRAMES = int(os.environ.get("FRAMES", 17))
NEAR, FAR, SEA = 0.05, 8192.0, 62.9
os.environ.setdefault("LIBGL_ALWAYS_SOFTWARE", "1")

DRAW = r"""
#include "/lib/settings.glsl"
#include "/lib/sky.glsl"
#include "/lib/clouds.glsl"
#include "/lib/haze.glsl"
#include "/lib/post.glsl"
layout(local_size_x = 8, local_size_y = 8) in;
layout(rgba32f) uniform image2D vt_out;
uniform int vt_what; // 0 the picture, 1 linear light, 2 the clouds alone, 3 their texture reads
uniform vec3 vt_around;
void main() {
    ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
    vec4 v = gbufferProjectionInverse * vec4((vec2(texel) + 0.5) / render_size() * 2.0 - 1.0, 1.0, 1.0);
    vec3 dir = normalize(mat3(gbufferModelViewInverse) * (v.xyz / v.w));
    float far = dir.y < 0.0 ? (cameraPosition.y - SEA_Y) / -dir.y : cloud_far_sky;
    bool sea = far < FAR_END;
    vec4 clouds = vec4(0.0, 0.0, 0.0, 1.0);
    if (!sea || cameraPosition.y > cloud_bottom()) {
        clouds = clouds_seen(texel, dir, sea ? far : cloud_far_sky);
    }
    vec3 c = clouds.rgb;
    if (vt_what < 2) {
        vec3 behind = sea ? haze_over(vec3(0.02, 0.05, 0.09) * g_sky_up.rgb * 3.0, dir, far, 1.0, FAR_END) : sky(dir, true);
        c += behind * clouds.a;
        if (vt_what == 0) {
            c = mix(c, vt_around * vec3(1.08, 1.0, 0.9), 0.08 * BLOOM_STRENGTH); // the bloom, as an even veil
            c = linear_to_srgb(grade(tone_curve(c * exposure_scale())));
        }
    }
    imageStore(vt_out, ivec2(texel.x, int(render_size().y) - 1 - texel.y), vec4(c, vt_what == 3 ? VT_READS : clouds.a));
}
""".replace("SEA_Y", str(SEA)).replace("FAR_END", "8000.0")

COUNT = r"""
int vt_reads = 0;
vec4 vt_lod(sampler3D s, vec3 p, float l) { vt_reads++; return textureLod(s, p, l); }
vec4 vt_lod(sampler2D s, vec2 p, float l) { vt_reads++; return textureLod(s, p, l); }
vec4 vt_fetch(sampler2D s, ivec2 p, int l) { vt_reads++; return texelFetch(s, p, l); }
uvec4 vt_fetch(usampler2D s, ivec2 p, int l) { vt_reads++; return texelFetch(s, p, l); }
"""


def expand(text):
    out = []
    for line in text.split("\n"):
        m = re.match(r'\s*#include\s+"/([^"]+)"', line)
        out.append(expand((ROOT / m.group(1)).read_text()) if m else line)
    return "\n".join(out)


ctx = None


class Program:
    def __init__(self, text, options, name):
        body = re.sub(r"#version[^\n]*\n", "", expand(text))
        for k, v in options.items():
            if v in ("on", "off"):
                body = re.sub(r"(?m)^(//)?#define %s\b[^\n]*" % k, ("" if v == "on" else "//") + "#define " + k, body)
            else:
                body = re.sub(r"(?m)^#define %s [^\n/]*" % k, "#define %s %s " % (k, v), body)
        head = "#version 430 core\n#define MC_VERSION 12101\n#define MC_HAND_DEPTH 0.125\n#define IS_IRIS\n"
        count = "VT_READS" in body and os.environ.get("READS") == "1"
        body = body.replace("VT_READS", "float(vt_reads)" if count else "0.0")
        if count:
            of = os.environ.get("READS_OF", r"(?!cg_globals)\w+") # (the frame's few values cost next to nothing)
            body = re.sub(r"\btextureLod\((?=(%s)\b)" % of, "vt_lod(", body)
            body = re.sub(r"\btexelFetch\((?=(%s)\b)" % of, "vt_fetch(", body)
        with tempfile.TemporaryDirectory() as tmp:
            f = pathlib.Path(tmp) / "p.comp"
            f.write_text(head + (COUNT if count else "") + body)
            r = subprocess.run(["glslangValidator", "-E", str(f)], capture_output=True, text=True)
            if r.returncode:
                sys.exit("%s: %s" % (name, (r.stdout + r.stderr)[-3000:]))
            body = r.stdout
        self.images = []

        def unit(m):
            if m.group(4) not in self.images:
                self.images.append(m.group(4))
            return "layout(%s, binding = %d) %suniform %s %s;" % (m.group(1), self.images.index(m.group(4)), m.group(2), m.group(3), m.group(4))
        body = re.sub(r"layout\((\w+)\)\s*((?:readonly |writeonly |coherent )*)uniform (\w+) (\w+);", unit, body)
        try:
            self.prog = ctx.compute_shader(body)
        except Exception as e:  # noqa: BLE001
            pathlib.Path("/tmp/cloud-tester-fail.comp").write_text(body)
            sys.exit("%s doesn't compile (/tmp/cloud-tester-fail.comp): %s" % (name, str(e)[:3000]))
        g = re.search(r"const ivec3 workGroups = ivec3\((\d+), (\d+), (\d+)\);", body)
        self.groups = tuple(int(v) for v in g.groups()) if g else (math.ceil(W / 8), math.ceil(H / 8), 1)

    def run(self, uniforms, samplers, images):
        for i, n in enumerate(self.images):
            images[n].bind_to_image(i, read=True, write=True)
        unit = 0
        for n in self.prog:
            member = self.prog[n]
            if not isinstance(member, moderngl.Uniform):
                continue
            if n in samplers:
                samplers[n].use(unit)
                member.value = unit
                unit += 1
            elif n in uniforms:
                member.value = uniforms[n]
            elif n.startswith("cg_") and n.endswith("_tex"):
                sys.exit("the tester has no " + n) # left at unit 0 it would clash with another kind, and nothing would run
        self.prog.run(*self.groups)
        ctx.memory_barrier()


def image(size, comps, dtype, linear=False):
    t = ctx.texture(size, comps, dtype=dtype)
    t.filter = (moderngl.LINEAR,) * 2 if linear else (moderngl.NEAREST,) * 2
    t.repeat_x = t.repeat_y = False
    return t


def baked(name, size, comps):
    data = (ROOT / "textures" / name).read_bytes()
    t = ctx.texture3d(size, comps, data) if len(size) == 3 else ctx.texture(size, comps, data)
    t.filter = (moderngl.LINEAR, moderngl.LINEAR)
    t.repeat_x = t.repeat_y = True
    if len(size) == 3:
        t.repeat_z = True
    return t


def mat(m):
    return tuple(np.asarray(m, "f4").T.flatten())


class Sky:
    """The pack at one level of its clouds, with its own tables."""

    def __init__(self, level):
        rows = lambda what: tuple(int(v) for v in re.search(r"image\.%s = .* (\d+) (\d+)$" % what, (ROOT / "shaders.properties").read_text(), re.M).groups())
        self.out = image((W, H), 4, "f4")
        self.sky = image(rows("cg_sky_img"), 4, "f2", True)
        self.globals = image(rows("cg_globals_img"), 4, "f4")
        self.palette = image(rows("cg_palette_img"), 1, "u4")
        self.palette.write(bytes(self.palette.width * self.palette.height * 4))
        self.data = image(rows("cg_data_img"), 1, "u4")
        moon = Image.open(ROOT / "textures" / "moon.png").convert("RGBA")
        moon_tex = ctx.texture(moon.size, 4, moon.tobytes())
        self.images = {"cg_sky_img": self.sky, "cg_globals_img": self.globals, "cg_data_img": self.data, "vt_out": self.out}
        world = ctx.texture3d((8, 8, 8), 1, dtype="u4")
        world.filter = (moderngl.NEAREST, moderngl.NEAREST)
        self.samplers = {"cg_world_tex": world, "cg_sky_tex": self.sky, "cg_globals_tex": self.globals, "cg_palette_tex": self.palette, "cg_moon": moon_tex}
        for line in re.findall(r"^customTexture\.(cg_cloud_\w+) = textures/(\S+) TEXTURE_[23]D (\w+) ([\d ]+) \w+ \w+$", (ROOT / "shaders.properties").read_text(), re.M):
            self.samplers[line[0]] = baked(line[1], tuple(int(v) for v in line[3].split()), {"R8": 1, "RG8": 2, "RGBA8": 4}[line[2]])
        options = {"CLOUD_QUALITY": str(level)}
        options.update(d.split("=") for d in os.environ.get("DEFS", "").split())
        self.passes = {n: Program((ROOT / (n + ".csh")).read_text(), options, n) for n in ("setup", "setup1", "begin", "begin1", "begin4")}
        self.draw = Program(DRAW, options, "draw")

    def weather(self, cam):
        spec = os.environ.get("WEATHER")
        if spec:
            a, d, h = (float(v) for v in spec.split(","))
            word = 1 << 31 | round(a * 4095) | round(d * 127) << 12 | round(h * 100) << 19 | 10 << 26
            self.palette.write(np.full(4096, word, np.uint32).tobytes(), viewport=(0, 880, 4096, 1))

    def uniforms(self, spec, step=0, move=(0.0,) * 5):
        v = [float(x) for x in spec.split(",")]
        v += [66.0, 0.0, 70.0, 3.0][len(v) - 3:]
        ticks, yaw, pitch, height, rain, fov, day = v
        px, pz = (float(x) for x in os.environ.get("POS", "0,0").split(","))
        cam = np.array([px + 0.5, height, pz + 0.5]) + np.array(move[:3]) * step
        y, p = math.radians(yaw + move[3] * step), math.radians(pitch + move[4] * step)
        ahead = np.array([-math.sin(y) * math.cos(p), -math.sin(p), math.cos(y) * math.cos(p)])
        right = np.cross(ahead, [0.0, 1.0, 0.0])
        right /= np.linalg.norm(right)
        view = np.eye(4)
        view[:3, :3] = [right, np.cross(right, ahead), -ahead]
        f = 1.0 / math.tan(math.radians(fov) / 2.0)
        proj = np.array([[f * H / W, 0, 0, 0], [0, f, 0, 0], [0, 0, (FAR + NEAR) / (NEAR - FAR), 2 * FAR * NEAR / (NEAR - FAR)], [0, 0, -1, 0]])
        # Minecraft's own clock: the sun a little quicker near the horizon than overhead.
        turn = (ticks / 24000.0 - 0.25) % 1.0
        a = 2.0 * math.pi * (turn * 2.0 + (0.5 - math.cos(turn * math.pi) / 2.0)) / 3.0
        tilt = math.radians(float(re.search(r"sunPathRotation = ([-\d.]+);", (ROOT / "lib/settings.glsl").read_text()).group(1)))
        sun = np.array([-math.sin(a), math.cos(a) * math.cos(tilt), math.cos(a) * math.sin(tilt)])
        whole = tuple(int(math.floor(c)) for c in cam)
        part = tuple(float(c - math.floor(c)) for c in cam)
        return {
            "viewWidth": float(W), "viewHeight": float(H), "taau_render_scale": (1.0, 1.0), "cameraPosition": tuple(cam),
            "cameraPositionInt": whole, "cameraPositionFract": part, "previousCameraPositionInt": whole, "previousCameraPositionFract": part,
            "gbufferModelView": mat(view), "gbufferModelViewInverse": mat(np.linalg.inv(view)), "gbufferPreviousModelView": mat(view),
            "gbufferProjection": mat(proj), "gbufferProjectionInverse": mat(np.linalg.inv(proj)), "gbufferPreviousProjection": mat(proj),
            "sunPosition": tuple(view[:3, :3] @ sun * 100.0), "shadowLightPosition": tuple(view[:3, :3] @ (sun if sun[1] > 0 else -sun) * 100.0),
            "worldTime": int(ticks) % 24000, "worldDay": int(day), "moonPhase": int(os.environ.get("MOON", 0)), "rainStrength": rain,
            "cloudHeight": 192.0, "biome_precipitation": 1, "frameTime": float(os.environ.get("FRAME_TIME", 1 / 60.0)), "near": NEAR,
            "far": 512.0, "isEyeInWater": 0, "eyeBrightnessSmooth": (0, 240), "fogColor": (0.6, 0.7, 1.0),
        }, cam

    def frame(self, u, number):
        u["frameCounter"] = number
        u.setdefault("frameTimeCounter", 10.0 + number / 60.0)
        for n in ("setup", "setup1") if number == 0 else ():
            self.passes[n].run(u, self.samplers, self.images)
        for n in ("begin", "begin1", "begin4"):
            self.passes[n].run(u, self.samplers, self.images)

    def fly(self, spec, way):
        """Comes to the view's place in a straight line, twenty frames a second, and says at which frame it is then."""
        *off, speed = way
        frames = max(int(20.0 * math.dist(off, (0.0, 0.0, 0.0)) / speed), 1)
        before = None
        for k in range(frames + 1):
            u, cam = self.uniforms(spec, k - frames, tuple(-v / frames for v in off) + (0.0, 0.0))
            if before is not None:
                u["previousCameraPositionInt"], u["previousCameraPositionFract"] = before
            before = u["cameraPositionInt"], u["cameraPositionFract"]
            u["frameTime"] = 0.05
            u["frameCounter"], u["frameTimeCounter"] = k, 10.0 + 0.05 * k
            for n in ("setup", "setup1", "begin", "begin1") if k == 0 else ("begin",):
                self.passes[n].run(u, self.samplers, self.images)
        return frames + 1

    def look(self, u, what):
        self.draw.run(dict(u, vt_what=what), self.samplers, self.images)
        ctx.finish()
        return np.frombuffer(self.out.read(), np.float32).reshape(H, W, 4)

    def picture(self, u):
        light = self.look(u, 1)[..., :3].copy()
        u["vt_around"] = tuple(float(v) for v in np.minimum(light, 4.0).mean((0, 1)))
        return light, (np.clip(self.look(u, 0)[..., :3], 0, 1) * 255 + 0.5).astype(np.uint8)


def crop(a):
    if not os.environ.get("CROP"):
        return a
    x, y, w, h = (int(v) for v in os.environ["CROP"].split(","))
    return a[y:y + h, x:x + w]


def vector(views, folder):
    """Vector's own pictures of the views, from its tester."""
    subprocess.run([sys.executable, str(VECTOR_TESTER), str(folder / "v.png"), *views], check=True, stdout=subprocess.DEVNULL,
                   env={**{k: v for k, v in os.environ.items() if k not in ("ROOT", "DEFS", "TIMING", "RAW", "MOVE", "MIRROR", "FLY")},
                        "W": str(W), "H": str(H), "COLS": "1", "LABEL": "0", "FRAMES": "5"})
    whole = np.asarray(Image.open(folder / "v.png"))
    return [whole[i * H:(i + 1) * H] for i in range(len(views))]


def steady(sky, spec, move):
    """How many pixels jump for one picture only while the camera moves on in small steps: what an upscaler can't smooth."""
    seen = []
    for k in range(5):
        u, cam = sky.uniforms(spec, k, move)
        sky.frame(u, 100000 + k)
        seen.append(np.sqrt(np.maximum(sky.look(u, 1)[..., :3], 0.0)).max(-1))
    top = max(float(np.percentile(seen[0], 99)), 1e-3)
    jumps = [np.abs(b - 0.5 * (a + c)) > 0.1 * top for a, b, c in zip(seen, seen[1:], seen[2:])]
    return 100.0 * float(np.mean(jumps))


def main():
    global ctx
    out, views = sys.argv[1], sys.argv[2:]
    if not views:
        sys.exit(__doc__)
    levels = os.environ.get("LEVEL", "1").split(",")
    try:
        ctx = moderngl.create_standalone_context(require=430, backend="egl")
    except Exception:  # noqa: BLE001
        ctx = moderngl.create_standalone_context(require=430)
    columns, raws = [], []
    with tempfile.TemporaryDirectory() as tmp:
        if os.environ.get("VECTOR") == "1":
            columns.append(("Vector", [crop(a) for a in vector(views, pathlib.Path(tmp))]))
    for level in levels:
        sky = Sky(level)
        shown = []
        for v in views:
            name, spec = v.split(":")
            u, cam = sky.uniforms(spec)
            sky.weather(cam)
            flown = sky.fly(spec, [float(x) for x in os.environ["FLY"].split(",")]) if os.environ.get("FLY") else 0
            for k in range(FRAMES):
                if flown:
                    u["frameTimeCounter"] = 10.0 + 0.05 * flown + k / 60.0
                sky.frame(u, k + flown)
            light, picture = sky.picture(u)
            raws.append(light)
            shown.append(crop(picture))
            says = "level %s %-14s" % (level, name)
            if os.environ.get("READS") == "1":
                through = sky.look(u, 2)[..., 3].copy()
                reads = sky.look(u, 3)[..., 3].copy()
                on = through < 0.02
                says += "  reads a pixel %5.1f, at most %d (on a cloud %.1f, over %.0f%%)" % (reads.mean(), reads.max(), reads[on].mean() if on.any() else 0, 100 * on.mean())
                Image.fromarray(np.clip(reads * 4, 0, 255).astype(np.uint8)).save(os.path.splitext(out)[0] + "-reads.png")
            if os.environ.get("TIMING") == "1":
                times = {}
                for what, run in (("maps", lambda: sky.passes["begin4"].run(u, sky.samplers, sky.images)),
                                  ("clouds", lambda: sky.draw.run(dict(u, vt_what=2), sky.samplers, sky.images))):
                    took = []
                    for _ in range(7):
                        ctx.finish()
                        t = time.perf_counter()
                        run()
                        ctx.finish()
                        took.append(1000 * (time.perf_counter() - t))
                    times[what] = sorted(took)[2]
                says += "  " + "  ".join("%s %.0f ms" % t for t in times.items())
            if os.environ.get("MOVE"):
                says += "  jumps %.3f%%" % steady(sky, spec, tuple(float(x) for x in os.environ["MOVE"].split(",")))
            if says.strip() != ("level %s %s" % (level, name)).strip():
                print(says, flush=True)
            table = np.frombuffer(sky.sky.read(), np.float16).reshape(sky.sky.height, 256, 4).astype(np.float32)
            if os.environ.get("MIRROR"):
                t = table[1084:1180]
                c = np.array([0.1, 0.25, 0.6]) * t[..., 3:] + t[..., :3]
                Image.fromarray((np.clip(c * 1.2, 0, 1) ** (1 / 2.2) * 255).astype(np.uint8)[::-1]).resize((1024, 384)).save(os.environ["MIRROR"])
            if os.environ.get("SHADOW"):
                Image.fromarray((np.clip(table[312:568, :, 0], 0, 1) * 255).astype(np.uint8)).resize((768, 768)).save(os.environ["SHADOW"])
        columns.append(("level " + level, shown))
    h, w = columns[0][1][0].shape[:2]
    sheet = Image.new("RGB", (w * len(columns), h * len(views)))
    draw = ImageDraw.Draw(sheet)
    for x, (title, pictures) in enumerate(columns):
        for y, p in enumerate(pictures):
            sheet.paste(Image.fromarray(p), (x * w, y * h))
            draw.text((x * w + 4, y * h + 4), "%s, %s" % (title, views[y].split(":")[0]), fill=(255, 255, 0))
    sheet.save(out)
    if os.environ.get("RAW") == "1":
        np.save(os.path.splitext(out)[0] + ".npy", np.stack(raws))


if __name__ == "__main__":
    main()
