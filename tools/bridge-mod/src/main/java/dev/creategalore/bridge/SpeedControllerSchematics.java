package dev.creategalore.bridge;

import com.simibubi.create.api.contraption.transformable.MovedBlockTransformerRegistries;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlock;
import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity;
import java.util.function.UnaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * A schematic printed turned keeps what its Rotation Speed Controllers drive turning the same way. A controller's speed
 * is set along the world's axis, not along anything on the block: +128 turns the large cogwheel on it clockwise seen
 * from one end of the axis, whichever way the schematic was turned. A build turned so that this axis points the other way
 * (half round always, a quarter turn one way or the other) kept the number and so ran everything behind the controller
 * backwards: measured, a helicopter printed half round pushed itself into the ground, and with the number's sign swapped it
 * flew like the one it was copied from. Create turns no setting of the controller itself, so the Bridge swaps the sign.
 *
 * <p>A mirrored print keeps the number: a mirror turns wheels and propellers opposite ways, so no sign suits both.
 */
public final class SpeedControllerSchematics {
    private static final ResourceLocation CONTROLLER = ResourceLocation.fromNamespaceAndPath("create", "rotation_speed_controller");

    private SpeedControllerSchematics() {
    }

    static void register(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(SpeedControllerSchematics::install));
    }

    private static void install() {
        BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(CONTROLLER).ifPresent(type -> {
            if (MovedBlockTransformerRegistries.BLOCK_ENTITY_TRANSFORMERS.get(type) == null)
                MovedBlockTransformerRegistries.BLOCK_ENTITY_TRANSFORMERS.register(type, SpeedControllerSchematics::transform);
        });
    }

    /** Create calls this for each controller of a schematic it prints, and of a contraption it puts back down turned. */
    private static void transform(BlockEntity be, StructureTransform transform) {
        if (!(be instanceof SpeedControllerBlockEntity controller) || transform.rotationAxis != Direction.Axis.Y) return;
        // Set as saved data is read, without telling neighbours: the printer's copy of the build has none running.
        controller.targetSpeed.value = turned(controller.targetSpeed.value, be.getBlockState(), transform::rotateFacing);
    }

    /**
     * The speed a controller needs to keep turning its cogwheel the way it did before {@code turn}.
     *
     * @param after the controller as it stands once turned
     */
    public static int turned(int speed, BlockState after, UnaryOperator<Direction> turn) {
        Direction.Axis cog = after.getValue(SpeedControllerBlock.HORIZONTAL_AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        for (Direction was : new Direction[]{Direction.EAST, Direction.SOUTH}) {
            Direction now = turn.apply(was);
            if (now.getAxis() == cog) return now.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? -speed : speed;
        }
        return speed;
    }
}
