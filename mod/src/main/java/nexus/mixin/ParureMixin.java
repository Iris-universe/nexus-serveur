package nexus.mixin;

import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import nexus.client.Parure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Un objet venu d'un addon Bedrock porte le nom de son modèle (client/Parure). */
@Mixin(ItemRenderer.class)
abstract class ParureMixin {
    @Inject(method = "getModel", at = @At("HEAD"), cancellable = true) private void nexus$parure(ItemStack s, Level l, LivingEntity e, int n, CallbackInfoReturnable<BakedModel> c) { BakedModel m = Parure.modele(s); if (m != null) c.setReturnValue(m); }
}
