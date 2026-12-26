package nexus.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Liste blanche : un voyageur annoncé par la porte d'un autre univers entre si l'hôte l'a permis (/nexus multivers visiteurs true). Les bannis restent dehors. */
@Mixin(PlayerList.class)
abstract class VisiteursMixin {
    @WrapOperation(method = "canPlayerLogin", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;isWhiteListed(Lcom/mojang/authlib/GameProfile;)Z"))
    private boolean nexus$visiteur(PlayerList l, GameProfile p, Operation<Boolean> o) { return o.call(l, p) || nexus.Voisins.attendu(p.getId()); }
}
