package uni.mixin;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.Envois;
@Mixin(ServerCommonPacketListenerImpl.class)
abstract class EnvoiMixin {
    @org.spongepowered.asm.mixin.Unique private boolean uni$dedans;
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V", at = @At("HEAD"), cancellable = true)
    private void uni$trier(Packet<?> p, PacketSendListener s, CallbackInfo i) {
        if (uni$dedans) return; var m = (ServerCommonPacketListenerImpl) (Object) this; var q = Envois.filtrer(p, m); if (q == p) return; i.cancel(); if (q == null) return;
        uni$dedans = true; try { m.send(q, s); } finally { uni$dedans = false; }
    }
}
