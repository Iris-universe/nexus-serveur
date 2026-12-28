package nexus.mixin;

import java.util.Map;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagNetworkSerialization;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

/** Mêmes étiquettes : ne toucher qu'aux listes propres à ce serveur. Les autres sont partagées avec le monde solo qui tourne derrière. */
@Mixin(targets = "net.minecraft.client.multiplayer.TagCollector")
abstract class EtiquettesMixin {
    @Shadow @Final private Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> tags;
    @ModifyVariable(method = "updateTags", at = @At("HEAD"), argsOnly = true)
    private boolean nexus$pareil(boolean memoire, RegistryAccess a) { return memoire || nexus.client.Bascule.memesEtiquettes(tags, a); }
    /** Les pions, eux, ne sont à personne d'autre : ils prennent toujours les leurs. */
    @org.spongepowered.asm.mixin.injection.Inject(method = "updateTags", at = @At("TAIL"))
    private void nexus$pions(RegistryAccess a, boolean memoire, org.spongepowered.asm.mixin.injection.callback.CallbackInfo c) { if (!nexus.client.Escale.lit()) nexus.pions.client.Etiquettes.poser(tags); }
}
