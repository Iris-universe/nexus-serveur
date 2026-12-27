package uni.mixin;
import java.util.Queue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.*;
/** Notre étape passe avant la liste des numéros. Une étape d'un mod dont tous les paquets sont tus se termine seule. */
@Mixin(ServerConfigurationPacketListenerImpl.class)
abstract class EntreeMixin {
    @Shadow @Final private Queue<ConfigurationTask> configurationTasks;
    @Shadow public abstract void finishCurrentTask(ConfigurationTask.Type t);
    @Inject(method = "runConfiguration", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/network/ConfigurationInitialization;configureEarlyTasks(Lnet/minecraft/network/protocol/configuration/ServerConfigurationPacketListener;Ljava/util/function/Consumer;)V", remap = false))
    private void uni$etape(CallbackInfo i) { var m = (ServerConfigurationPacketListenerImpl) (Object) this; if (!m.getConnection().isMemoryConnection() && m.hasChannel(Universel.Annonce.TYPE)) configurationTasks.add(new Entree.Tache(m)); }
    @Redirect(method = "startNextTask", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ConfigurationTask;start(Ljava/util/function/Consumer;)V"))
    private void uni$depart(ConfigurationTask t, java.util.function.Consumer<Packet<?>> envoi) {
        var c = ((ServerConfigurationPacketListenerImpl) (Object) this).getConnection(); int tus = Envois.tus.getOrDefault(c, 0), dits = Envois.dits.getOrDefault(c, 0); t.start(envoi);
        if (Universel.universels.contains(c) && !Universel.connu(net.minecraft.resources.ResourceLocation.parse(t.type().id())) && Envois.tus.getOrDefault(c, 0) > tus && Envois.dits.getOrDefault(c, 0) == dits) { Universel.LOG.info("étape {} passée : le joueur n'a pas ce mod", t.type().id()); finishCurrentTask(t.type()); }
    }
}
