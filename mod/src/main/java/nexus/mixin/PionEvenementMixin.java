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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;

/** « Tel bloc vient de casser » : un numéro nu, traduit à la lecture. */
@Mixin(ClientboundLevelEventPacket.class)
abstract class PionEvenementMixin {
    @Shadow @Final private int type; @Shadow @Final @Mutable private int data;
    @Inject(method = "<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("TAIL")) private void nexus$bloc(FriendlyByteBuf b, CallbackInfo i) { Table t = Table.COURANTE.get(); if (t != null && type == 2001) data = t.etatIci(data); }
}
