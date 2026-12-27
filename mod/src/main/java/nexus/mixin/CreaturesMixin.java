package nexus.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import nexus.client.aisance.Aisance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Trop de créatures : les plus lointaines sont dessinées simplement (Aisance.silhouettes). */
@Mixin(EntityRenderDispatcher.class)
abstract class CreaturesMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void nexus$proches(Entity e, Frustum f, double x, double y, double z, CallbackInfoReturnable<Boolean> c) { if (!Aisance.entiere(e, x, y, z)) c.setReturnValue(false); }
}
