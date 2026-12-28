// The voxel copy of the world for this frame (lib/voxel.glsl), from the Create Galore Bridge's block grid
// (lib/world.glsl): one work group per 8 x 8 x 8 tile of the box. Each block's word says what it does to light, from
// what the game says it is:
// - a light (block.properties lists it, or Minecraft says it gives light 7 or more): into the light hash and its
//   tile's own list, at the place in its block where its texture glows most, in its listed colour or its texture's
//   (lava: one light per 2 x 2 patch of the lava that shows, see add_light). A light never stops light (it never
//   shadows itself);
// - water and other fluids: see-through;
// - plants, and anything you walk through (torches, flowers, rails, signs): nothing;
// - flat layers (every box of its shape at most 2/16 tall, on the floor: carpets, snow layers, pressure plates,
//   barnacles): nothing, so they can't shade their block or trap the light of what lies on them;
// - mostly clear blocks drawn cut out (glass, panes, bars): their frames and bars where the Bridge has their hole
//   masks (VOX_HOLES), else nothing; drawn see-through (stained glass, ice): tints;
// - leaves: their texture's gaps let light through (VOX_HOLES), or without masks they stop some of it;
// - anything else with a shape: solid, a part block when its shape isn't the whole block (its boxes do the stopping),
//   or when its faces have see-through pixels (a trapdoor's windows, a grate's slots, a ladder's gaps: the Bridge's
//   hole masks), which light gets through (VOX_HOLES, lib/trace.glsl).

#include "/lib/settings.glsl"
#include "/lib/voxel.glsl"
#include "/lib/blocks.glsl"
#include "/lib/lights.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(VOX_GROUPS_X, VOX_GROUPS_Y, VOX_GROUPS_X);
const int look_frames = 128;

uniform int frameCounter;

layout(r32ui) uniform uimage3D cg_vox_img; // read too: what changed since last frame

shared uint s_live;
shared uint s_changed;
shared uint s_look;
shared uint s_see;
shared uint s_holes;
shared uint s_count;
shared uint s_keys[own_list_max];

// Every box of the shape at most 2/16 tall, standing on the floor.
bool flat_layer(uint entry) {
    uint n = palette_box_count(entry);
    if (n == 0u) {
        return false;
    }
    for (uint i = 0u; i < n; i++) {
        uint b = palette_word(entry, 4u + i);
        if (((b >> 5u) & 31u) != 0u || ((b >> 20u) & 31u) > 2u) {
            return false;
        }
    }
    return true;
}

// Whether a lava block shows: a neighbour that isn't lava and doesn't hide it (air, a slab, glass). Lava under lava or
// walled in by stone lights nothing you can see.
bool lava_shows(ivec3 world) {
    for (int i = 0; i < 6; i++) {
        ivec3 o = ivec3(i == 0 ? 1 : i == 1 ? -1 : 0, i == 2 ? 1 : i == 3 ? -1 : 0, i == 4 ? 1 : i == 5 ? -1 : 0);
        uint g = grid_word(world + o);
        uint entry = g & 0xffffu;
        if (g == 0u || entry == 0u) {
            return true; // air, or not known yet
        }
        uint p0 = palette_word(entry, 0u);
        bool hides = (p0 & PAL_LAVA) != 0u
                || ((p0 & PAL_FULL_CUBE) != 0u && (p0 & (PAL_TRANSLUCENT | PAL_MOSTLY_CLEAR | PAL_NO_COLLISION)) == 0u);
        if (!hides) {
            return true;
        }
    }
    return false;
}

// Adds a light to the light hash (lib/voxel.glsl) with one sample: its place and its colour. Its key is its block's,
// except lava's: the lava that shows in each 2 x 2 patch of a layer of the world is one light (see group_brightness),
// at the middle of its blocks, so a lake is a handful of wide lights instead of hundreds of small ones. Where the air
// is open above it, its light sits half a block over its surface, in the hot air it glows into: from inside the lava
// it would only reach what stands higher than the lake, and the ground round a pool in a floor would stay dark. True
// for the first sample of its key this frame (the one that lists it in its tile).
bool add_light(ivec3 world, uint entry, int kind, float level, out uint key) {
    bool lava = kind == KIND_LAVA;
    ivec3 home = lava ? ivec3(world.x & ~1, world.y, world.z & ~1) : world;
    key = light_key(home);
    uint base = light_claim(key);
    if (base == light_none) {
        return false;
    }
    vec3 local;
    if (lava) {
        uint up = grid_word(world + ivec3(0, 1, 0)) & 0xffffu;
        bool open_above = up == 0u || (palette_word(up, 0u) & (PAL_LAVA | PAL_HAS_SHAPE)) == 0u;
        local = vec3(world - home) + vec3(0.5, open_above ? 1.4 : 0.5, 0.5);
    } else {
        uint at = palette_word(entry, 3u);
        local = vec3(uvec3(at, at >> 6u, at >> 12u) & 63u) / 32.0;
        local = clamp(local, 0.03, 0.97);
    }
    vec4 listed = light_kind(kind);
    vec3 c;
    if (listed.r >= 0.0) {
        c = listed.rgb;
    } else {
        uint g = palette_word(entry, 2u);
        c = light_color_from_texture(srgb_to_linear(vec3(uvec3(g, g >> 8u, g >> 16u) & 255u) / 255.0));
    }
    uvec3 q = uvec3(local * 32.0 + 0.5);
    uvec3 qc = uvec3(clamp(c, 0.0, 1.0) * 32.0 + 0.5);
    data_add(base + 1u, q.x | (q.y << 16u));
    uint was = data_add(base + 2u, q.z | (1u << 16u));
    data_add(base + 3u, qc.r | (qc.g << 16u));
    data_add(base + 4u, qc.b);
    data_max(base + 5u, (uint(level + 0.5) << 8u) | uint(kind + 1));
    return (was >> 16u) == 0u;
}

// What the block's word was last frame, when it can't have changed: the same block with the same sky light, and no light
// (those go into the light hash every frame). Most of the box, most of the time. Now and then every tile looks again
// (s_look), for what a word depends on besides its block: the tables of block shapes and holes, which can arrive late.
bool same_as_before(uint was, uint grid, ivec3 cell) {
    uint kept = VOX_ENTRY | (15u << VOX_SKY_SHIFT) | VOX_KNOWN;
    uint now = (grid & 0xffffu) | (((grid >> 16u) & 15u) << VOX_SKY_SHIFT) | VOX_KNOWN;
    return s_look == 0u && (was & kept) == now && (was & VOX_LIGHT) == 0u && vox_was_in_box(cell, 0);
}

uint classify(ivec3 world, uint grid) {
    uint entry = grid & 0xffffu;
    uint sky = (grid >> 16u) & 15u;
    uint word = entry | (sky << VOX_SKY_SHIFT) | VOX_KNOWN;
    if (entry == 0u) {
        return word; // air
    }
    uint p0 = palette_word(entry, 0u);
    int id = int(p0 & 0xffffu);
    float emission = float((p0 >> 16u) & 15u);
    bool listed = id >= BLOCK_LIGHT && id < BLOCK_LIGHT + LIGHT_KINDS;
    bool fluid = (p0 & PAL_FLUID) != 0u;
    bool walk_through = (p0 & PAL_NO_COLLISION) != 0u;
    if (listed || emission >= 7.0) {
        int kind = listed ? id - BLOCK_LIGHT : -1;
        uint key;
        if ((kind != KIND_LAVA || lava_shows(world))
                && add_light(world, entry, kind, listed ? light_kind(kind).a : unlisted_light_level(emission), key)) {
            uint at = atomicAdd(s_count, 1u);
            if (at < own_list_max) {
                s_keys[at] = key;
            }
        }
        return word | VOX_LIGHT;
    }
    if (fluid && (walk_through || id == BLOCK_WATER)) {
        // Water (seagrass and kelp in it too) and other fluids.
        return word | VOX_SEE | ((p0 & PAL_WATER) != 0u ? VOX_WATER : 0u);
    }
    if (fluid) {
        word |= (p0 & PAL_WATER) != 0u ? VOX_WATER : 0u; // a waterlogged slab or fence: its shape still counts
    }
    if ((p0 & PAL_HAS_SHAPE) == 0u || is_plant(id) || walk_through || flat_layer(entry)) {
        return word;
    }
    bool clear = (p0 & PAL_MOSTLY_CLEAR) != 0u;
    bool translucent = (p0 & PAL_TRANSLUCENT) != 0u;
    if (translucent) {
        return word | VOX_SEE;
    }
    bool holes = s_holes != 0u && (p0 & PAL_HOLES) != 0u;
    if (clear) {
        // Glass, panes, bars: their frames and bars stop light where the Bridge says their pixels aren't clear.
        return holes ? word | VOX_SOLID | VOX_PART | VOX_HOLES : word;
    }
    if (id == BLOCK_LEAVES) {
        // Through the gaps in their texture when the Bridge knows them (fancy leaves), else leaf_pass.
        return word | VOX_SOLID | VOX_LEAVES | (holes ? VOX_HOLES : 0u);
    }
    return word | VOX_SOLID | ((p0 & PAL_FULL_CUBE) != 0u && !holes ? 0u : VOX_PART) | (holes ? VOX_HOLES : 0u);
}

// Whether two packed colours are alike. (A switched machine's texture may differ by a pixel or two.)
bool colors_alike(uint a, uint b) {
    const uvec4 at = uvec4(0u, 8u, 16u, 24u);
    ivec4 way = abs(ivec4((uvec4(a) >> at) & 255u) - ivec4((uvec4(b) >> at) & 255u));
    return max(max(way.x, way.y), max(way.z, way.w)) <= 12;
}

// Whether light takes two words' blocks for the same: what is worked out again when a block changes (program/sdf.csh,
// voxel_light.csh, gi.csh: everything up to three tiles away, for half a second) needn't be for these two. Smog drifting
// from a chimney, growing crops, redstone wire and most of what a machine switches change some block every few frames at
// a busy base, and with each of them counted the light there never rested, at several milliseconds a frame.
bool same_to_light(uint a, uint b) {
    const uint stops = VOX_SOLID | VOX_SEE | VOX_WATER | VOX_LIGHT | VOX_PART | VOX_LEAVES | VOX_HOLES;
    if (((a ^ b) & (stops | VOX_KNOWN)) != 0u) {
        return false;
    }
    if ((a & stops) == 0u) {
        return true; // light goes through both as through air
    }
    uint was = a & VOX_ENTRY;
    uint now = b & VOX_ENTRY;
    if (!colors_alike(palette_word(was, 1u), palette_word(now, 1u))) {
        return false; // they throw back or let through another colour
    }
    if ((a & VOX_LIGHT) != 0u) {
        // Lights are the same by their kind and strength, their place in the block and their own colour (add_light): a
        // fire that ages, lava that flows on.
        return ((palette_word(was, 0u) ^ palette_word(now, 0u)) & 0xfffffu) == 0u
                && ((palette_word(was, 3u) ^ palette_word(now, 3u)) & 0x3ffffu) == 0u
                && colors_alike(palette_word(was, 2u), palette_word(now, 2u));
    }
    if ((a & VOX_PART) != 0u) {
        uint n = palette_box_count(was);
        if (palette_box_count(now) != n || ((a & VOX_HOLES) != 0u && hole_table(was) != hole_table(now))) {
            return false;
        }
        for (uint i = 0u; i < n; i++) {
            if (palette_word(was, 4u + i) != palette_word(now, 4u + i)) {
                return false;
            }
        }
    }
    return true;
}

void main() {
    ivec3 tile = ivec3(gl_WorkGroupID);
    ivec3 cell = vox_box_lo() + tile * 8 + ivec3(gl_LocalInvocationID);
    uint index = gl_LocalInvocationIndex;
    ivec3 world_low = cameraPositionInt + vox_box_lo() + tile * 8;
    if (index == 0u) {
        s_live = grid_live() ? 1u : 0u;
        s_holes = s_live != 0u && holes_live() ? 1u : 0u;
        s_count = 0u;
        s_changed = 0u;
        s_see = 0u;
        int offset = int(pcg3d(uvec3((world_low >> 3) + 1024)).x & 1023u);
        s_look = (frameCounter + offset) % look_frames == 0 || frameCounter < look_frames ? 1u : 0u;
    }
    barrier();

    ivec3 world = cameraPositionInt + cell;
    ivec3 slot = vox_slot(cell, 0);
    uint grid = s_live != 0u ? grid_word(world) : 0u;
    uint was = imageLoad(cg_vox_img, slot).r;
    uint word = grid == 0u ? 0u : same_as_before(was, grid, cell) ? was : classify(world, grid);
    if ((word & (VOX_SEE | VOX_WATER)) != 0u) {
        atomicOr(s_see, 1u);
    }
    // What changed since last frame, but for the sky light (no use to the block light): a block placed, broken or
    // turned, if light can tell, or the slot taken by a block the box has just reached.
    if (((was ^ word) & ~(15u << VOX_SKY_SHIFT)) != 0u && !(vox_was_in_box(cell, 0) && same_to_light(was, word))) {
        atomicOr(s_changed, 1u);
    }
    if (was != word) {
        imageStore(cg_vox_img, slot, uvec4(word));
    }
    barrier();

    // The lights inside this tile, for the light lists (lib/lights.glsl); the frame anything here last changed; and
    // whether it holds anything see-through (see_through_tint).
    if (index == 0u) {
        ivec3 tile_slot = imod3(world >> 3, vox_tiles);
        uint see_row = data_see_base + uint(tile_slot.y * vox_tiles.z + tile_slot.z);
        uint see_bit = 1u << uint(tile_slot.x);
        if (s_see != 0u) {
            data_or(see_row, see_bit);
        } else {
            data_and(see_row, ~see_bit);
        }
        uint stamp = changed_stamp_index(tile);
        if (s_changed != 0u || data_load(stamp) >= 720720u) {
            data_store(stamp, uint(frameCounter));
        }
        uint base = own_list_index(tile);
        uint n = min(s_count, own_list_max);
        data_store(base, n);
        for (uint i = 0u; i < n; i++) {
            data_store(base + 1u + i, s_keys[i]);
        }
    }
}
