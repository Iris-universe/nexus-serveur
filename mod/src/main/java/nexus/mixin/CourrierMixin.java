package nexus.mixin;

import net.minecraft.network.DisconnectionDetails;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Son monde solo ne s'éteint pas quand il passe une porte : il tourne derrière lui. */
@Mixin(ServerCommonPacketListenerImpl.class)
abstract class CourrierMixin {
    @Shadow @Final protected MinecraftServer server;
    @Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
    private void nexus$derriere(DisconnectionDetails d, CallbackInfo c) { if (nexus.Seuil.derriere == server) c.cancel(); }
}
