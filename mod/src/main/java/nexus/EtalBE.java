package nexus;

import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** L'étal d'un joueur : un seul article, son prix, son stock. Il vend même quand son propriétaire n'est pas là. */
public class EtalBE extends BlockEntity {
    public static final int STOCK_MAX = 576;
    UUID a; String nomA = ""; ItemStack article = ItemStack.EMPTY; int stock; long prix = 10;
    public EtalBE(BlockPos p, BlockState s) { super(Registre.ETAL_BE.get(), p, s); }
    public ItemStack article() { return article; }
    public int stock() { return stock; }
    void change() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2); }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r); if (a != null) t.putUUID("a", a); t.putString("nom", nomA); t.putInt("stock", stock); t.putLong("prix", prix);
        if (!article.isEmpty()) t.put("article", article.save(r));
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r); a = t.hasUUID("a") ? t.getUUID("a") : null; nomA = t.getString("nom"); stock = t.getInt("stock"); prix = t.getLong("prix");
        article = t.contains("article") ? ItemStack.parseOptional(r, t.getCompound("article")) : ItemStack.EMPTY;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveCustomOnly(r); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
