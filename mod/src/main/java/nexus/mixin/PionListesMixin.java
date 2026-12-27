package nexus.mixin;

import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.*;
import nexus.pions.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.resources.*;
import net.neoforged.neoforge.network.handlers.ClientPayloadHandler;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.payload.FrozenRegistrySyncCompletedPayload;
import net.neoforged.neoforge.registries.RegistrySnapshot;

/** La liste d'un serveur ne remplace plus celle du jeu : elle reste avec sa connexion. */
@Mixin(value = ClientPayloadHandler.class, remap = false)
abstract class PionListesMixin {
    @WrapOperation(method = "handle(Lnet/neoforged/neoforge/network/payload/FrozenRegistrySyncCompletedPayload;Lnet/neoforged/neoforge/network/handling/IPayloadContext;)V", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/registries/RegistryManager;applySnapshot(Ljava/util/Map;Z)Ljava/util/Set;"))
    private static Set<ResourceKey<?>> nexus$garder(Map<ResourceLocation, RegistrySnapshot> m, boolean local, Operation<Set<ResourceKey<?>>> o, @Local(argsOnly = true) IPayloadContext c) { return Table.recevoir(m, c.connection()); }
}
