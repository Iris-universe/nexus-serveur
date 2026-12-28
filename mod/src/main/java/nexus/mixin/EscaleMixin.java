package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import nexus.client.Escale;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** La passerelle Bedrock n'est pas un serveur NeoForge : aucun message de mod ne lui part, et elle ne change pas l'habillage du jeu, commun aux deux mondes. */
@Mixin(net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl.class)
abstract class EscaleMixin {
    @Shadow @Final protected Connection connection;
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true) private void nexus$taire(Packet<?> p, CallbackInfo c) { if (p instanceof ServerboundCustomPayloadPacket x && Escale.est(connection) && !x.payload().type().id().getNamespace().equals("minecraft")) c.cancel(); }
    @Inject(method = "handleResourcePackPush", at = @At("HEAD"), cancellable = true) private void nexus$paquet(ClientboundResourcePackPushPacket p, CallbackInfo c) { if (Escale.est(connection)) { Escale.habits(connection, p); c.cancel(); } }
    @Inject(method = "handleResourcePackPop", at = @At("HEAD"), cancellable = true) private void nexus$sansPaquet(ClientboundResourcePackPopPacket p, CallbackInfo c) { if (Escale.est(connection)) c.cancel(); }
}
