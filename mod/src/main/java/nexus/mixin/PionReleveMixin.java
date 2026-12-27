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
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.RegistrySnapshot;

/** Ce qu'un monde d'ici annonce de ses listes : jamais les pions, qui viennent d'ailleurs. */
@Mixin(value = RegistrySnapshot.class, remap = false)
abstract class PionReleveMixin { @WrapOperation(method = "<init>(Lnet/minecraft/core/Registry;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;keySet()Ljava/util/Set;")) private Set<ResourceLocation> nexus$dIci(Registry<?> r, Operation<Set<ResourceLocation>> o) { var s = o.call(r); if (!Greffon.presents()) return s; var n = new LinkedHashSet<>(s); n.removeIf(k -> Greffon.pion(r, k)); return n; } }
