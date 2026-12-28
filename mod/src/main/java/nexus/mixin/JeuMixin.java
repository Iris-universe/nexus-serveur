package nexus.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class JeuMixin {
    @Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
    private void nexus$monde(ClientLevel l, ReceivingLevelScreen.Reason r, CallbackInfo c) { if (nexus.client.Bascule.poser((Minecraft) (Object) this, l)) c.cancel(); }
    /** Une image dessinée de force, au milieu d'autre chose (un changement de dimension, un écran imposé). */
    @Inject(method = "runTick", at = @At("HEAD")) private void nexus$force(boolean entiere, CallbackInfo c) { if (!entiere) nexus.client.Bascule.forcer(true); }
    @Inject(method = "runTick", at = @At("RETURN")) private void nexus$finForce(boolean entiere, CallbackInfo c) { if (!entiere) nexus.client.Bascule.forcer(false); }
    /** On quitte pour de bon : le monde solo resté derrière se ferme et se sauve, comme d'habitude. */
    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("HEAD"))
    private void nexus$quitter(Screen s, boolean b, CallbackInfo c) { nexus.client.Bascule.quitter((Minecraft) (Object) this); }
}
