package dev.creategalore.bridge.mixin;

import com.enzonic.aeronauticswinds.util.Noise3D;
import com.enzonic.aeronauticswinds.weather.WeatherRegions;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Winds & Weather slides its weather map along with a drift that differs from place to place and itself changes over
 * time, and moves it by drift(place, time) * time instead of adding the drift up. Both changes are multiplied by the
 * world's age. Over time, the map scrolls faster the older the world gets: on a fresh world a rain spell lasts a
 * minute or two, after 1.5 million ticks (about 21 hours of the server running) 10-20 s, after 3 million about 5 s, up
 * to a hundred times an hour. From place to place, neighbours drift apart until the map is crumpled into spots smaller
 * than a cloud. Its rain, storms, lightning, snow and puddles flickered on and off with it, and every cloud in the sky
 * (the mod's own, and a shader pack's that follow the weather map) changed shape several times a second.
 *
 * So the drift is read at time 0, a steady speed, and counts for at most {@link #TURN} ticks: the map then walks back
 * the way it came, and out again. Weather spells last minutes at any world age, the share of wet weather stays the
 * same, and an old world's map is as smooth as one's in its first hours. The rain (sample) and the clouds
 * (sampleCloudProperties, the overload the other two call) read the same map, so it rains from under the clouds that
 * show it.
 */
@Mixin(value = WeatherRegions.class, remap = false)
public abstract class WindsSteadyDriftMixin {
    /** 8 hours and 20 minutes of the server running. */
    @Unique
    private static final double TURN = 600_000;

    @Redirect(
        method = "sample(IIJ)Lcom/enzonic/aeronauticswinds/weather/WeatherRegions$WeatherState;",
        at = @At(value = "INVOKE", target = "Lcom/enzonic/aeronauticswinds/util/Noise3D;fbm(DDDIDD)D"))
    private double create_galore_bridge$steadyRain(Noise3D noise, double x, double z, double t, int octaves,
            double lacunarity, double gain, int blockX, int blockZ, long time) {
        return noise.fbm(x, z, 0.0, octaves, lacunarity, gain) * create_galore_bridge$share(time);
    }

    @Redirect(
        method = "sampleCloudProperties(Lnet/minecraft/world/level/Level;DDDF)Lcom/enzonic/aeronauticswinds/weather/WeatherRegions$CloudVisualProperties;",
        at = @At(value = "INVOKE", target = "Lcom/enzonic/aeronauticswinds/util/Noise3D;fbm(DDDIDD)D"))
    private double create_galore_bridge$steadyClouds(Noise3D noise, double x, double z, double t, int octaves,
            double lacunarity, double gain, Level level, double blockX, double blockZ, double time, float partial) {
        return noise.fbm(x, z, 0.0, octaves, lacunarity, gain) * create_galore_bridge$share(time);
    }

    /** What the mod multiplies by the world's age, so that the product is the age walked back and forth in TURN. */
    @Unique
    private static double create_galore_bridge$share(double time) {
        if (time <= TURN) return 1.0;
        double t = time % (2 * TURN);
        return (t > TURN ? 2 * TURN - t : t) / time;
    }
}
