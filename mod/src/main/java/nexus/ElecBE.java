package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Ce que le jeu dessine : les câbles de cette machine. La vérité est dans Courant ; rien n'est sauvegardé ici. */
public class ElecBE extends BlockEntity {
    public record Lien(BlockPos pos, int n, Courant.Genre genre) {}
    public List<Lien> liens = List.of();
    public ElecBE(BlockPos p, BlockState s) { super(Registre.ELEC_BE.get(), p, s); }
    public Courant.Genre genre() { return ((ElecBlock) getBlockState().getBlock()).genre; }
    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel l) { Courant c = Courant.de(l); c.poser(worldPosition, genre()); c.revoir(worldPosition); if (genre() == Courant.Genre.PORTAIL) l.getServer().execute(() -> { if (!isRemoved()) Portail.reveiller(l, worldPosition); }); if (genre() == Courant.Genre.POTEAU) l.getServer().execute(() -> { if (!isRemoved()) PoteauHaut.poser(l, worldPosition); }); } }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag(); t.putLongArray("c", liens.stream().mapToLong(x -> x.pos.asLong()).toArray()); t.putIntArray("g", liens.stream().mapToInt(x -> x.genre.ordinal()).toArray()); t.putIntArray("n", liens.stream().mapToInt(Lien::n).toArray()); return t;
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r); long[] c = t.getLongArray("c"); int[] g = t.getIntArray("g"), n = t.getIntArray("n"); List<Lien> l = new ArrayList<>();
        for (int i = 0; i < Math.min(c.length, g.length); i++) l.add(new Lien(BlockPos.of(c[i]), i < n.length ? n[i] : 0, Courant.Genre.de(g[i]))); liens = l;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
