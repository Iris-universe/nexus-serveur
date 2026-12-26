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
import net.minecraft.core.Registry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagNetworkSerialization;

@Mixin(ClientboundUpdateTagsPacket.class)
abstract class PionEtiquettesMixin {
    @Shadow @Final @Mutable private Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> tags;
    @Inject(method = "<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("TAIL")) private void nexus$traduire(FriendlyByteBuf b, CallbackInfo i) { Table t = Table.COURANTE.get(); if (t != null) tags = t.etiquettes(tags); }
}
