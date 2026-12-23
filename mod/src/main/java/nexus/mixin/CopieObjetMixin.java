package nexus.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** /give, /item … with : un cachet écrit à la main n'est pas un cachet. */
@Mixin(ItemInput.class)
abstract class CopieObjetMixin { @ModifyReturnValue(method = "createItemStack", at = @At("RETURN")) private ItemStack nexus$net(ItemStack s) { return nexus.Numeros.nettoyer(s); } }
