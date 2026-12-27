package uni.mixin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.client.Crayon;
/** Les objets des cases, le joueur les dessine lui-même : ils répondent sans aller-retour. */
@Mixin(AbstractContainerScreen.class)
abstract class CasesMixin {
    @Inject(method = "renderSlotContents", at = @At("HEAD"), cancellable = true, remap = false) private void uni$a(GuiGraphics g, ItemStack s, Slot c, String n, CallbackInfo i) { if (Crayon.note) i.cancel(); }
    @Inject(method = "renderFloatingItem", at = @At("HEAD"), cancellable = true) private void uni$b(GuiGraphics g, ItemStack s, int x, int y, String n, CallbackInfo i) { if (Crayon.note) i.cancel(); }
}
