package nexus.mixin;

import java.util.concurrent.CompletableFuture;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.sounds.*;
import nexus.client.Oreille;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** La musique se mesure en passant (client/Oreille). */
@Mixin(SoundBufferLibrary.class)
abstract class MorceauxMixin { @ModifyReturnValue(method = "getStream", at = @At("RETURN")) private CompletableFuture<AudioStream> nexus$suivre(CompletableFuture<AudioStream> a) { return a.thenApply(Oreille::suivre); } }
