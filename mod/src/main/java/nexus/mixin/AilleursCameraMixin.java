package nexus.mixin;

import net.minecraft.client.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import nexus.client.Ailleurs;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Là-bas, la caméra de Minecraft est à la même place par rapport à la porte, même si c'est dans un mur ou sous l'eau. */
@Mixin(Camera.class)
abstract class AilleursCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 v);
    @Inject(method = "setup", at = @At("RETURN")) private void nexus$place(BlockGetter l, Entity e, boolean d, boolean m, float f, CallbackInfo c) { if (Ailleurs.dedans() && !Ailleurs.imbrique() && (Object) this == Minecraft.getInstance().gameRenderer.getMainCamera()) setPosition(Ailleurs.oeilIci()); }
    @Inject(method = "getFluidInCamera", at = @At("HEAD"), cancellable = true) private void nexus$sec(CallbackInfoReturnable<FogType> c) { if (Ailleurs.dedans()) c.setReturnValue(FogType.NONE); }
}
