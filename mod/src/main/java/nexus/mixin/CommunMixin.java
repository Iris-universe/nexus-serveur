package nexus.mixin;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** La connexion préparée en avance qui tombe ne ferme pas la partie en cours ; l'autre serveur qui s'éteint ramène chez soi. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class CommunMixin {
    @Shadow @Final protected Connection connection;
    @Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
    private void nexus$coupe(DisconnectionDetails d, CallbackInfo c) { if (nexus.client.Bascule.coupe(connection, d)) c.cancel(); }
}
