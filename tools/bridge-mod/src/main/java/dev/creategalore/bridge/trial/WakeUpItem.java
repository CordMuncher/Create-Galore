package dev.creategalore.bridge.trial;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** The way out of the test world: used, it opens your eyes; used while sneaking, it puts the build back at its start. */
final class WakeUpItem extends Item {
    WakeUpItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) {
            if (player.isSecondaryUseActive()) Trials.restart(server);
            else Trials.leave(server);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.create_galore_bridge.wake_up.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.create_galore_bridge.wake_up.tooltip.sneak").withStyle(ChatFormatting.GRAY));
    }
}
