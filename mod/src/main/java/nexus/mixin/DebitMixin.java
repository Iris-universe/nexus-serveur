package nexus.mixin;

import io.netty.channel.ChannelPipeline;
import io.netty.handler.traffic.ChannelTrafficShapingHandler;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import nexus.client.aisance.Aisance;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ce jeu ne lit pas plus vite que ce que ce PC accepte : le reste attend chez le serveur, qui n'y peut rien. Au plus une demi-seconde d'attente d'affilée, pour que les signes de vie passent. */
@Mixin(Connection.class)
abstract class DebitMixin {
    @Shadow @Final private PacketFlow receiving;
    @Inject(method = "configurePacketHandler", at = @At("TAIL"))
    private void nexus$doucement(ChannelPipeline p, CallbackInfo c) { if (receiving == PacketFlow.CLIENTBOUND && !(p.channel() instanceof io.netty.channel.local.LocalChannel)) p.addFirst("nexus_debit", new ChannelTrafficShapingHandler(0, Aisance.profil().debit * 1_000_000L, 250, 500)); }
}
