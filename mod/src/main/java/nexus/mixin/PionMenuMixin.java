package nexus.mixin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import nexus.pions.Etranger;
@Mixin(ServerPlayer.class)
abstract class PionMenuMixin {
    @Inject(method = "initMenu", at = @At("HEAD"))
    private void nexus$cases(AbstractContainerMenu m, CallbackInfo i) {
        var p = (ServerPlayer) (Object) this; if (p.connection == null || !Etranger.sans(p.connection.getConnection())) return; net.minecraft.world.inventory.MenuType<?> t; try { t = m.getType(); } catch (UnsupportedOperationException e) { return; }
        var k = net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(t); if (k == null || Etranger.connu(k)) return; int n = m.slots.size(); var x = new short[n]; var y = new short[n]; for (int j = 0; j < n; j++) { x[j] = (short) m.slots.get(j).x; y[j] = (short) m.slots.get(j).y; }
        p.connection.send(new Etranger.Cases(m.containerId, x, y));
    }
}
