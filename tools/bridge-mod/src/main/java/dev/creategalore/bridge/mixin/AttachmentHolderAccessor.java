package dev.creategalore.bridge.mixin;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Puts single saved mod attachments back on a player (trial/BodySwap). */
@Mixin(AttachmentHolder.class)
public interface AttachmentHolderAccessor {
    @Invoker("deserializeAttachments")
    void create_galore_bridge$read(HolderLookup.Provider provider, CompoundTag tag);
}
