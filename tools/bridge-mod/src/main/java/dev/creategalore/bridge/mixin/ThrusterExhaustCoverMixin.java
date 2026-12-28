package dev.creategalore.bridge.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.creategalore.bridge.client.ExhaustCover;
import dev.propulsionteam.propulsionsimulated.particles.ion.IonParticle;
import dev.propulsionteam.propulsionsimulated.particles.plasma.PlasmaParticle;
import dev.propulsionteam.propulsionsimulated.particles.plume.PlumeParticle;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SimpleAnimatedParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * The puffs of Create: Propulsion's exhaust share a budget of screen to cover (see {@link ExhaustCover}). None of the
 * three draws itself in a way of its own (1.1.5), so this adds the method to them.
 */
@Pseudo
@Mixin(value = {PlumeParticle.class, IonParticle.class, PlasmaParticle.class}, remap = false)
public abstract class ThrusterExhaustCoverMixin extends SimpleAnimatedParticle {
    @Unique
    private final float create_galore_bridge$rank = ExhaustCover.rank();

    private ThrusterExhaustCoverMixin(ClientLevel level, double x, double y, double z, SpriteSet sprites, float gravity) {
        super(level, x, y, z, sprites, gravity);
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partial) {
        if (ExhaustCover.draws(camera, Mth.lerp(partial, xo, x), Mth.lerp(partial, yo, y), Mth.lerp(partial, zo, z),
                getQuadSize(partial), create_galore_bridge$rank)) {
            super.render(buffer, camera, partial);
        }
    }
}
