package uni.mixin;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.synchronization.*;
import net.minecraft.core.registries.BuiltInRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
@Mixin(targets = "net.minecraft.network.protocol.game.ClientboundCommandsPacket$ArgumentNodeStub")
abstract class CommandesMixin {
    @ModifyVariable(method = "serializeCap(Lnet/minecraft/network/FriendlyByteBuf;Lnet/minecraft/commands/synchronization/ArgumentTypeInfo$Template;)V", at = @At("HEAD"), argsOnly = true)
    private static ArgumentTypeInfo.Template<?> uni$mot(ArgumentTypeInfo.Template<?> t) { var k = BuiltInRegistries.COMMAND_ARGUMENT_TYPE.getKey(t.type()); return k == null || uni.Universel.connu(k) ? t : ArgumentTypeInfos.unpack(StringArgumentType.word()); }
}
