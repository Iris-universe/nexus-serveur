package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import nexus.Numeros;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;

/** L'écran du créatif : déplacer garde le cachet, copier ou inventer n'en donne pas. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class CreatifMixin {
    @Shadow public ServerPlayer player;
    @WrapOperation(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/Slot;setByPlayer(Lnet/minecraft/world/item/ItemStack;)V"))
    private void nexus$pose(Slot c, ItemStack s, Operation<Void> o) { Numeros.creatifPose(player, c, s); o.call(c, s); }
    @WrapOperation(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;drop(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private ItemEntity nexus$jette(ServerPlayer j, ItemStack s, boolean b, Operation<ItemEntity> o) { Numeros.creatifJette(j, s); return o.call(j, s, b); }
}
