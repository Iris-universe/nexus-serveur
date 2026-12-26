package uni.mixin;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.client.Crayon;
@Mixin(GuiGraphics.class)
abstract class ObjetMixin {
    @Shadow public abstract PoseStack pose(); @Shadow public abstract void flush();
    @Inject(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V", at = @At("HEAD"), cancellable = true)
    private void uni$noter(LivingEntity e, Level l, ItemStack s, int x, int y, int k, int z, CallbackInfo i) { if (Crayon.note) { flush(); Crayon.objet(s, x, y, pose().last().pose()); i.cancel(); } }
}
