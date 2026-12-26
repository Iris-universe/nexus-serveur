package nexus.mixin;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.*;
import net.neoforged.neoforge.registries.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Les mêmes listes que celles qu'on a : ne rien refaire. Les pions, au bout, ne comptent pas. Les refaire pendant que le monde solo tourne derrière lui ferait tout tomber. */
@Mixin(value = RegistryManager.class, remap = false)
abstract class RegistresMixin {
    @Inject(method = "applySnapshot(Ljava/util/Map;Z)Ljava/util/Set;", at = @At("HEAD"), cancellable = true)
    private static void nexus$pareil(Map<ResourceLocation, RegistrySnapshot> s, boolean local, CallbackInfoReturnable<Set<ResourceKey<?>>> r) {
        for (var e : s.entrySet()) {
            var l = BuiltInRegistries.REGISTRY.get(e.getKey()); if (l == null) { if (e.getValue().getIds().isEmpty()) continue; return; }
            var ids = e.getValue().getIds(); if (ids.size() != nexus.pions.Greffon.sans(l)) return; for (var x : ids.int2ObjectEntrySet()) { var v = l.get(x.getValue()); if (v == null || nexus$id(l, v) != x.getIntKey() || !l.containsKey(x.getValue())) return; }
        }
        r.setReturnValue(Set.of());
    }
    @SuppressWarnings({"unchecked", "rawtypes"}) private static int nexus$id(net.minecraft.core.Registry l, Object v) { return l.getId(v); }
}
