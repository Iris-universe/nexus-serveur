package nexus.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import nexus.client.aisance.Aisance;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Un bloc animé ne l'est que d'assez près pour ce PC. */
@Mixin(BlockEntityRenderDispatcher.class)
abstract class MachinesMixin {
    @Shadow public Camera camera;
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void nexus$pres(BlockEntity b, float t, PoseStack p, MultiBufferSource s, CallbackInfo c) { if (camera != null && b.hasLevel() && !Aisance.machine(b.getBlockPos().getCenter(), camera.getPosition())) c.cancel(); }
}
