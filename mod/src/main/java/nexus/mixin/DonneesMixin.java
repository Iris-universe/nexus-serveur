package nexus.mixin;

import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.payload.RegistryDataMapSyncPayload;
import net.neoforged.neoforge.registries.ClientRegistryManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pareil pour les données de NeoForge accrochées aux objets (compost, combustibles…) : le monde solo s'en sert pendant qu'il tourne derrière. */
@Mixin(value = ClientRegistryManager.class, remap = false)
abstract class DonneesMixin {
    @Inject(method = "handleDataMapSync", at = @At("HEAD"), cancellable = true)
    private static void nexus$garder(RegistryDataMapSyncPayload<?> p, IPayloadContext x, CallbackInfo c) { if (nexus.Seuil.derriere != null) c.cancel(); }
}
