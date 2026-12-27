// How a surface's light comes together (every lit program: the deferred pass for the G-buffer, the forward programs
// for water, glass and particles).
//
// Sun, sky and bounce light add up as light does (linear), so a sunlit face takes the sun's colour and the shade keeps
// the sky's. Lamp light keeps its own scale: it arrives log-compressed (compress_light, times 4), and lamp_light turns
// it into a pool: pale and warm round the flame, deeper in colour towards an edge where it falls away quickly. Shade
// (corners, side shading) takes all of the sky's light and part of the sun's. Inside the voxel box Minecraft's own
// block light is replaced by the traced one, not added to, so unlit corners stay dark; outside it, and for Distant
// Horizons, Minecraft's levels stand in.
//
// At night the eye sees shapes better than colours (ART.md, the eighth rule): the moon's and the night sky's light
// takes only part of a surface's colour and leaves the rest to its own blue, while a lamp beside it still shows the
// colours in full (lit_color). Nothing is tinted: each light brings its own look to what it falls on.

#if !defined LIB_LIGHTING
#define LIB_LIGHTING

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/globals.glsl"
#include "/lib/blocks.glsl"

// The faint cool light where no sky light reaches (caves, unlit rooms; linear): what eyes used to the dark make out: the
// next step and the nearest walls, and further off a cold hint of what is there. It gives way so slowly (half of the way
// in 30 blocks) that it seems to belong to the cave: when it fell away within ten blocks it stood round the camera like a
// clearing in a dark fog, and its edge swept over the walls and the corners as you ran. dist: how far off the surface is,
// in blocks.
vec3 minimum_light(float sky, float dist) {
#if defined WORLD_END
    return vec3(0.0); // its air is light enough
#else
    float near = exp2(-dist * dist / 900.0);
#if defined WORLD_NETHER
    // Its ash light is bounced and shaded block by block, and in a gorge or under a thick wood next to none is left: there
    // you still make out the rock and the trunks, in the same ash. (Three times a cave's, as its rock is that much darker
    // than stone: it looks about as bright.)
    return vec3(0.86, 0.8, 1.0) * mix(0.03, 0.1, near) * CAVE_BRIGHTNESS;
#else
    return mix(vec3(0.009, 0.014, 0.025), vec3(0.027, 0.036, 0.052), near) * CAVE_BRIGHTNESS * (1.0 - sky);
#endif
#endif
}

vec3 minimum_light(float sky) {
    return minimum_light(sky, 6.0);
}

// Minecraft's own block light (0..1) as the traced light would give it from a torch: for the edge of the voxel box,
// Distant Horizons, and wherever the traced light has nothing.
vec3 vanilla_block_light(float level) {
    float distance_from_torch = (1.0 - level) * 15.0 + 0.5;
    vec4 torch = light_kind(0);
    float reach = light_reach(torch.a) + 1.0;
    return 4.0 * compress_light(torch.rgb * light_brightness(torch.a) * light_falloff(distance_from_torch, reach))
            * step(0.01, level);
}

// The sky's light on a surface facing n, out in the open.
vec3 sky_light_on(vec3 n) {
    vec3 side = g_sky_side.rgb;
    return n.y >= 0.0 ? mix(side, g_sky_up.rgb, n.y) : mix(side, g_sky_down.rgb, -n.y);
}

// Minecraft's sky light level (0..1) as a share of the open sky's light. The Nether and the End have no sky light:
// their air's light is everywhere, and the bounce light shades it (a cave gets less than a hall).
float vanilla_sky_share(float sky) {
#if defined NO_SKY_LIGHT
    return 1.0;
#else
    return smoothstep(0.0, 1.0, sky) * sky;
#endif
}

// A little shading by which way a face turns, so block sides read apart in any light.
float side_shade(vec3 n) {
    return n.y >= 0.0 ? mix(0.88, 1.0, n.y) * (1.0 - 0.06 * abs(n.x)) : mix(0.88, 0.72, -n.y);
}

struct LightParts {
    vec3 sun;     // the sun's (or moon's) light that reaches the surface, facing included (linear)
    vec3 sky;     // the sky and bounce light (linear)
    vec3 block;   // block light, compressed (see compress_light), times 4 (display space)
    vec3 minimum; // the faint light of the dark (linear, minimum_light)
    float shade;  // ambient occlusion and side shading
    float glow;   // the surface's own light, hot texels (display space)
};

// The light on a surface (linear), in its parts. First the open's: the sun or moon, and the sky.
vec3 open_light(LightParts p) {
    float shade = pow(p.shade, 2.2);
    return max(p.sun, 0.0) * mix(1.0, shade, 0.35) + max(p.sky, 0.0) * shade;
}

// The faint light of the dark, and the surface's own glow.
vec3 own_light(LightParts p) {
    return sqr(p.shade) * p.minimum + pow(p.glow, 2.2);
}

// The lamps', from the display-space scale it arrives on. A lamp's light is a pool: nearly even for the few blocks round
// it, then a long soft slope down to a faint skirt (lamp_edge: from where to where on that scale; for a torch, from 6
// blocks off to its reach). With a short slope a yard with torches all over is a carpet of round blotches. Each lamp
// keeps its hue: round the flame a pale version of it (an amber lamp's light goes to cream there), further out a deeper
// one, until the pool ends in an ember-coloured rim. In the Nether lava does well with an edge: the dark rock beside it
// stays its own colour.
#if defined WORLD_NETHER
const vec2 lamp_edge = vec2(0.055, 0.17);
const float lamp_skirt = 0.3; // how much of the light is left past the slope
#else
const vec2 lamp_edge = vec2(0.0, 0.2);
const float lamp_skirt = 0.45;
#endif

vec3 lamp_light(vec3 block) {
    float top = max3(block);
    if (top < 1e-4) {
        return vec3(0.0);
    }
    float deepen = mix(1.15, 0.62, smoothstep(0.0, 0.9, top));
    float pool = mix(lamp_skirt, 1.0, smoothstep(lamp_edge.x, lamp_edge.y, top));
    return pow(max(block / top, 1e-4), vec3(deepen)) * (2.2 * top / (top + 0.5) * pool);
}

// Daylight of this strength on a surface halves what a lamp does there: the eye is set to the day, so a room with a
// window is lit by the window, and its lamp only warms the corners the day doesn't reach.
const float lamp_pales = 0.35;

vec3 lamp_beside(LightParts p, vec3 day) {
    return lamp_light(sqr(p.shade) * p.block) / (1.0 + sqr(luminance(day) / lamp_pales));
}

// Both at once, for a surface whose colour is put on afterwards.
vec3 mix_light(LightParts p) {
    vec3 day = open_light(p) + own_light(p);
    return day + lamp_beside(p, day);
}

// What leaves a surface of a colour. Under a lamp the eye takes the lamp's colour for the ground's: a strong amber light
// on green grass, multiplied out, is a murky olive, and nobody remembers a lit garden that way. So where a surface is
// green, most of its colour gives way to the lamp's, and a lamp's pool on grass is gold. Of any other colour a little
// does (lamp_softens), so an ore or a dyed wall keeps its colour under a lamp but a red carpet doesn't shout.
const float lamp_paints = 0.8;
const float lamp_softens = 0.28;
#if defined WORLD_NETHER
const float lamp_softens_red = 0.7; // red rock in ember light would be nothing but red (a warped wood stays teal)
#else
const float lamp_softens_red = lamp_softens;
#endif

// A surface's colour as it shows under a lamp.
vec3 lamp_paint(vec3 albedo) {
    float green = clamp(2.2 * (albedo.g - max(albedo.r, albedo.b)) / max(albedo.g, 1e-4), 0.0, 1.0);
    float red = clamp(2.2 * (albedo.r - max(albedo.g, albedo.b)) / max(albedo.r, 1e-4), 0.0, 1.0);
    vec3 gold = luminance(albedo) * mix(vec3(1.0), vec3(1.25, 1.0, 0.55), green);
    return mix(albedo, gold, mix(mix(lamp_softens, lamp_softens_red, red), lamp_paints, green));
}

// How far the eye has gone over to seeing by weak light (night_greys). The Nether's ash light is as weak as the moon's,
// so its red rock is a dark cool brown where only the ash lights it, and red and gold where the embers do.
#if defined WORLD_NETHER
const float dark_eye = 1.0;
#else
#define dark_eye g_night
#endif
// The colour of the night's own light at its warmest (its blue is 1): what is redder in the open light at night is what
// the lamps' light bounces back.
#if defined WORLD_END
const vec3 night_hue = vec3(0.65, 0.52, 1.0);
#elif defined WORLD_NETHER
const vec3 night_hue = vec3(0.86, 0.8, 1.0); // its ash light
#else
const vec3 night_hue = vec3(0.34, 0.54, 1.0);
#endif
// The same light where lamps are all about, for a luminance of 1: a quiet slate, hardly blue (in the End, hardly violet).
#if defined WORLD_END
const vec3 calm_hue = vec3(1.05, 0.93, 1.5);
#else
const vec3 calm_hue = vec3(0.93, 0.98, 1.4);
#endif

// What the night's light comes to on open ground, moon and sky together. sky: Minecraft's sky light level (0..1). The End
// has none: there it is the light that reaches the place, which its bounce light (around) shades block by block.
float night_strength(float sky, vec3 around) {
#if defined NO_SKY_LIGHT
#if defined WORLD_NETHER
    const float whole = 1.0;
#else
    const float whole = 1.6;
#endif
    return whole * luminance(min(around, around.b * night_hue));
#else
    return vanilla_sky_share(sky) * (luminance(g_sky_up.rgb) + 0.6 * luminance(g_light_color.rgb));
#endif
}

// By moonlight the eye all but loses colour, reds first and blues last: this much of a surface's colour goes to grey in
// the night's own light.
#if defined WORLD_NETHER
const float night_greys = 0.5; // its red rock keeps some: plum brown, not grey
#else
const float night_greys = 0.75;
#endif

#if defined WORLD_NETHER
// night: how bright the night's light is out in the open at this place, before any shadow (night_strength). about: how much
// lamplight there is round the place (Minecraft's block light level, 0..1).
vec3 lit_color(LightParts p, vec3 albedo, float night, float about) {
    vec3 open = open_light(p);
    vec3 own = own_light(p);
    vec3 lamps = lamp_beside(p, open + own);
    vec3 under_lamp = lamp_paint(albedo);
    // The stronger of the two lights takes the ground: lava's gold, a narrow ember-coloured shore, then the ash's plum.
    vec3 moonlit = min(open, open.b * night_hue);
    vec3 warm = lamps + open - moonlit;
    float amber = sqr(sqr(luminance(warm)));
    float won = amber / max(amber + sqr(sqr(night)), 1e-12);
    vec3 grey = vec3(dot(albedo, vec3(0.15, 0.6, 0.25)));
    float shore = mix(min(luminance(moonlit) / max(night, 1e-6), 1.0), 1.0, won) * sqr(won);
    // What glows shows its own colour and no other light's: ash light on lava would make it salmon.
    float takes = 1.0 - smoothstep(0.1, 1.0, p.glow);
    return (mix(albedo, grey, night_greys) * moonlit * (1.0 - won)
            + under_lamp * warm * shore * mix(vec3(1.0, 0.68, 0.5), vec3(1.0), won)) * takes + albedo * own;
}
#else
// Between a lamp's amber and the night's blue lies dusk: the two lights' strengths add up, and the colour goes from the
// one to the other over a few blocks, through a dusty rose (dusk_rose; amber and blue on their own would meet in a beige
// grey). Where lamps stand all over the place, the eye is set to them: the moon's blue holds back between them
// (lamps_calm) and the lamps win sooner (lamps_lead), so a yard full of torches is one warm place that opens into the blue
// night round it, and not a carpet of blotches.
const vec3 dusk_rose = vec3(1.1, 0.95, 0.98);
const float lamps_calm = 0.6;
const float lamps_lead = 0.5;

// night: how bright the night's light is out in the open at this place, before any shadow (night_strength). about: how much
// lamplight there is round the place (Minecraft's block light level, 0..1), which falls off slowly and evenly.
vec3 lit_color(LightParts p, vec3 albedo, float night, float about) {
    vec3 open = open_light(p);
    vec3 own = own_light(p);
    vec3 lamps = lamp_beside(p, open + own);
    vec3 under_lamp = lamp_paint(albedo);
    vec3 color = albedo * (open + own) + under_lamp * lamps;
    if (dark_eye > 0.0) {
        float set = smoothstep(0.1, 0.85, about);
        vec3 moonlit = min(open, open.b * night_hue);
        vec3 warm = lamps + open - moonlit;
        float amber = luminance(warm);
        float blue = luminance(moonlit);
        moonlit = mix(moonlit, blue * calm_hue, lamps_calm * set);
        // Which of them the place belongs to is weighed against the night before any shadow, so the colours follow the
        // distance from the lamp and not the outline of a shadow (a tuft of grass would have a red spot under it).
        float rival = night * (1.0 - lamps_lead * set);
        float won = sqr(amber) / max(sqr(amber) + sqr(rival), 1e-12);
        vec3 grey = vec3(dot(albedo, vec3(0.15, 0.6, 0.25)));
        vec3 by_moon = mix(albedo, grey, night_greys * (1.0 - 0.5 * set)) * moonlit / max(blue, 1e-6);
        vec3 by_lamp = under_lamp * warm / max(amber, 1e-6);
        float strength = sqrt(sqr(amber) + sqr(blue));
        vec3 by_night = mix(by_moon, by_lamp, won) * mix(vec3(1.0), dusk_rose, 4.0 * won * (1.0 - won)) * strength;
        float takes = 1.0 - smoothstep(0.1, 1.0, p.glow);
        color = mix(color, by_night * takes + albedo * own, dark_eye);
    }
    return color;
}
#endif

// The soft edge of a shadow burns a little: the sun's light through the thin air at an edge reads warm before it goes
// into the blue of the shade, as painters put it down (the moon's edges stay cool). reach: how much of the sun gets
// there (0..1 a channel).
vec3 shadow_edge(vec3 reach) {
    return pow(max(reach, 0.0), mix(vec3(1.0), vec3(0.72, 1.0, 1.4), g_light_dir.w));
}

// How the sun lights a face: a little past side-on still catches some (the light wraps), so block sides don't go
// black when the sun is low.
float sun_facing(vec3 n, vec3 light_dir) {
    float d = dot(n, light_dir);
    return clamp((d + 0.15) / 1.15, 0.0, 1.0);
}

// GGX highlight (per unit of light reaching a surface), for a light from l, seen from v. f0, f90: how much it mirrors
// straight on, and at a slant.
float ggx_specular(vec3 n, vec3 v, vec3 l, float smoothness, float f0, float f90) {
    float roughness = max(sqr(1.0 - smoothness), 0.02);
    float a2 = roughness * roughness;
    vec3 h = normalize(l + v);
    float nh = max(dot(n, h), 0.0);
    float nl = max(dot(n, l), 0.0);
    float nv = max(dot(n, v), 1e-3);
    float vh = clamp(dot(v, h), 0.0, 1.0); // rounding can take it past 1 with the light right behind you
    float d = a2 / (PI * sqr(nh * nh * (a2 - 1.0) + 1.0));
    float k = roughness * 0.5;
    float g = nl / (nl * (1.0 - k) + k) / (nv * (1.0 - k) + k);
    float f = f0 + max(f90 - f0, 0.0) * pow(1.0 - vh, 5.0);
    return d * g * f * 0.25 * PI;
}

float ggx_specular(vec3 n, vec3 v, vec3 l, float smoothness, float f0) {
    return ggx_specular(n, v, l, smoothness, f0, 1.0);
}

#endif
