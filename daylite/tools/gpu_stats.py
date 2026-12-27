#!/usr/bin/env python3
"""What a graphics card's compiler makes of every program of the pack, without a card: Mesa's AMD driver (RADV) on a null
device, as shaderpack2/tools/gpu_stats.py does for compute programs, and here the vertex and fragment programs too.
Each at the four levels, so a line reads: this program, on Low, Medium, High and Ultra.

    python3 daylite/tools/gpu_stats.py [part of a name ...] [--root SHADERS] [--levels low,ultra] [--json OUT]
                                       [--also NAME=VALUE ...]   (options on top of the level's)
                                       [--worlds]                the Nether's and the End's programs too
                                       [--ways]                and what each way through the long programs costs: a kind
                                                                 of block, the sky, near and far land

cycles: the compiler's guess of how long a wave keeps a core busy (its loops counted as eight turns, half of each branch);
tex: texture and image looks in the code (a loop's counted once); regs: vector registers. AMD's numbers are for comparing a
program with itself before and after a change, and with other programs in the rough; frame_price.py turns them into
milliseconds. Needs pip's vulkan, glslang-tools, spirv-tools, mesa-vulkan-drivers. Colorwheel's programs are left out:
Colorwheel writes half of them."""
import argparse, concurrent.futures, json, os, pathlib, re, subprocess, sys, tempfile

os.environ.setdefault("RADV_FORCE_FAMILY", "navi31")
for icd in ("/usr/share/vulkan/icd.d/radeon_icd.json", "/usr/share/vulkan/icd.d/radeon_icd.x86_64.json"):
    if os.path.exists(icd):
        os.environ.setdefault("VK_ICD_FILENAMES", icd)

PACK = pathlib.Path(__file__).resolve().parent.parent
MACROS = """#define MC_VERSION 12101
#define MC_GL_VERSION 460
#define MC_GLSL_VERSION 460
#define MC_RENDER_STAGE_MOON 5
#define MC_HAND_DEPTH 0.125
#define IS_IRIS
#define DISTANT_HORIZONS
#define UPSCALING
#define DH_BLOCK_UNKNOWN 0
#define DH_BLOCK_LEAVES 1
#define DH_BLOCK_WOOD 3
#define DH_BLOCK_METAL 4
#define DH_BLOCK_LAVA 6
#define DH_BLOCK_WATER 12
#define DH_BLOCK_GRASS 13
#define DH_BLOCK_ILLUMINATED 15
"""
# What the compatibility profile hands a program and Vulkan doesn't, by other names.
OLD_INPUTS = {"gl_Vertex": "vec4", "gl_Normal": "vec3", "gl_Color": "vec4", "gl_MultiTexCoord0": "vec4", "gl_MultiTexCoord1": "vec4"}
OLD_UNIFORMS = {"gl_ModelViewMatrix": "mat4", "gl_ProjectionMatrix": "mat4", "gl_ModelViewProjectionMatrix": "mat4", "gl_NormalMatrix": "mat3"}


def levels_of(root):
    """{level: {option: value}} from the profile lines."""
    found = {}
    text = (root / "shaders.properties").read_text()
    for name, line in re.findall(r"^profile\.(\w+)\s*=\s*(.*)$", text, re.M):
        options = {}
        for word in line.split():
            if word.startswith("profile."):
                options.update(found.get(word[8:].lower(), {}))
            elif re.search("[:=]", word):
                key, value = re.split("[:=]", word)
                options[key] = value
            else:
                options[word.lstrip("!")] = not word.startswith("!")
        found[name.lower()] = options
    return found


def with_options(text, options):
    for name, to in options.items():
        if to in (True, False, "true", "false"):
            text = re.sub(rf"^(//)?#define {name}[ \t]*(?=$|//)", ("" if to in (True, "true") else "//") + f"#define {name} ", text, flags=re.M)
        else:
            text = re.sub(rf"^((?:#define|const \w+) {name}(?: =)? )[-\w.]+", rf"\g<1>{to}", text, flags=re.M)
    return text


def expand(root, path, options):
    text = path.read_text()
    if path.name == "settings.glsl":
        text = with_options(text, options)
    return "\n".join(expand(root, root / m.group(1), options) if (m := re.match(r'\s*#include\s+"/([^"]+)"', line)) else line
                     for line in text.splitlines())


def switched_off(root, options):
    """The programs shaders.properties turns off with these options (what no option decides, like Distant Horizons, is left out)."""
    settings = with_options(next(root.rglob("settings.glsl")).read_text(), options)
    # (an option's own name, not what the preprocessor makes of it)
    text = re.sub(r"(\.enabled\s*=\s*)(?!true|false)(\w+)", r"\1option_\2", (root / "shaders.properties").read_text())
    text = "\n".join(l for l in text.splitlines() if not l.lstrip().startswith("#") or
                     re.match(r"\s*#\s*(define|undef|if|ifdef|ifndef|elif|else|endif)\b", l))
    run = lambda *flags, text: subprocess.run(["cpp", "-P", "-undef", "-w", *flags], input=text, capture_output=True, text=True).stdout
    settings = re.sub(r"^#version.*", "", settings, flags=re.M)
    on = set(re.findall(r"^#define (\w+)", run("-dM", text=settings), re.M))
    return {name for name, how in re.findall(r"^\s*program\.([\w/-]+)\.enabled\s*=\s*(\w+)", re.sub(r" ([-/]) ", r"\1", run(text=settings + "\n" + text)), re.M)
            if how == "false" or (how != "true" and how.removeprefix("option_") not in on)}


def for_vulkan(text, stage, before=""):
    """The program with the old profile's names replaced by inputs and uniforms of its own."""
    text = text.split("\n", 1)[1]
    text = text.replace("ftransform()", "(gl_ProjectionMatrix * (gl_ModelViewMatrix * gl_Vertex))")
    text = re.sub(r"gl_TextureMatrix\s*\[\s*0\s*\]", "old_texture_matrix", text)
    head = "uniform mat4 old_texture_matrix;\n" if "old_texture_matrix" in text else ""
    for names, word in ((OLD_INPUTS, "in"), (OLD_UNIFORMS, "uniform")):
        for name, kind in names.items():
            if name in text and stage != "comp":
                new = "old_" + name[3:]
                text = re.sub(rf"\b{name}\b", new, text)
                head += f"{word} {kind} {new};\n"
    return "#version 450 core\n" + MACROS + before + head + text


def files_of(root, name, options):
    """[(stage, text)] of a program."""
    out = []
    for ext, stage in ((".vsh", "vert"), (".fsh", "frag"), (".csh", "comp")):
        path = root / (name + ext)
        if path.is_file():
            before = "int dhMaterialId;\n" if name.startswith("dh_") and stage == "vert" else ""
            out.append((stage, for_vulkan(expand(root, path, options), stage, before)))
    return out


def compile_spirv(stages, tmp):
    folder = pathlib.Path(tempfile.mkdtemp(dir=tmp))
    names = []
    for stage, text in stages:
        (folder / f"p.{stage}").write_text(text)
        names.append(f"p.{stage}")
    r = subprocess.run(["glslangValidator", "-V", "-R", "-l", "--amb", "--aml", "--target-env", "vulkan1.2", *names],
                       capture_output=True, text=True, cwd=folder)
    if r.returncode:
        raise RuntimeError("\n".join(l for l in r.stdout.splitlines() if "ERROR" in l)[:600] or r.stdout[-600:])
    return {stage: folder / f"{stage}.spv" for stage, _ in stages}


def layout_of(spv):
    """(set, binding) -> (kind, count), and the vertex inputs [(location, components)]."""
    text = subprocess.run(["spirv-dis", "--raw-id", str(spv)], capture_output=True, text=True, check=True).stdout
    types, marks = {}, {}
    for line in text.splitlines():
        if m := re.match(r"\s*(%\d+) = (Op\w+)(.*)", line):
            types[m.group(1)] = (m.group(2), m.group(3).split())
        if m := re.match(r"\s*OpDecorate (%\d+) (DescriptorSet|Binding|Location) (\d+)", line):
            marks.setdefault(m.group(1), {})[m.group(2)] = int(m.group(3))
    bound, inputs = {}, []
    for var, d in marks.items():
        op, args = types.get(var, ("", []))
        if op != "OpVariable":
            continue
        kind_of_store, pointee = types[args[0]][1][:2]
        if "Binding" not in d:
            if kind_of_store == "Input" and "Location" in d:
                inputs.append(d["Location"])
            continue
        t, a = types[pointee]
        count = 1
        if t == "OpTypeArray":
            count = int(types[a[1]][1][1] if len(types[a[1]][1]) > 1 else types[a[1]][1][0])
            t, a = types[a[0]]
        kind = {"OpTypeSampledImage": "sampler", "OpTypeSampler": "bare sampler"}.get(t, "uniforms")
        if t == "OpTypeImage":
            kind = "image" if a[5] == "2" else "texture"
        if t != "OpTypeImage" and kind == "uniforms" and kind_of_store == "StorageBuffer":
            kind = "storage"
        bound[(d.get("DescriptorSet", 0), d["Binding"])] = (kind, count)
    return bound, inputs


def looks_in(spv):
    """How many texture and image instructions the program holds (each once, whatever loop it is in)."""
    text = subprocess.run(["spirv-opt", "-O", str(spv), "-o", "-"], capture_output=True).stdout
    text = subprocess.run(["spirv-dis", "--raw-id", "-"], input=text, capture_output=True).stdout.decode()
    return len(re.findall(r"= OpImage(?:Sample|Fetch|Gather|Read)", text)), len(re.findall(r"OpImageWrite", text))


class Card:
    def __init__(self):
        import vulkan as vk
        self.vk = vk
        self.kinds = {"sampler": vk.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, "bare sampler": vk.VK_DESCRIPTOR_TYPE_SAMPLER,
                      "uniforms": vk.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, "image": vk.VK_DESCRIPTOR_TYPE_STORAGE_IMAGE,
                      "texture": vk.VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE, "storage": vk.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER}
        app = vk.VkApplicationInfo(sType=vk.VK_STRUCTURE_TYPE_APPLICATION_INFO, apiVersion=vk.VK_MAKE_VERSION(1, 3, 0))
        inst = vk.vkCreateInstance(vk.VkInstanceCreateInfo(sType=vk.VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO, pApplicationInfo=app), None)
        phys = vk.vkEnumeratePhysicalDevices(inst)[0]
        more = vk.VkPhysicalDeviceVulkan13Features(sType=vk.VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES, dynamicRendering=vk.VK_TRUE)
        told = vk.VkPhysicalDevicePipelineExecutablePropertiesFeaturesKHR(
            sType=vk.VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PIPELINE_EXECUTABLE_PROPERTIES_FEATURES_KHR, pNext=more, pipelineExecutableInfo=vk.VK_TRUE)
        queue = vk.VkDeviceQueueCreateInfo(sType=vk.VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO, queueFamilyIndex=0, queueCount=1, pQueuePriorities=[1.0])
        self.dev = vk.vkCreateDevice(phys, vk.VkDeviceCreateInfo(
            sType=vk.VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO, pNext=told, queueCreateInfoCount=1, pQueueCreateInfos=[queue],
            enabledExtensionCount=1, ppEnabledExtensionNames=["VK_KHR_pipeline_executable_properties"],
            pEnabledFeatures=vk.vkGetPhysicalDeviceFeatures(phys)), None)
        self.parts = vk.vkGetDeviceProcAddr(self.dev, "vkGetPipelineExecutablePropertiesKHR")
        self.numbers = vk.vkGetDeviceProcAddr(self.dev, "vkGetPipelineExecutableStatisticsKHR")

    def measure(self, spv):
        """{stage: {statistic: value}} of a linked program."""
        vk = self.vk
        bits = {"vert": vk.VK_SHADER_STAGE_VERTEX_BIT, "frag": vk.VK_SHADER_STAGE_FRAGMENT_BIT, "comp": vk.VK_SHADER_STAGE_COMPUTE_BIT}
        sets, inputs, modules = {}, [], {}
        for stage, path in spv.items():
            code = path.read_bytes()
            modules[stage] = vk.vkCreateShaderModule(self.dev, vk.VkShaderModuleCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO, codeSize=len(code), pCode=code), None)
            bound, ins = layout_of(path)
            if stage == "vert":
                inputs = ins
            for (s, b), what in bound.items():
                sets.setdefault(s, {}).setdefault(b, what)
        every = bits["comp"] if "comp" in spv else bits["vert"] | bits["frag"]
        layouts = [vk.vkCreateDescriptorSetLayout(self.dev, vk.VkDescriptorSetLayoutCreateInfo(
            sType=vk.VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO, bindingCount=len(sets.get(s, {})),
            pBindings=[vk.VkDescriptorSetLayoutBinding(binding=b, descriptorType=self.kinds[k], descriptorCount=n, stageFlags=every)
                       for b, (k, n) in sets.get(s, {}).items()]), None) for s in range(max(sets, default=-1) + 1)]
        layout = vk.vkCreatePipelineLayout(self.dev, vk.VkPipelineLayoutCreateInfo(
            sType=vk.VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO, setLayoutCount=len(layouts), pSetLayouts=layouts), None)
        stages = [vk.VkPipelineShaderStageCreateInfo(sType=vk.VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO,
                                                     stage=bits[s], module=m, pName="main") for s, m in modules.items()]
        if "comp" in spv:
            pipe = vk.vkCreateComputePipelines(self.dev, None, 1, [vk.VkComputePipelineCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO, flags=vk.VK_PIPELINE_CREATE_CAPTURE_STATISTICS_BIT_KHR,
                stage=stages[0], layout=layout)], None)[0]
        else:
            pipe = self.drawing(stages, inputs, layout)
        out = {}
        info = vk.VkPipelineInfoKHR(sType=vk.VK_STRUCTURE_TYPE_PIPELINE_INFO_KHR, pipeline=pipe)
        for i, part in enumerate(self.parts(self.dev, info)):
            stage = next((s for s, b in bits.items() if part.stages & b), "?")
            values = out.setdefault(stage, {"wave": part.subgroupSize})
            for st in self.numbers(self.dev, vk.VkPipelineExecutableInfoKHR(
                    sType=vk.VK_STRUCTURE_TYPE_PIPELINE_EXECUTABLE_INFO_KHR, pipeline=pipe, executableIndex=i)):
                name = st.name if isinstance(st.name, str) else vk.ffi.string(st.name).decode()
                values[name] = st.value.f64 if st.format == vk.VK_PIPELINE_EXECUTABLE_STATISTIC_FORMAT_FLOAT64_KHR else st.value.u64
        vk.vkDestroyPipeline(self.dev, pipe, None)
        return out

    def drawing(self, stages, inputs, layout):
        vk = self.vk
        attributes = [vk.VkVertexInputAttributeDescription(location=l, binding=0, format=vk.VK_FORMAT_R32G32B32A32_SFLOAT, offset=16 * i)
                      for i, l in enumerate(sorted(set(inputs)))]
        colors = [vk.VK_FORMAT_R16G16B16A16_SFLOAT] * 3
        return vk.vkCreateGraphicsPipelines(self.dev, None, 1, [vk.VkGraphicsPipelineCreateInfo(
            sType=vk.VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO, flags=vk.VK_PIPELINE_CREATE_CAPTURE_STATISTICS_BIT_KHR,
            pNext=vk.VkPipelineRenderingCreateInfo(sType=vk.VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO, colorAttachmentCount=3,
                                                   pColorAttachmentFormats=colors, depthAttachmentFormat=vk.VK_FORMAT_D32_SFLOAT),
            stageCount=len(stages), pStages=stages, layout=layout,
            pVertexInputState=vk.VkPipelineVertexInputStateCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO, vertexBindingDescriptionCount=1 if attributes else 0,
                pVertexBindingDescriptions=[vk.VkVertexInputBindingDescription(binding=0, stride=16 * len(attributes), inputRate=vk.VK_VERTEX_INPUT_RATE_VERTEX)],
                vertexAttributeDescriptionCount=len(attributes), pVertexAttributeDescriptions=attributes),
            pInputAssemblyState=vk.VkPipelineInputAssemblyStateCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO, topology=vk.VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST),
            pViewportState=vk.VkPipelineViewportStateCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO, viewportCount=1,
                pViewports=[vk.VkViewport(0, 0, 1707, 960, 0, 1)], scissorCount=1,
                pScissors=[vk.VkRect2D(vk.VkOffset2D(0, 0), vk.VkExtent2D(1707, 960))]),
            pRasterizationState=vk.VkPipelineRasterizationStateCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO, polygonMode=vk.VK_POLYGON_MODE_FILL, lineWidth=1.0,
                cullMode=vk.VK_CULL_MODE_BACK_BIT),
            pMultisampleState=vk.VkPipelineMultisampleStateCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO, rasterizationSamples=vk.VK_SAMPLE_COUNT_1_BIT),
            pDepthStencilState=vk.VkPipelineDepthStencilStateCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO, depthTestEnable=vk.VK_TRUE, depthWriteEnable=vk.VK_TRUE,
                depthCompareOp=vk.VK_COMPARE_OP_LESS_OR_EQUAL),
            pColorBlendState=vk.VkPipelineColorBlendStateCreateInfo(
                sType=vk.VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO, attachmentCount=3,
                pAttachments=[vk.VkPipelineColorBlendAttachmentState(blendEnable=vk.VK_FALSE, colorWriteMask=15)] * 3))], None)[0]


def measure_all(root, wanted, levels, also, worlds=False):
    """{program: {level: {stage: {statistic: value}}}}"""
    names = sorted({p.stem for p in root.iterdir() if p.suffix in (".vsh", ".fsh", ".csh")} | {
        f"{d}/{p.stem}" for d in ("world-1", "world1") if worlds and (root / d).is_dir() for p in (root / d).iterdir()
        if p.suffix in (".vsh", ".fsh", ".csh")})
    names = [n for n in names if not n.split("/")[-1].startswith("clrwl") and (not wanted or any(w in n for w in wanted))]
    every = levels_of(root)
    off = {level: switched_off(root, {**every.get(level, {}), **also}) for level in levels}
    tmp = tempfile.mkdtemp(prefix="daylite_stats_")

    def build(job):
        name, level = job
        try:
            spv = compile_spirv(files_of(root, name, {**every.get(level, {}), **also}), tmp)
            return job, spv, {s: looks_in(p) for s, p in spv.items()}, None
        except Exception as e:  # noqa: BLE001 (told and gone on)
            return job, None, None, str(e)
    card = Card()
    out, known = {}, {}
    with concurrent.futures.ThreadPoolExecutor(os.cpu_count()) as pool:
        for (name, level), spv, looks, error in pool.map(build, [(n, l) for n in names for l in levels if n not in off[l]]):
            if error:
                print(f"{name} [{level}]: {error}", file=sys.stderr)
                continue
            same = tuple(p.read_bytes() for p in spv.values())
            if same not in known:
                known[same] = card.measure(spv)
                for stage, (reads, writes) in looks.items():
                    known[same].setdefault(stage, {}).update(reads=reads, writes=writes)
            out.setdefault(name, {})[level] = known[same]
    return out


def kinds_of_blocks(root):
    """{kind: its number in lib/blocks.glsl}: one of each that takes another way through the chunks' programs."""
    text = (root / "lib" / "blocks.glsl").read_text()
    number = lambda name: int(next(filter(None, re.search(rf"#define {name} (\d+)|const int {name} = (\d+)", text).groups())))
    return {"stone": 0, "turf": number("BLOCK_TURF"), "grass": number("BLOCK_GRASS"), "leaves": number("BLOCK_LEAVES"),
            "torch": number("BLOCK_LIGHT"), "lava": number("BLOCK_LIGHT") + number("KIND_LAVA")}


# Other programs that hold several ways, of which a pixel takes one: {way: [(pattern, replacement)]}.
SHOWS = r"int shows = pixel_shows\(texel, view\);"
AFTER_UPSCALER = (r"frame_full_size\(\) \?", "true ?")  # DLSS or FSR has brought the frame up to the window's size
NO_CLOUDS = (r"if \(max\(cameraPosition\.y, cameraPosition\.y \+ dir\.y \* dist\) <= cloud_bottom\(\)\)", "if (true)")  # seen from below them
OTHER_WAYS = {
    # (The land without clouds before it, as anywhere below them; and one pixel of the picture finds the hand's sun.)
    "deferred1": {way: [(SHOWS, f"pixel_shows(texel, view); const int shows = {n};"), (r"bool cloudy = shows == 0 \|\|[^;]*;", "bool cloudy = shows == 0;"),
                        (r"if \(texel == ivec2\(0\)\)", "if (false)"), (r"if \(dir\.y > -0\.02 && night > 0\.0\)", f"if ({str(way != 'sky').lower()})")]
                  for n, way in ((0, "sky"), (1, "near"), (2, "far"), (0, "sky at night"))},
    "composite3": {"day": [AFTER_UPSCALER, (r"g_night > 0\.0", "false")], "night": [AFTER_UPSCALER]},
    "final": {"after the upscaler": [AFTER_UPSCALER]},
    "begin2": {"still": [(r"idle > wake_rest && cg_wake_count == 0", "true")]},  # nobody moved through water for a while
    # The coloured light sleeps where nothing changes (program/colored_light.csh), which is nearly everywhere.
    "begin5": {"asleep": [(r"if \(wakes == 0\)", "if (true)")], "awake": [(r"if \(wakes == 0\)", "if (false)")]},
    # A group's turn to look round again (program/surroundings.csh), and all the other frames.
    "prepare2": {"turn": [(r"s_turn != 0u \|\| !had", "true")], "rest": [(r"s_turn != 0u \|\| !had", "false")]},
    "gbuffers_water": {"water": [(r"flat in int v_block;", "const int v_block = 40000;"), (r"v_block == BLOCK_WATER\b", "true"), NO_CLOUDS,
                                 # As nearly all of it is: seen from the air, no rain on it, and nobody's wake or propeller.
                                 (r"bool inside = isEyeInWater == 1;", "const bool inside = false;"), (r"if \(rain > 0\.0\)", "if (false)"),
                                 (r"if \(wake_idle\(\) < wake_rest\)", "if (false)"), (r"= wash_on_water\(spot\.scene\);", "= WaterWash(vec2(0.0), 0.0, 0.0);")],
                       "glass": [(r"flat in int v_block;", "const int v_block = 0;"), NO_CLOUDS]},
}


def measure_ways(root, levels, also):
    """{program: {level: {way: {stage: cycles}}}}: the programs with one thing written in that a pixel or a corner would
    decide by, so what is left is the way that kind of pixel takes. The chunks' by the block's number, with no machine or
    person near it (lib/wash.glsl). (A whole program's cycles count every way at once, half each.)"""
    every, card, tmp, out = levels_of(root), Card(), tempfile.mkdtemp(prefix="daylite_ways_"), {}
    chunks = {kind: [(r"flat in int (vs?_block);", rf"const int \1 = {number};"),
                     (r"flat in float v_emission;", "const float v_emission = %.1f;" % (kind in ("torch", "lava"))),
                     (r"in vec4 mc_Entity;", f"const vec4 mc_Entity = vec4({number}.0);"),
                     (r"flat out (int vs?_block|float v_emission);", r"\1;"),
                     (r"return texelFetch\(cg_palette_tex, ivec2\(column[^;]*;", "return 0u;")]
              for kind, number in kinds_of_blocks(root).items()}
    for name, ways in {"gbuffers_terrain": chunks, "shadow_cutout": chunks, **OTHER_WAYS}.items():
        if not any((root / (name + ext)).is_file() for ext in (".fsh", ".csh")):
            continue
        for level in levels:
            stages = files_of(root, name, {**every.get(level, {}), **also})
            for way, changes in ways.items():
                fixed = []
                for stage, text in stages:
                    for pattern, to in changes:
                        text = re.sub(pattern, to, text)
                    fixed.append((stage, text))
                try:
                    got = card.measure(compile_spirv(fixed, tmp))
                except RuntimeError as e:
                    print(f"{name} [{level}], {way}: {e}", file=sys.stderr)
                    continue
                out.setdefault(name, {}).setdefault(level, {})[way] = {s: v["Inverse Throughput"] for s, v in got.items()}
    return out


def main():
    a = argparse.ArgumentParser()
    a.add_argument("names", nargs="*")
    a.add_argument("--root", type=pathlib.Path, default=PACK / "shaders")
    a.add_argument("--levels", default="low,medium,high,ultra")
    a.add_argument("--also", nargs="*", default=[])
    a.add_argument("--worlds", action="store_true")
    a.add_argument("--ways", action="store_true")
    a.add_argument("--json", type=pathlib.Path)
    a = a.parse_args()
    levels = a.levels.split(",")
    found = measure_all(a.root.resolve(), a.names, levels, dict(o.split("=") for o in a.also), a.worlds)
    ways = measure_ways(a.root.resolve(), levels, dict(o.split("=") for o in a.also)) if a.ways else {}
    if a.json:
        a.json.write_text(json.dumps({**found, **({"ways": ways} if ways else {})}))
    print("%-24s%-6s" % ("cycles / instructions / tex / regs", "") + "".join("%25s" % l for l in levels))
    for name, by_level in found.items():
        for stage in ("vert", "frag", "comp"):
            cells = []
            for l in levels:
                s = by_level.get(l, {}).get(stage)
                cells.append("%6d /%5d /%3d /%3d" % (s["Inverse Throughput"], s["Instructions"], s["reads"], s["VGPRs"]) if s else "-")
            if any(c != "-" for c in cells):
                print("%-28s%-6s" % (name, stage) + "".join("%25s" % c for c in cells))
    for name, by_level in ways.items():
        print("\n%-28s%-6s" % (name + ", cycles", "") + "".join("%25s" % l for l in levels))
        for kind in by_level[levels[0]]:
            for stage in by_level[levels[0]][kind]:
                print("%-28s%-6s" % (kind, stage) + "".join("%25d" % by_level[l][kind][stage] for l in levels if kind in by_level.get(l, {})))


if __name__ == "__main__":
    main()
