package nexus.mixin;

import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.LightLayer;
import nexus.monde.Monde;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Un bloc ou sa lumière a changé : ceux qui visitent ce monde sans Minecraft le voient aussi. */
@Mixin(ServerChunkCache.class)
abstract class VisitesMixin {
    @Shadow @Final ServerLevel level;
    @Inject(method = "blockChanged", at = @At("HEAD")) private void nexus$bloc(BlockPos p, CallbackInfo c) { Monde.change(level, p); }
    @Inject(method = "onLightUpdate", at = @At("HEAD")) private void nexus$lumiere(LightLayer t, SectionPos s, CallbackInfo c) { Monde.lumiere(level, s); }
}
