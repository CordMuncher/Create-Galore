package dev.creategalore.bridge.mixin;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.theillusivec4.curios.Curios;
import top.theillusivec4.curios.api.SlotResult;

/**
 * "Is this item worn?" is answered by Curios once a tick and kept, but to find the kept answer it made a new stack of the
 * item and wrote all its components out as text, every time it was asked. Iron's Spells asks for every mob that is drawn
 * (does the player wear the invisibility ring?), in the picture and in the shadow map. That text is the same for an item
 * every time, so it is written once per item; what is asked, how long an answer is kept and the answer stay Curios's own.
 */
@Mixin(targets = "top.theillusivec4.curios.common.capability.CurioInventoryCapability", remap = false)
public abstract class CuriosItemKeyMixin {
    @Unique
    private static final Map<Item, String> create_galore_bridge$KEYS = new ConcurrentHashMap<>();

    @Shadow
    public abstract Optional<SlotResult> findFirstCurio(Predicate<ItemStack> filter, String key);

    @Inject(method = "findFirstCurio(Lnet/minecraft/world/item/Item;)Ljava/util/Optional;", at = @At("HEAD"), cancellable = true, remap = false)
    private void create_galore_bridge$keepKey(Item item, CallbackInfoReturnable<Optional<SlotResult>> cir) {
        String key = create_galore_bridge$KEYS.get(item);
        if (key == null) {
            key = Curios.itemCacheKey(item.getDefaultInstance());
            create_galore_bridge$KEYS.put(item, key);
        }
        cir.setReturnValue(this.findFirstCurio(stack -> stack.getItem() == item, key));
    }
}
