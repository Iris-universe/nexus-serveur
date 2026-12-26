package uni.mixin;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
/** Un mod peut créer ses propres registres : sans lui, personne ne lit ces numéros. */
@Mixin(value = RegistryManager.class, remap = false)
abstract class RegistresMixin {
    @ModifyVariable(method = "applySnapshot(Ljava/util/Map;Z)Ljava/util/Set;", at = @At("HEAD"), argsOnly = true)
    private static Map<ResourceLocation, RegistrySnapshot> uni$connus(Map<ResourceLocation, RegistrySnapshot> m) { if (!uni.Universel.pions) return m; var r = new HashMap<>(m); r.keySet().removeIf(k -> !BuiltInRegistries.REGISTRY.containsKey(k)); return r; }
}
