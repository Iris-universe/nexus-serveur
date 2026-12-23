package nexus.mixin;

import net.neoforged.neoforge.network.ConfigSync;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les réglages « serveur » sont communs à tout le jeu : ceux de l'autre serveur ne remplacent pas ceux du monde solo qui tourne derrière. */
@Mixin(value = ConfigSync.class, remap = false)
abstract class ReglagesMixin {
    @Inject(method = "receiveSyncedConfig", at = @At("HEAD"), cancellable = true)
    private static void nexus$garder(byte[] b, String nom, CallbackInfo c) { if (nexus.Seuil.derriere != null) c.cancel(); }
}
