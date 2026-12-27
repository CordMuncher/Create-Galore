// What the game does to your eyes: night vision, blindness and a warden's darkness. Minecraft draws them with its own light
// map and its own fog, and the pack uses neither, so without this file they would change nothing.

#if !defined LIB_EYES
#define LIB_EYES

uniform float nightVision;         // 0..1, it flickers as it runs out
uniform float blindness;           // 0..1
uniform float darknessFactor;      // 0..1, how far the darkness has closed in
uniform float darknessLightFactor; // how much light its slow pulse takes just now

// The light night vision adds to every surface: enough to see a cave's walls and the land at night by, and less than the shade
// of a day, so that lamps and the moon still count.
vec3 night_vision_light() {
    return vec3(0.2, 0.22, 0.25) * nightVision;
}

// How much of what is dist blocks off still reaches you: a few steps when blind, a small room in the darkness.
float eyes_reach(float dist) {
    float blind = blindness * smoothstep(1.5, 6.0, dist);
    float dark = darknessFactor * smoothstep(3.0, 15.0, dist);
    return (1.0 - blind) * (1.0 - dark) * (1.0 - clamp(darknessLightFactor, 0.0, 1.0));
}

#endif
