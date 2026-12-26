// A tree as one round mass (ART.md, the third and fourth rules): how deep in its crown a leaf sits and which way is out of
// the crown there, from how leafy it is all round (program/crown.csh, in the distance field's fourth channel).

#if !defined LIB_CROWN
#define LIB_CROWN

#include "/lib/voxel_sample.glsl"
#include "/lib/gust.glsl"

uniform sampler3D cg_sdf_tex;

// How leafy it is round a point (vox_pos space), 0..1: 0 in the open, about 0.6 on the flat of a big crown, 1 deep in it
// (a square root, see program/crown.csh).
float crown_leafy(vec3 p) {
    vec3 c = p - 0.5;
    ivec3 base = ivec3(floor(c));
    vec3 f = c - vec3(base);
    ivec3 slot = vox_slot(base, 0);
    if (all(lessThan(slot, vox_size - 1))) {
        return textureLod(cg_sdf_tex, (vec3(slot) + 0.5 + f) / vec3(vox_size), 0.0).a;
    }
    float v = 0.0; // round the image's edge, where a place's neighbours lie on its other side
    for (int i = 0; i < 8; i++) {
        ivec3 o = ivec3(i & 1, (i >> 1) & 1, (i >> 2) & 1);
        vec3 w = mix(1.0 - f, f, vec3(o));
        v += texelFetch(cg_sdf_tex, vox_slot(base + o, 0), 0).a * (w.x * w.y * w.z);
    }
    return v;
}

// The crown at a point (scene space) on a leaf block's face: xyz which way is out of it (one long), w how deep in
// it the point is (0 the tip of a twig .. 1 its heart). Past the block copy, a stand-in that looks about the same on
// average: the face's own way, turned up towards the light, over soft lumps nine blocks across.
vec4 crown_at(vec3 scene, vec3 face) {
    vec3 p = vox_pos(scene);
    const float turn = TAU / gust_wrap;
    vec3 at = vec3(gust_place(scene), scene.y + cameraPositionFract.y + float(cameraPositionInt.y));
    vec3 lump = sin(vec3(at.x * (turn * 227.0) + at.z * 0.5, at.z * 0.9 + at.x * (turn * 113.0),
                         at.y * (turn * 241.0) - at.z * 0.4)).xyz;
    vec4 far = vec4(normalize(face * 0.6 + vec3(0.0, 0.5, 0.0) + lump * 0.4), 0.5 - 0.2 * face.y - 0.2 * lump.y);
    float near = box_fade(p);
    if (near <= 0.0) {
        return far;
    }
    const float reach = 1.1;
    const vec2 k = vec2(1.0, -1.0);
    float a = crown_leafy(p + k.xyy * reach);
    float b = crown_leafy(p + k.yyx * reach);
    float c = crown_leafy(p + k.yxy * reach);
    float d = crown_leafy(p + k.xxx * reach);
    vec3 out_of = -(k.xyy * a + k.yyx * b + k.yxy * c + k.xxx * d);
    // Where it is as leafy one way as the other (the heart of a crown, the flat between two), the face's own way.
    vec3 n = normalize(out_of + face * 0.12 + vec3(0.0, 0.03, 0.0));
    float deep = smoothstep(0.25, 0.95, 0.25 * (a + b + c + d));
    vec4 v = mix(far, vec4(n, deep), near);
    return vec4(normalize(v.xyz), v.w);
}

#endif
