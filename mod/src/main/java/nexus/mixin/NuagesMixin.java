package nexus.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import nexus.client.Rendu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** La teinte des nuages suit le ciel de l'univers (client/Voute), que Sodium les dessine ou non. */
@Mixin(ClientLevel.class)
public abstract class NuagesMixin {
    @ModifyReturnValue(method = "getCloudColor", at = @At("RETURN")) private Vec3 nexus$teinte(Vec3 c, float p) { return Rendu.nuage((ClientLevel) (Object) this, p, c); }
}
