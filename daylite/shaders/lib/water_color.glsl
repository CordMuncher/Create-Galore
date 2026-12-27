// Water's colour: the light it soaks up and the light it scatters, per block of water, shifted by the biome's water
// colour; and how much its surface reflects.
//
// Water soaks up red the most and blue the least (water_absorption), so what lies under it goes green-blue and then
// dark with depth, and it scatters a little light back towards you, so deep water has a body of its own colour
// instead of going black. A biome whose water Minecraft colours darker in a channel than the plain ocean's blue soaks
// up more of that channel (a third of the way to what that colour alone would say): a swamp's water goes murky
// green-brown, a warm ocean's clear turquoise, a cold one deep blue.

#if !defined LIB_WATER_COLOR
#define LIB_WATER_COLOR

#include "/lib/common.glsl"

const vec3 water_absorption = vec3(0.30, 0.065, 0.032); // per block
// Per block, the light it scatters: little, and most of it blue (as small particles scatter), so deep water reads
// navy, not milky.
const vec3 water_scatter = vec3(0.0002, 0.0004, 0.00093);
// Light scattered more than once comes back too: the scattered light's share of the water's own glow.
const float water_scatter_boost = 3.0;
const vec3 water_extinction = water_absorption + water_scatter;
// Seen from inside: a little clearer (you can see further while you swim), and more scattered light, so the water
// round you glows (program/fog.fsh).
const vec3 water_absorption_inside = vec3(0.20, 0.065, 0.05);
const float water_scatter_inside = 0.03;
const vec3 water_extinction_inside = water_absorption_inside + water_scatter_inside;
// How much darker the water gets per block down (more than it really does: it is what tells up from down in it).
const vec3 water_darker_down = vec3(0.11, 0.05, 0.036);

// The water around you along a look d blocks long (program/fog.fsh, and what the surface mirrors from under it in
// program/water_reflect.csh): what is behind dims and turns blue-green, and the water's own light comes in, more of it
// where the look goes up to the bright surface, less where it goes down into the deep. dir: the look; lit: the light in
// the water about you.
vec3 water_inside(vec3 color, vec3 dir, float d, vec3 lit) {
    // The sky's blue through water is a blue-green: neither the light nor what stands in it is a pure blue.
    color.g = max(color.g, mix(color.g, color.b, 0.35));
    lit = mix(lit, vec3(luminance(lit)), 0.5) * vec3(0.5, 0.96, 1.08);
    vec3 fades = max(water_extinction_inside - water_darker_down * dir.y, 0.02);
    vec3 scattered = lit * water_scatter_inside / fades * (1.0 - exp(-fades * d));
    return color * exp(-water_extinction_inside * d) + scattered;
}

// The plain ocean's water colour (Minecraft's 0x3F76E4), linear.
const vec3 water_ocean_color = vec3(0.0497, 0.1812, 0.7758);

// The water's absorption for its biome's water colour (sRGB, as the vertex colour gives it).
vec3 water_absorption_for(vec3 biome_srgb) {
    vec3 c = max(srgb_to_linear(biome_srgb), vec3(1e-3));
    vec3 darker = water_ocean_color / c; // over 1 where this water is darker than the ocean's in that channel
    return water_absorption * clamp(1.0 + (darker - 1.0) / 3.0, 0.5, 4.0);
}

// Seen through the surface, what lies under it fades into the water's own colour much sooner than the light going
// down to it dims: the fine silt and life in real water hide a floor a few blocks down while it is still lit (so
// shallows stay clear, a sandy floor fades out within about 15 blocks of water, and deep water is a body of its own,
// a navy, instead of a tinted floor or black). water_murk: per block, what it takes off the floor's light
// on the way up to the surface besides the water itself; water_murk_glow: how much of what it takes it scatters
// back towards you (little, and more blue than green: with more
// green in it the sea turns to a tropical lagoon). Only the surfaces' look at what lies under them takes it (the water
// passes); the light going down (shadow.glsl, the lighting pass) and the water round you when you swim don't.
const vec3 water_murk = vec3(0.15, 0.155, 0.12);
const vec3 water_murk_glow = vec3(0.009, 0.0165, 0.033);

// What a look through the surface loses per block (water_absorption_for, the scattering and the murk), and what it
// scatters back towards you per block (the water's own glow), for the biome's water colour.
vec3 water_view_extinction(vec3 biome_srgb) {
    return water_absorption_for(biome_srgb) + water_scatter + water_murk;
}
// The water's own colour is drawn four times stronger than those numbers give: real deep water sends back a few
// hundredths of the light on it, which reads as near black beside a sunlit shore; the look we follow gives a sea or
// a lake a clear blue body in the sun.
const vec3 water_view_glow = (water_scatter * water_scatter_boost + water_murk * water_murk_glow) * 4.0;

// Snell's law at the surface: how much of the light is reflected (unpolarised), for the cosine between the look and
// the normal on the side it comes from, and eta the other side's index over this side's (1.333 from the air into
// water, 1 / 1.333 from inside). From inside, past about 48.6 degrees it all reflects.
float fresnel_dielectric(float cos_i, float eta) {
    float c = clamp(cos_i, 0.0, 1.0);
    float g2 = eta * eta - 1.0 + c * c;
    if (g2 <= 0.0) {
        return 1.0;
    }
    float g = sqrt(g2);
    float a = (g - c) / (g + c);
    float b = (c * (g + c) - 1.0) / (c * (g - c) + 1.0);
    return clamp(0.5 * a * a * (1.0 + b * b), 0.0, 1.0);
}

const float water_ior = 1.333;

#endif
