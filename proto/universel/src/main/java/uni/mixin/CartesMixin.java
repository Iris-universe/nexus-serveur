package uni.mixin;
import java.util.*;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.payload.*;
import net.neoforged.neoforge.registries.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value = ClientRegistryManager.class, remap = false)
abstract class CartesMixin {
    @Inject(method = "handleKnownDataMaps", at = @At("HEAD"), cancellable = true)
    private static void uni$oui(KnownRegistryDataMapsPayload p, IPayloadContext c, CallbackInfo i) {
        if (!uni.Universel.pions) return; i.cancel(); var m = new HashMap<net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<?>>, Collection<net.minecraft.resources.ResourceLocation>>();
        RegistryManager.getDataMaps().forEach((k, v) -> m.put(k, v.keySet())); c.reply(new KnownRegistryDataMapsReplyPayload(m));
    }
}
