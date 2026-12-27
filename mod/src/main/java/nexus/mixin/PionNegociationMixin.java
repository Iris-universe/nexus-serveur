package nexus.mixin;
import java.util.*;
import net.neoforged.neoforge.network.negotiation.*;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
/** Un joueur au modpack public n’a pas les canaux des mods : on ne négocie que ceux qu'il a. Un joueur ordinaire est contrôlé comme avant. */
@Mixin(value = NetworkRegistry.class, remap = false)
abstract class PionNegociationMixin {
    @Redirect(method = "initializeNeoForgeConnection(Lnet/minecraft/network/protocol/configuration/ServerConfigurationPacketListener;Ljava/util/Map;)V", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/network/negotiation/NetworkComponentNegotiator;negotiate(Ljava/util/List;Ljava/util/List;)Lnet/neoforged/neoforge/network/negotiation/NegotiationResult;"))
    private static NegotiationResult nexus$negocier(List<NegotiableNetworkComponent> s, List<NegotiableNetworkComponent> c) {
        var ids = new HashSet<net.minecraft.resources.ResourceLocation>(); c.forEach(x -> ids.add(x.id()));
        // appelé deux fois, pour l'entrée puis pour le jeu : chacune a ses propres canaux pions_
        if (ids.stream().anyMatch(x -> x.getNamespace().equals("nexus") && x.getPath().startsWith("pions_"))) s = s.stream().filter(x -> ids.contains(x.id())).toList();
        return NetworkComponentNegotiator.negotiate(s, c);
    }
}
