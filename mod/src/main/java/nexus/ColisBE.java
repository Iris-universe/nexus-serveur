package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class ColisBE extends BlockEntity {
    UUID a;
    final Map<String, Integer> contenu = new LinkedHashMap<>();
    public ColisBE(BlockPos p, BlockState s) { super(Registre.COLIS_BE.get(), p, s); }
    public void remplir(UUID a, Map<String, Integer> c) { this.a = a; contenu.clear(); contenu.putAll(c); setChanged(); }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r); if (a != null) t.putUUID("a", a);
        CompoundTag c = new CompoundTag(); contenu.forEach(c::putInt); t.put("contenu", c);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r); a = t.hasUUID("a") ? t.getUUID("a") : null; contenu.clear();
        CompoundTag c = t.getCompound("contenu"); for (String k : c.getAllKeys()) if (Catalogue.PIECES.containsKey(k) || k.indexOf(':') > 0 || net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(Registre.id(k))) contenu.put(k, c.getInt(k));
    }
}
