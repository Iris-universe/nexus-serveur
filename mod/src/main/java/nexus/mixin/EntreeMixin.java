package nexus.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les autres mods apprennent qu'on est entré au moment de l'échange, après la sortie de l'autre monde : jamais les deux à la fois. */
@Mixin(value = ClientHooks.class, remap = false)
abstract class EntreeMixin {
    @Inject(method = "firePlayerLogin", at = @At("HEAD"), cancellable = true)
    private static void nexus$plusTard(MultiPlayerGameMode m, LocalPlayer j, Connection c, CallbackInfo i) { if (nexus.client.Bascule.prepare()) i.cancel(); }
}
