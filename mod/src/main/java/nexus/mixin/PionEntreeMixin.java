package nexus.mixin;

import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.*;
import nexus.pions.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import java.util.Queue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.*;

/** Notre étape passe avant la liste des numéros. Une étape d'un mod dont tous les paquets sont tus se termine seule. */
@Mixin(ServerConfigurationPacketListenerImpl.class)
abstract class PionEntreeMixin {
    @Shadow @Final private Queue<ConfigurationTask> configurationTasks;
    @Shadow public abstract void finishCurrentTask(ConfigurationTask.Type t);
    @Inject(method = "runConfiguration", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/network/ConfigurationInitialization;configureEarlyTasks(Lnet/minecraft/network/protocol/configuration/ServerConfigurationPacketListener;Ljava/util/function/Consumer;)V", remap = false))
    private void nexus$etape(CallbackInfo i) { var t = Accueil.etape((ServerConfigurationPacketListenerImpl) (Object) this); if (t != null) configurationTasks.add(t); }
    @WrapOperation(method = "startNextTask", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ConfigurationTask;start(Ljava/util/function/Consumer;)V"))
    private void nexus$depart(ConfigurationTask t, java.util.function.Consumer<Packet<?>> envoi, Operation<Void> o) {
        var c = ((ServerConfigurationPacketListenerImpl) (Object) this).getConnection(); int tus = Envois.tus.getOrDefault(c, 0), dits = Envois.dits.getOrDefault(c, 0); o.call(t, envoi);
        if (Etranger.sans(c) && !Etranger.connu(net.minecraft.resources.ResourceLocation.parse(t.type().id())) && Envois.tus.getOrDefault(c, 0) > tus && Envois.dits.getOrDefault(c, 0) == dits) finishCurrentTask(t.type());
    }
}
