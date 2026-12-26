package dev.creategalore.bridge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.creategalore.bridge.load.VariantStates;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Launch speed: a blockstate file's variants look their states up in an index instead of testing every state. */
@Mixin(BlockStateModelLoader.class)
public abstract class BlockStateVariantsMixin {
    /** The index of the block being loaded; a loader works through the blocks one at a time, on one thread. */
    @Unique
    private VariantStates create_galore_bridge$index;

    @ModifyReturnValue(method = "predicate", at = @At("RETURN"))
    private static Predicate<BlockState> create_galore_bridge$noteVariant(Predicate<BlockState> vanilla,
            @Local(argsOnly = true) StateDefinition<Block, BlockState> definition, @Local Map<Property<?>, Comparable<?>> wanted) {
        return new VariantStates.Variant(definition, wanted, vanilla);
    }

    /** The lambda run for each variant of a file; the stream it filters is every state of the variant's definition. */
    @WrapOperation(method = "lambda$loadBlockStateDefinitions$8",
            at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;filter(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"))
    private Stream<BlockState> create_galore_bridge$lookUp(Stream<BlockState> states, Predicate<BlockState> test,
            Operation<Stream<BlockState>> original) {
        if (!(test instanceof VariantStates.Variant variant) || !variant.worthIndexing()) return original.call(states, test);
        create_galore_bridge$index = VariantStates.of(create_galore_bridge$index, variant.definition());
        return create_galore_bridge$index.matching(variant.wanted());
    }
}
