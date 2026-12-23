package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.config.*;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Son monde solo s'arrête pendant qu'il est ailleurs : les réglages « serveur », communs à tout le jeu, servent encore là où il est. */
@Mixin(value = ServerLifecycleHooks.class, remap = false)
abstract class ArretMixin {
    @WrapOperation(method = "handleServerStopped", at = @At(value = "INVOKE", target = "Lnet/neoforged/fml/config/ConfigTracker;unloadConfigs(Lnet/neoforged/fml/config/ModConfig$Type;)V"))
    private static void nexus$garder(ConfigTracker t, ModConfig.Type y, Operation<Void> o, MinecraftServer s) { if (nexus.Seuil.derriere != s && nexus.Seuil.tombe != s) o.call(t, y); }
}
