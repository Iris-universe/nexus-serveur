package nexus.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.commands.ItemCommands;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** /item … from : une copie. */
@Mixin(ItemCommands.class)
abstract class CopieCaseMixin { @ModifyReturnValue(method = {"getEntityItem", "getBlockItem"}, at = @At("RETURN")) private static ItemStack nexus$net(ItemStack s) { return nexus.Numeros.nettoyer(s); } }
