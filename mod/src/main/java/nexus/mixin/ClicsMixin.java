package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import nexus.Numeros;
import org.spongepowered.asm.mixin.Mixin;

/** Après un clic, chaque numéro est dans une seule pile. */
@Mixin(AbstractContainerMenu.class)
abstract class ClicsMixin {
    @WrapMethod(method = "clicked") private void nexus$clic(int i, int b, ClickType t, Player j, Operation<Void> o) { Numeros.clic((AbstractContainerMenu) (Object) this, j, t, () -> o.call(i, b, t, j)); }
}
