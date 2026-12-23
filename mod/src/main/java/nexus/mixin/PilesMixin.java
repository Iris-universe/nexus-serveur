package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.function.Consumer;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import nexus.Numeros;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les numéros d'une pile venue d'ailleurs suivent la pile (Numeros). Une pile d'ici : rien. */
@Mixin(ItemStack.class)
abstract class PilesMixin {
    @Shadow private int count; @Shadow @Final PatchedDataComponentMap components;
    @Unique private ItemStack nexus$moi() { return (ItemStack) (Object) this; }
    @Inject(method = "setCount", at = @At("HEAD")) private void nexus$change(int n, CallbackInfo c) { if (components != null) Numeros.change(nexus$moi(), components, count, n); }
    @WrapMethod(method = "split") private ItemStack nexus$separe(int n, Operation<ItemStack> o) { return Numeros.separe(nexus$moi(), () -> o.call(n)); }
    @WrapMethod(method = "copyWithCount") private ItemStack nexus$copie(int n, Operation<ItemStack> o) { return Numeros.copie(nexus$moi(), n, () -> o.call(n)); }
    @WrapMethod(method = "copyAndClear") private ItemStack nexus$tout(Operation<ItemStack> o) { return Numeros.sansCompter(() -> o.call()); }
    @WrapMethod(method = "finishUsingItem") private ItemStack nexus$mange(Level l, LivingEntity e, Operation<ItemStack> o) { return Numeros.use(() -> o.call(l, e)); }
    @WrapMethod(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V") private void nexus$casse(int n, ServerLevel l, LivingEntity e, Consumer<Item> f, Operation<Void> o) { Numeros.use(() -> o.call(n, l, e, f)); }
}
