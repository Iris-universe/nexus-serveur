package nexus.mixin.ip;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import nexus.pions.Regles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.chunk_loading.ChunkVisibility;
import qouteall.imm_ptl.core.portal.Portal;

/** Immersive Portals charge moins de terrain en face quand on s'éloigne du plan. Entre deux mondes qui se rencontrent, l'autre sol est toujours au-dessus de la tête : même distance que le nôtre, sinon il s'arrête net dans le ciel. */
@Mixin(value = ChunkVisibility.class, remap = false)
abstract class LointainMixin {
    @WrapOperation(method = "getGeneralDirectPortalLoader", at = @At(value = "INVOKE", target = "Ljava/lang/Math;floorDiv(II)I"))
    private static int nexus$aussiLoin(int d, int s, Operation<Integer> o, @Local(argsOnly = true) Portal p) { return p.getIsGlobal() && Regles.de(p.level()).rencontre(p.level().dimension().location().toString()) != null ? 0 : o.call(d, s); }
}
