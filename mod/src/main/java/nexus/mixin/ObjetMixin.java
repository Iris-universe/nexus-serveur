package nexus.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.*;
import nexus.client.Rendu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Un objet garde le shader de son univers, où qu'il soit (client/Shaders). */
@Mixin(ItemRenderer.class)
public abstract class ObjetMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true) private MultiBufferSource nexus$voyageur(MultiBufferSource b, @Local(argsOnly = true) ItemStack s, @Local(argsOnly = true) ItemDisplayContext c) { return Rendu.objet(s, c, b); }
}
