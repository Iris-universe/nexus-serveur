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
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.EntityType;

/** Un bloc qui tombe dit lequel il est par un numéro nu. */
@Mixin(ClientboundAddEntityPacket.class)
abstract class PionChuteMixin {
    @Shadow @Final private EntityType<?> type; @Shadow @Final @Mutable private int data;
    @Inject(method = "<init>(Lnet/minecraft/network/RegistryFriendlyByteBuf;)V", at = @At("TAIL")) private void nexus$bloc(RegistryFriendlyByteBuf b, CallbackInfo i) { Table t = Table.COURANTE.get(); if (t != null && type == EntityType.FALLING_BLOCK) data = t.etatIci(data); }
}
