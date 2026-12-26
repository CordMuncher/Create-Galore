#!/usr/bin/env python3
"""A film of the pack's wind without the game, in seconds: a meadow with flowers, a wood and a lantern, moved by the
pack's own code (shaders/lib/plants.glsl and what it includes) and drawn plainly, to tune how things move. The rig shows
how they look (rig/clip.sh).

    wind_tester.py OUT.mp4 [seconds=8] [start=0] [rain=0] [eye=x,y,z] [at=x,y,z] [size=960x540] [fps=24]
    wind_tester.py OUT.png frames=6 ...      # stills a second apart, side by side
    wind_tester.py steady [near=8]           # how much the edge of plants' shadows hops about (see steady())

Needs moderngl (EGL), numpy, Pillow, ffmpeg, and the game's jar for the textures (JAR=, default the rig's)."""
import io, math, os, pathlib, re, subprocess, sys, zipfile
import moderngl, numpy as np
from PIL import Image

SHADERS = pathlib.Path(os.environ.get('ROOT', pathlib.Path(__file__).resolve().parent.parent / 'shaders'))
JAR = os.environ.get('JAR', '/home/user/cg-client/versions/1.21.1/1.21.1.jar')
GRASS, FLOWER, LOW, HIGH, TURF, LEAVES, LANTERN, STILL = 20, 21, 22, 23, 27, 3, 138, 0


def expand(name, seen):
    out = []
    for line in (SHADERS / name.lstrip('/')).read_text().splitlines():
        m = re.match(r'\s*#include "(.*)"', line)
        if not m:
            out.append(line)
        elif m[1] not in seen:
            seen.add(m[1])
            out.append(expand(m[1], seen))
    return '\n'.join(out)


VERTEX = '#version 430\n' + expand('/lib/plants.glsl', set()) + '\n' + expand('/lib/foliage.glsl', {'/lib/settings.glsl', '/lib/common.glsl', '/lib/gust.glsl'}) + '''
uniform mat4 clip_from_world;
uniform float seconds;
uniform float reach; // how far off things still sway
in vec3 pos; in vec2 uv; in float layer; in float kind; in vec3 to_middle; in vec3 normal; in vec3 color;
out vec3 v_uv; out vec3 v_color; out vec3 v_world; out float v_soft;
void main() {
    int number = int(kind + 0.5);
    vec3 scene = pos - cameraPosition;
    vec3 moved = vec3(0.0);
    vec3 foot = plant_foot(number, scene, to_middle);
    if (plant_moves(number)) {
        moved = plant_offset(number, scene, to_middle, normal, 1.0, false, reach, seconds, wash_at(foot), crowd_at(foot));
    }
    v_uv = vec3(uv, layer);
    v_color = color;
    v_soft = number == LEAVES ? 0.008 : number >= 20 && number <= 23 ? 0.005 : 0.002; // what a plant's own shade doesn't reach
    float h = number == LOW ? 0.5 * (0.5 - to_middle.y) : number == HIGH ? 0.5 * (1.5 - to_middle.y) : 0.5 - to_middle.y;
    if (number >= 20 && number <= 23) v_color *= mix(0.6, 1.08, h);
    if (number == LEAVES) v_color *= 0.72 + 0.28 * normal.y + 0.1 * normal.x;
    if (number == TURF || number == GRASS || number == LOW || number == HIGH) {
        v_color *= meadow_family(gust_place(scene)) * gust_sheen(gust_at(gust_place(number == TURF ? scene : foot), seconds));
    }
    v_world = pos + moved;
    gl_Position = clip_from_world * vec4(v_world, 1.0);
}'''.replace('LOW', '22').replace('HIGH', '23').replace('LEAVES', '3').replace('TURF', '27').replace('GRASS', '20')

FRAGMENT = '''#version 430
uniform sampler2DArray blocks; uniform sampler2DShadow shade; uniform mat4 shade_from_world; uniform bool depth_only;
in vec3 v_uv; in vec3 v_color; in vec3 v_world; in float v_soft; out vec4 o;
void main() {
    vec4 t = texture(blocks, v_uv);
    if (t.a < 0.3) discard;
    if (depth_only) { o = vec4(1.0); return; }
    vec4 s = shade_from_world * vec4(v_world, 1.0);
    float lit = 0.0;
    for (int i = 0; i < 9; i++) lit += texture(shade, s.xyz * 0.5 + 0.5 + vec3(i % 3 - 1, i / 3 - 1, 0.0) * 0.0006 - vec3(0, 0, v_soft)) / 9.0;
    vec3 c = t.rgb * v_color * mix(vec3(0.85, 1.0, 1.25), vec3(1.9, 1.8, 1.6), lit);
    o = vec4(min(c, 1.0), 1.0);
}'''


def look(eye, at, fov, aspect, near=0.1, far=400.0):
    f = np.subtract(at, eye).astype(float); f /= np.linalg.norm(f)
    r = np.cross(f, (0, 1, 0)); r /= np.linalg.norm(r)
    u = np.cross(r, f)
    v = np.eye(4); v[0, :3], v[1, :3], v[2, :3] = r, u, -f
    v[:3, 3] = -v[:3, :3] @ np.array(eye, float)
    t = 1 / math.tan(math.radians(fov) / 2)
    p = np.array([[t / aspect, 0, 0, 0], [0, t, 0, 0], [0, 0, (far + near) / (near - far), 2 * far * near / (near - far)], [0, 0, -1, 0]])
    return p @ v


def ortho(eye, at, half, depth):
    f = np.subtract(at, eye).astype(float); f /= np.linalg.norm(f)
    r = np.cross(f, (0, 1, 0)); r /= np.linalg.norm(r)
    u = np.cross(r, f)
    v = np.eye(4); v[0, :3], v[1, :3], v[2, :3] = r / half, u / half, f / depth
    v[:3, 3] = -v[:3, :3] @ np.array(at, float)
    return v


class Field:
    """Quads: a meadow 160 blocks across, a wood along its far side."""

    def __init__(self, seed=3):
        self.rows = []
        rng = np.random.default_rng(seed)
        green, leaf = (0.57, 0.74, 0.35), (0.42, 0.62, 0.25)
        for x in range(-80, 80):
            for z in range(-110, 30):
                self.face((x, -1, z), 1, TURF, 5, green, sprite=5)
                d = rng.random()
                if d < 0.5:
                    self.cross((x, 0, z), GRASS, 0, green, rng)
                elif d < 0.58:
                    o = rng.random(2) * 0.5 - 0.25
                    self.cross((x, 0, z), LOW, 1, green, o)
                    self.cross((x, 1, z), HIGH, 2, green, o)
                elif d < 0.6:
                    self.cross((x, 0, z), FLOWER, 3, (1, 1, 1), rng)
        for _ in range(26):
            self.tree(int(rng.integers(-70, 70)), int(rng.integers(-100, -34)), int(rng.integers(4, 9)), rng, leaf)
        self.tree(9, -9, 5, rng, leaf)
        for y in range(3):
            for s in range(2, 6):
                self.face((-4, y, -7), s, STILL, 7, (1, 1, 1))
        self.box((-3, 1, -7), (5, 0, 5), (11, 9, 11), LANTERN)
        for s in range(6):
            self.face((-3, 2, -7), s, STILL, 7, (1, 1, 1))
        a = np.array(self.rows, 'f4')
        self.data = a.reshape(-1, a.shape[-1])

    def quad(self, block, corners, uvs, kind, layer, normal, color):
        m = np.array(block) + 0.5
        v = [(*c, *t, layer, kind, *(m - c), *normal, *color) for c, t in zip(corners, uvs)]
        self.rows += [v[i] for i in (0, 1, 2, 0, 2, 3)]

    def cross(self, block, kind, layer, color, rng):
        ox, oz = (rng.random(2) * 0.5 - 0.25) if hasattr(rng, 'random') else rng
        x, y, z = block
        for (a, b), (c, d) in (((.1, .1), (.9, .9)), ((.1, .9), (.9, .1))):
            self.quad(block, [np.array(p) for p in ((x + a + ox, y, z + b + oz), (x + c + ox, y, z + d + oz), (x + c + ox, y + 1, z + d + oz), (x + a + ox, y + 1, z + b + oz))],
                      ((0, 1), (1, 1), (1, 0), (0, 0)), kind, layer, (0, 1, 0), color)

    def face(self, block, side, kind, layer, color, sprite=None):
        x, y, z = block
        n = [(0, -1, 0), (0, 1, 0), (0, 0, -1), (0, 0, 1), (-1, 0, 0), (1, 0, 0)][side]
        n = np.array(n, float)
        a = np.array((1, 0, 0) if side != 4 and side != 5 else (0, 0, 1), float)
        b = np.cross(n, a)
        m = np.array(block) + 0.5 + n * 0.5
        c = [m - a * .5 - b * .5, m + a * .5 - b * .5, m + a * .5 + b * .5, m - a * .5 + b * .5]
        self.quad(block, c, ((0, 1), (1, 1), (1, 0), (0, 0)), kind, layer, n, color)

    def box(self, block, lo, hi, kind):
        lo, hi = np.array(block) + np.array(lo) / 16, np.array(block) + np.array(hi) / 16
        for n, a, b in ((0, 1, 2), (1, 2, 0), (2, 0, 1)):
            for side in (0, 1):
                c = []
                for s, t in ((0, 0), (1, 0), (1, 1), (0, 1)):
                    p = np.zeros(3); p[n] = (lo, hi)[side][n]; p[a] = (lo, hi)[s][a]; p[b] = (lo, hi)[t][b]; c.append(p)
                normal = np.zeros(3); normal[n] = 2 * side - 1
                self.quad(block, c, ((0, 0), (0, 0), (0, 0), (0, 0)), kind, 6, normal, (1.6, 1.2, 0.7))

    def tree(self, x, z, h, rng, color):
        crown = set()
        for dx in range(-3, 4):
            for dy in range(-2, 4):
                for dz in range(-3, 4):
                    if dx * dx + dy * dy * 1.4 + dz * dz < 7.5 + rng.random() * 3:
                        crown.add((x + dx, h + dy, z + dz))
        for y in range(0, h + 1):
            for s in range(2, 6):
                self.face((x, y, z), s, STILL, 7, (1, 1, 1))
        for (a, b, c) in crown:
            for s, d in enumerate(((0, -1, 0), (0, 1, 0), (0, 0, -1), (0, 0, 1), (-1, 0, 0), (1, 0, 0))):
                if (a + d[0], b + d[1], c + d[2]) not in crown:
                    self.face((a, b, c), s, LEAVES, 4, color)


def textures():
    jar = zipfile.ZipFile(JAR)
    out = np.zeros((8, 16, 16, 4), 'u1')
    for i, name in enumerate(('short_grass', 'tall_grass_bottom', 'tall_grass_top', 'dandelion', 'oak_leaves', 'grass_block_top', None, 'oak_log')):
        if name:
            out[i] = np.asarray(Image.open(io.BytesIO(jar.read(f'assets/minecraft/textures/block/{name}.png'))).convert('RGBA'))[:16, :16]
        else:
            out[i] = 255
    return out


class Film:
    def __init__(self, size, rain):
        self.size = size
        self.ctx = moderngl.create_context(standalone=True, backend='egl')
        self.prog = self.ctx.program(vertex_shader=VERTEX, fragment_shader=FRAGMENT)
        data = Field().data
        names, widths = ['pos', 'uv', 'layer', 'kind', 'to_middle', 'normal', 'color'], [3, 2, 1, 1, 3, 3, 3]
        keep = [(n if n in self.prog else None, w) for n, w in zip(names, widths)]
        fmt = ' '.join(f'{w}f' if n else f'{w * 4}x' for n, w in keep)
        self.vao = self.ctx.vertex_array(self.prog, [(self.ctx.buffer(data.tobytes()), fmt, *[n for n, _ in keep if n])])
        t = textures()
        self.tex = self.ctx.texture_array((16, 16, 8), 4, t.tobytes())
        self.tex.filter = (moderngl.NEAREST_MIPMAP_LINEAR, moderngl.NEAREST); self.tex.build_mipmaps()
        self.map = self.ctx.depth_texture((2048, 2048)); self.map.compare_func = '<='
        self.map_fbo = self.ctx.framebuffer(depth_attachment=self.map)
        self.msaa = self.ctx.framebuffer([self.ctx.renderbuffer(size, 3, samples=4)], self.ctx.depth_renderbuffer(size, samples=4))
        self.fbo = self.ctx.framebuffer([self.ctx.renderbuffer(size, 3)])
        self.set(rainStrength=rain, thunderStrength=max(0.0, rain - 1.0))
        self.ctx.enable(moderngl.DEPTH_TEST)

    def set(self, **kv):
        for k, v in kv.items():
            if k in self.prog:
                self.prog[k].value = v

    def draw(self, eye, at, seconds, shadow_reach=44.0, still=False, fov=65):
        whole = [math.floor(c) for c in eye]
        self.set(cameraPosition=tuple(eye), cameraPositionInt=tuple(whole), cameraPositionFract=tuple(c - w for c, w in zip(eye, whole)))
        sun = np.array(eye) * (1, 0, 1) + np.array((40, 60, 25))
        light = ortho(sun, np.array(eye) * (1, 0, 1), 60, 120)
        aspect = self.size[0] / self.size[1]
        self.tex.use(0); self.map.use(1)
        # (The block grid's samplers on units of their own: there is no grid here, they read nothing.)
        self.set(blocks=0, shade=1, cg_world_tex=2, cg_palette_tex=3, cg_atlas=4, seconds=seconds)
        self.prog['shade_from_world'].write(light.T.astype('f4').tobytes())
        self.map_fbo.use(); self.map_fbo.clear(depth=1.0)
        self.set(depth_only=True, reach=shadow_reach)
        self.prog['clip_from_world'].write(light.T.astype('f4').tobytes())
        self.vao.render()
        self.msaa.use(); self.msaa.clear(0.62, 0.76, 0.9, depth=1.0)
        self.set(depth_only=False, reach=0.001 if still else 160.0)
        self.prog['clip_from_world'].write(look(eye, at, fov, aspect).T.astype('f4').tobytes())
        self.vao.render()
        self.ctx.copy_framebuffer(self.fbo, self.msaa)
        return np.frombuffer(self.fbo.read(components=3), 'u1').reshape(self.size[1], self.size[0], 3)[::-1]


def main():
    out, args = sys.argv[1], dict(a.split('=') for a in sys.argv[2:])
    size = tuple(map(int, args.get('size', '960x540').split('x')))
    eye = tuple(map(float, args.get('eye', '0,5,14').split(',')))
    at = tuple(map(float, args.get('at', '0,1,-14').split(',')))
    start, seconds, fps = float(args.get('start', 0)), float(args.get('seconds', 8)), int(args.get('fps', 24))
    film = Film(size, float(args.get('rain', 0)))
    if out.endswith('.png'):
        n = int(args.get('frames', 6))
        shots = [film.draw(eye, at, start + i * float(args.get('step', 1))) for i in range(n)]
        rows = [np.hstack(shots[i:i + 3]) for i in range(0, n, 3)]
        Image.fromarray(np.vstack(rows)).save(out)
        return
    enc = subprocess.Popen(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', '%dx%d' % size, '-r', str(fps),
                            '-i', '-', '-c:v', 'libx264', '-crf', '21', '-pix_fmt', 'yuv420p', out], stdin=subprocess.PIPE)
    for i in range(int(seconds * fps)):
        enc.stdin.write(film.draw(eye, at, start + i / fps).tobytes())
    enc.stdin.close(); enc.wait()


main()
