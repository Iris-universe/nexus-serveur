package nexus.mixin;

import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.*;
import nexus.pions.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/** Le jeu d'un visiteur a cru qu'un clic sur un bloc d'ici servait à quelque chose. Si ce n'est pas le cas, l'objet en main sert quand même (pions/Gestes.cru). */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class PionGesteMixin {
    @WrapOperation(method = "handleUseItemOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult nexus$suite(ServerPlayerGameMode g, ServerPlayer j, Level l, ItemStack s, InteractionHand m, BlockHitResult h, Operation<InteractionResult> o) { var b = l.getBlockState(h.getBlockPos()).getBlock(); boolean cru = Gestes.cru(j, b, s, m); var r = o.call(g, j, l, s, m, h); return cru && r == InteractionResult.PASS && !s.isEmpty() ? g.useItem(j, l, s, m) : r; }
}
