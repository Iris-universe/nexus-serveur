package nexus.mixin;
import java.util.*;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/** Un champ que ce jeu ne connaît pas est ignoré, au lieu de couper la partie. */
@Mixin(SynchedEntityData.class)
abstract class PionDonneesMixin {
    @Shadow @Final private SynchedEntityData.DataItem<?>[] itemsById;
    @ModifyVariable(method = "assignValues", at = @At("HEAD"), argsOnly = true)
    private List<SynchedEntityData.DataValue<?>> nexus$trier(List<SynchedEntityData.DataValue<?>> l) { if (!nexus.pions.Greffon.presents()) return l; return l.stream().filter(v -> v.id() >= 0 && v.id() < itemsById.length && itemsById[v.id()] != null && Objects.equals(v.serializer(), itemsById[v.id()].getAccessor().serializer())).toList(); }
}
