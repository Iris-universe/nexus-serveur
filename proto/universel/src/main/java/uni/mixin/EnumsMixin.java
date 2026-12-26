package uni.mixin;
import net.neoforged.neoforge.network.configuration.CheckExtensibleEnums;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.payload.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value = CheckExtensibleEnums.class, remap = false)
abstract class EnumsMixin { @Inject(method = "handleClientboundPayload", at = @At("HEAD"), cancellable = true) private static void uni$oui(ExtensibleEnumDataPayload p, IPayloadContext c, CallbackInfo i) { if (uni.Universel.pions) { c.reply(ExtensibleEnumAcknowledgePayload.INSTANCE); i.cancel(); } } }
