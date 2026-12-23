package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.items.wrapper.*;
import nexus.Numeros;
import org.spongepowered.asm.mixin.Mixin;

/** Les coffres et les machines de tous les mods, vus par un tuyau ou un entonnoir : ils refont une pile à partir de deux. */
@Mixin({InvWrapper.class, SidedInvWrapper.class, ItemStackHandler.class, ComponentItemHandler.class, EntityEquipmentInvWrapper.class})
abstract class CasiersMixin {
    @WrapMethod(method = "insertItem") private ItemStack nexus$met(int i, ItemStack s, boolean essai, Operation<ItemStack> o) { return Numeros.casier((IItemHandler) this, i, s, essai, () -> o.call(i, s, essai)); }
    @WrapMethod(method = "extractItem") private ItemStack nexus$prend(int i, int n, boolean essai, Operation<ItemStack> o) { return Numeros.casier((IItemHandler) this, i, ItemStack.EMPTY, essai, () -> o.call(i, n, essai)); }
}
