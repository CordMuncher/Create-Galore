package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.client.ShaderLoad;
import dev.ryanhcode.sable.network.packets.udp.SableUDPClientboundKeepAlivePacket;
import dev.ryanhcode.sable.network.udp.AddressedSableUDPPacket;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sable answers its own keep-alives on the render thread, and a server that hears nothing for 25 seconds sends that
 * player's ship movement over the ordinary connection until they rejoin. While a shader pack loads (see
 * {@link ShaderLoad}) the network thread answers instead; the answer only needs the connection, not the world.
 */
@Mixin(targets = "dev.ryanhcode.sable.network.udp.handler.SableUDPChannelHandlerClient", remap = false)
public abstract class SableLoadKeepAliveMixin {
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Ldev/ryanhcode/sable/network/udp/AddressedSableUDPPacket;)V",
            at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$answerWhileShadersLoad(ChannelHandlerContext ctx, AddressedSableUDPPacket msg, CallbackInfo ci) {
        // Nobody to answer for while the player is still joining: Sable's own way then.
        if (ShaderLoad.running() && msg.packet() instanceof SableUDPClientboundKeepAlivePacket keepAlive
                && Minecraft.getInstance().getConnection() != null) {
            keepAlive.handleClient(null);
            ci.cancel();
        }
    }
}
