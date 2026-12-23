package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.client.multiplayer.RegistryDataCollector;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Les listes de l'autre univers, déjà lues à côté pendant l'approche (client/Bascule). */
@Mixin(RegistryDataCollector.class)
abstract class ListesMixin {
    @WrapOperation(method = "collectGameRegistries", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/RegistryDataCollector$ContentsCollector;loadRegistries(Lnet/minecraft/server/packs/resources/ResourceProvider;Lnet/minecraft/core/RegistryAccess;)Lnet/minecraft/core/RegistryAccess;"))
    private RegistryAccess nexus$deja(RegistryDataCollector.ContentsCollector c, ResourceProvider p, RegistryAccess a, Operation<RegistryAccess> o) { RegistryAccess r = nexus.client.Bascule.listes((RegistryDataCollector) (Object) this); return r != null ? r : o.call(c, p, a); }
}
