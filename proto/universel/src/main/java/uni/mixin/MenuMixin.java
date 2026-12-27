package uni.mixin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uni.Universel;
@Mixin(ServerPlayer.class)
abstract class MenuMixin {
    @Inject(method = "initMenu", at = @At("HEAD"))
    private void uni$cases(AbstractContainerMenu m, CallbackInfo i) {
        var p = (ServerPlayer) (Object) this; if (p.connection == null || !Universel.universels.contains(p.connection.getConnection())) return; net.minecraft.world.inventory.MenuType<?> t; try { t = m.getType(); } catch (UnsupportedOperationException e) { return; }
        var k = net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(t); if (k == null || Universel.connu(k)) return; int n = m.slots.size(); var x = new short[n]; var y = new short[n]; for (int j = 0; j < n; j++) { x[j] = (short) m.slots.get(j).x; y[j] = (short) m.slots.get(j).y; }
        p.connection.send(new Universel.Cases(m.containerId, x, y));
    }
}
