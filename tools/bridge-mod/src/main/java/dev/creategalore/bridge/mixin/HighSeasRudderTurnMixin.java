package dev.creategalore.bridge.mixin;

import com.maxenonyme.highseas.block.RudderBlock;
import com.simibubi.create.content.decoration.copycat.WaterloggedCopycatBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Deep Seas' High Seas Rudder doesn't say how it turns, so a schematic turned a quarter keeps its rudder blade across
 * the ship instead of along the keel. Such a blade steers the ship the wrong way (measured on a brigantine, a longship,
 * a paddle steamer and a submarine printed facing east and west). Turn the blade with the rest of the build.
 */
@Mixin(RudderBlock.class)
public abstract class HighSeasRudderTurnMixin extends WaterloggedCopycatBlock {
    private HighSeasRudderTurnMixin(Properties properties) {
        super(properties);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction.Axis axis = state.getValue(RudderBlock.AXIS);
        boolean quarter = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        if (!quarter || axis == Direction.Axis.Y) return state;
        return state.setValue(RudderBlock.AXIS, axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
    }
}
