package nexus.mixin;

import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pas d'écran « chargement du terrain » : l'autre monde se construit à côté pendant qu'on joue dans celui-ci. */
@Mixin(ClientPacketListener.class)
abstract class PartieMixin {
    @Inject(method = "startWaitingForNewLevel(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/gui/screens/ReceivingLevelScreen$Reason;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/resources/ResourceKey;)V", at = @At("HEAD"), cancellable = true)
    private void nexus$sansEcran(LocalPlayer j, ClientLevel l, ReceivingLevelScreen.Reason r, ResourceKey<Level> a, ResourceKey<Level> b, CallbackInfo c) { if (nexus.client.Bascule.enCours()) c.cancel(); }
}
