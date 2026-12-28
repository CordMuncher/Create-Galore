package dev.creategalore.bridge.mixin;

import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a trapdoor is made of, which says whether a hand opens it (iron only follows redstone), for the Book's DoorCheck. */
@Mixin(TrapDoorBlock.class)
public interface TrapDoorTypeAccessor {
    @Accessor("type")
    BlockSetType create_galore_bridge$type();
}
