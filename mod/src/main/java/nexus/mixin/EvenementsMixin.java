package nexus.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import nexus.Bruits;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Un bloc cassé s'entend aussi par une porte vers une autre machine. */
@Mixin(ServerLevel.class)
abstract class EvenementsMixin {
    @Inject(method = "levelEvent", at = @At("HEAD")) private void nexus$casse(Player j, int quoi, BlockPos p, int etat, CallbackInfo c) { if (quoi == 2001) Bruits.casse((ServerLevel) (Object) this, p, etat); }
}
