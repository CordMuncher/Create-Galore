package dev.creategalore.bridge.mixin;

import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Schematicannon prints a belt as one Mechanical Belt as long as the schematic's belt data says. A schematic made from
 * blocks alone (the book's models) has no such data, so the length was 0 and the cannon left bare shafts with no belt.
 * The blocks themselves show the belt: count its segments, and take their casing from the block state.
 */
@Mixin(value = SchematicannonBlockEntity.class, remap = false)
public abstract class SchematicannonBeltMixin {
    @Inject(method = "launchBlockOrBelt", at = @At("HEAD"))
    private void create_galore_bridge$measureBelt(BlockPos target, ItemStack icon, BlockState state, BlockEntity be, CallbackInfo ci) {
        if (!(be instanceof BeltBlockEntity belt) || belt.beltLength != 0 || belt.getLevel() == null) return;
        BlockGetter level = belt.getLevel();
        List<BlockPos> segments = new ArrayList<>();
        BlockPos at = target;
        while (at != null && segments.size() < 64 && level.getBlockState(at).getBlock() instanceof BeltBlock) {
            BlockPos back = BeltBlock.nextSegmentPosition(level.getBlockState(at), at, false);
            if (back == null || !(level.getBlockState(back).getBlock() instanceof BeltBlock)) break;
            at = back;
            segments.add(at);
        }
        segments.clear();
        while (at != null && segments.size() < 64 && level.getBlockState(at).getBlock() instanceof BeltBlock) {
            segments.add(at);
            at = BeltBlock.nextSegmentPosition(level.getBlockState(at), at, true);
        }
        for (BlockPos p : segments) {
            if (!(level.getBlockEntity(p) instanceof BeltBlockEntity part)) continue;
            part.beltLength = segments.size();
            if (part.casing == BeltBlockEntity.CasingType.NONE && level.getBlockState(p).getValue(BeltBlock.CASING))
                part.casing = BeltBlockEntity.CasingType.ANDESITE;
        }
    }
}
