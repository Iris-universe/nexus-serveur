package nexus.mixin;
import net.neoforged.neoforge.network.configuration.CheckFeatureFlags;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.payload.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value = CheckFeatureFlags.class, remap = false)
abstract class PionDrapeauxMixin { @Inject(method = "handleClientboundPayload", at = @At("HEAD"), cancellable = true) private static void nexus$oui(FeatureFlagDataPayload p, IPayloadContext c, CallbackInfo i) { if (nexus.pions.Table.lot(c.connection()) != null) { c.reply(FeatureFlagAcknowledgePayload.INSTANCE); i.cancel(); } } }
