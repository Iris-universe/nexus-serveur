package nexus.mixin;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import nexus.pions.Envois;
@Mixin(ServerCommonPacketListenerImpl.class)
abstract class PionEnvoiMixin {
    @org.spongepowered.asm.mixin.Unique private boolean nexus$dedans;
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V", at = @At("HEAD"), cancellable = true)
    private void nexus$trier(Packet<?> p, PacketSendListener s, CallbackInfo i) {
        if (nexus$dedans) return; var m = (ServerCommonPacketListenerImpl) (Object) this; var q = Envois.filtrer(p, m); if (q == p) return; i.cancel(); if (q == null) return;
        nexus$dedans = true; try { m.send(q, s); } finally { nexus$dedans = false; }
    }
}
