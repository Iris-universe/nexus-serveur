package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import nexus.client.Escale;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Relier un monde Bedrock n'est pas « se connecter » pour les autres mods : ils sont toujours dans la partie d'à côté. */
@Mixin(value = net.neoforged.neoforge.client.ClientHooks.class, remap = false)
abstract class EscaleEntreeMixin {
    @Inject(method = "firePlayerLogin", at = @At("HEAD"), cancellable = true) private static void nexus$entree(net.minecraft.client.multiplayer.MultiPlayerGameMode m, net.minecraft.client.player.LocalPlayer j, Connection l, CallbackInfo c) { if (Escale.est(l)) c.cancel(); }
}
