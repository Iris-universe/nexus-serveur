package nexus.mixin;

import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tant qu'on n'a pas basculé, ce que l'autre serveur envoie attend, dans l'ordre (client/Bascule). */
@Mixin(Connection.class)
abstract class LiaisonMixin {
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void nexus$retenir(ChannelHandlerContext x, Packet<?> p, CallbackInfo c) { if (nexus.client.Bascule.retenir((Connection) (Object) this, p) || nexus.client.Bascule.fantome((Connection) (Object) this, p)) c.cancel(); }
}
