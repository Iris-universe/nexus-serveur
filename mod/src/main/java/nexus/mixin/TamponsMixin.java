package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import nexus.client.Tampons;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sodium garde ses tampons d'envoi d'un monde à l'autre (client/Tampons). Sans Sodium, ou s'il a changé, rien. */
@Pseudo @Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegionManager", remap = false)
public abstract class TamponsMixin {
    @Inject(method = "createStagingBuffer", at = @At("HEAD"), cancellable = true, require = 0)
    private static void nexus$reprendre(@Coerce Object liste, CallbackInfoReturnable<Object> r) { Object t = Tampons.prendre(); if (t != null) r.setReturnValue(t); }
    @WrapOperation(method = "delete", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/gl/arena/staging/StagingBuffer;delete(Lnet/caffeinemc/mods/sodium/client/gl/device/CommandList;)V"), require = 0)
    private void nexus$garder(@Coerce Object tampon, @Coerce Object liste, Operation<Void> detruire) { if (!Tampons.rendre(tampon)) detruire.call(tampon, liste); }
}
