package dev.creategalore.bridge;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * About 300 modded blocks have a direction but don't override {@code rotate}, so in a schematic, structure or
 * contraption turned a quarter they keep pointing the old way: a tail fin of Copycat Wings ends up across the plane.
 * This turns them with everything around them. Blocks with a {@code rotate} of their own, inherited or not, are left
 * to it, so nothing is turned twice.
 */
public final class BlockTurns {
    private static final ClassValue<Boolean> UNTOLD = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null && c != BlockBehaviour.class; c = c.getSuperclass()) {
                try {
                    c.getDeclaredMethod("rotate", BlockState.class, Rotation.class);
                    return false;
                } catch (NoSuchMethodException e) {
                    // look further up
                } catch (LinkageError e) {
                    return false;
                }
            }
            return true;
        }
    };

    private BlockTurns() {}

    /** Whether this block class leaves turning to the game's default, which does nothing. */
    public static boolean untold(Class<?> block) {
        return UNTOLD.get(block);
    }

    /** The state with each direction and axis turned; one the block can't take stays as it is. */
    public static BlockState turn(BlockState state, Rotation rotation) {
        BlockState turned = state;
        for (Property<?> property : state.getProperties()) turned = turn(turned, property, rotation);
        return turned;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState turn(BlockState state, Property<T> property, Rotation rotation) {
        T now = state.getValue(property);
        Object next = now;
        if (now instanceof Direction side) next = rotation.rotate(side);
        else if (now instanceof Direction.Axis axis) {
            next = rotation.rotate(Direction.get(Direction.AxisDirection.POSITIVE, axis)).getAxis();
        }
        return next == now || !property.getPossibleValues().contains(next) ? state : state.setValue(property, (T) next);
    }
}
