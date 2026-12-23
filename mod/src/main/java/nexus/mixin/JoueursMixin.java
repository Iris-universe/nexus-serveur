package nexus.mixin;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Le sac s'écrit avec le joueur ; celui qui arrive par une porte naît tout de suite au bon endroit, dans la bonne dimension (Passager.situer). */
@Mixin(PlayerList.class)
abstract class JoueursMixin {
    @Inject(method = "load", at = @At("RETURN"), cancellable = true)
    private void nexus$situer(ServerPlayer j, CallbackInfoReturnable<Optional<CompoundTag>> r) { r.setReturnValue(nexus.Seuil.situer((PlayerList) (Object) this, j, r.getReturnValue())); }
    @Inject(method = "save", at = @At("HEAD"))
    private void nexus$sac(ServerPlayer j, CallbackInfo c) { nexus.Seuil.avantSauver(j); }
}
