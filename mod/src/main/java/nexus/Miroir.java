package nexus;

import java.io.IOException;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/**
 * Voir un monde qui tourne sur une autre machine : il envoie les blocs autour de l'arrivée, on les recopie dans une dimension cachée
 * (personne n'y entre), et la fenêtre de la porte donne dessus. Rafraîchi toutes les 10 s ; seuls les blocs qui ont changé bougent.
 * On ne voit ni ses joueurs ni ses mobs, et une pièce posée d'univers n'y est pas : ce n'est qu'un décor.
 */
final class Miroir {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Demi-largeur, dessous, dessus, en blocs autour de l'arrivée. */
    static final int R = 28, BAS = 10, HAUT = 26, L = 2 * R + 1, H = BAS + HAUT + 1, Y = 40;
    /** Blocs changés par tour de jeu, places, et temps entre deux regards. */
    private static final int PAR_TOUR = 12_000, PLACES = 16, SOUVENT = 200;
    private static final Miroir[] PRIS = new Miroir[PLACES];

    final int place; private final Adresse vers; private ServerLevel monde; private Vec3 arrivee; private int[] blocs; private BlockState[] palette; private int ici = -1; private long demande = -SOUVENT; private boolean entier, ferme;
    private Miroir(int p, Adresse a) { place = p; vers = a; PRIS[p] = this; }
    static Miroir ouvrir(Adresse a) { for (int i = 0; i < PLACES; i++) if (PRIS[i] == null || PRIS[i].ferme && !PRIS[i].habite()) return new Miroir(i, a); return null; }
    /** Porte fermée : le décor reste tel quel tant que quelqu'un y marche encore, entre deux mondes. */
    void fermer() { ferme = true; if (PRIS[place] == this && !habite()) PRIS[place] = null; }
    private boolean habite() { if (monde != null) for (var j : monde.players()) if (Math.abs(j.getX() - place * 512) < 256) return true; return false; }
    static void vider() { Arrays.fill(PRIS, null); }
    static boolean cache(String dim) { return dim.startsWith("nexus:miroir"); }
    /** Le monde caché et l'endroit à montrer, quand la première copie est finie. */
    ServerLevel monde() { return entier ? monde : null; }
    Vec3 arrivee() { return arrivee; }
    private BlockPos coin() { return new BlockPos(place * 512 - R, Y - BAS, -R); }

    /** Un tour, tant que quelqu'un est près de la porte. */
    void tour(MinecraftServer s) {
        long t = s.getTickCount(); if (ici < 0 && t - demande >= (entier ? SOUVENT : 20)) { demande = t; Voisins.voir(vers, c -> { if (!ferme) recevoir(s, c); }); }
        if (ici < 0) return;
        BlockPos o = coin(); if (!pret(monde, new net.minecraft.world.level.ChunkPos(o.offset(R, 0, R)), (R >> 4) + 1)) return; var p = new BlockPos.MutableBlockPos(); int n = 0, change = 0;
        for (; ici < blocs.length && n < PAR_TOUR && change < 800; ici++, n++) { p.set(o.getX() + ici % L, o.getY() + ici / (L * L), o.getZ() + ici / L % L); BlockState b = palette[blocs[ici]]; if (monde.getBlockState(p) != b) { monde.setBlock(p, b, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS); change++; } }
        // un décor ne coule pas et ne tombe pas
        if (change > 0) { var z = new BoundingBox(o.getX() - 1, o.getY() - 1, o.getZ() - 1, o.getX() + L, o.getY() + H, o.getZ() + L); monde.getFluidTicks().clearArea(z); monde.getBlockTicks().clearArea(z); }
        if (ici >= blocs.length) { ici = -1; entier = true; }
    }
    private void recevoir(MinecraftServer s, CompoundTag t) {
        int[] b = t.getIntArray("blocs"); ListTag l = t.getList("palette", Tag.TAG_COMPOUND); if (b.length != L * L * H || l.isEmpty() || l.size() > 4096) { JOURNAL.warn("Vue illisible depuis {}", vers.univers()); return; } for (int x : b) if (x < 0 || x >= l.size()) return;
        String ciel = t.getString("ciel"); ServerLevel m = s.getLevel(ResourceKey.create(Registries.DIMENSION, Registre.id(ciel.equals("minecraft:the_end") ? "miroir_end" : ciel.equals("minecraft:the_nether") ? "miroir_nether" : "miroir"))); if (m == null) return;
        BlockState[] q = new BlockState[l.size()]; for (int i = 0; i < q.length; i++) { BlockState x = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), l.getCompound(i)); q[i] = x.hasBlockEntity() && !(x.getBlock() instanceof AnneauBlock || x.getBlock() instanceof AbstractChestBlock || x.getBlock() instanceof SignBlock || x.getBlock() instanceof BedBlock || x.getBlock() instanceof AbstractFurnaceBlock || x.getBlock() instanceof BarrelBlock) ? Blocks.AIR.defaultBlockState() : x; }
        if (m != monde) entier = false; monde = m; palette = q; blocs = b; BlockPos o = coin(); Rendus.miroir(Acces.nom(m) + "|" + place, t.getByteArray("rendu"), t.getInt("cx") - (o.getX() + R), t.getInt("cy") - Y, t.getInt("cz") - (o.getZ() + R)); arrivee = new Vec3(o.getX() + R + t.getDouble("dx"), Y + t.getDouble("dy"), o.getZ() + R + t.getDouble("dz")); ici = 0;
    }

    // --- chez l'autre : prendre la vue -----------------------------------------------------------------------------------
    private static boolean pret(ServerLevel l, net.minecraft.world.level.ChunkPos c, int r) {
        l.getChunkSource().addRegionTicket(net.minecraft.server.level.TicketType.PORTAL, c, r, c.getWorldPosition()); boolean ok = true;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) ok &= l.getChunkSource().getChunkNow(c.x + x, c.z + z) != null; return ok;
    }
    private record Prise(long quand, byte[] vue) {}
    private static final Map<String, Prise> PRISES = new HashMap<>();
    /** Appelée sur le fil du serveur. La même vue sert 5 s à tout le monde. */
    static byte[] prendre(ServerLevel l, Adresse a) throws IOException {
        String k = a.dimension() + "|" + BlockPos.containing(a.x(), a.y(), a.z()); long t = l.getServer().getTickCount(); PRISES.values().removeIf(p -> t - p.quand > 100 || t < p.quand); Prise la = PRISES.get(k); if (la != null) return la.vue; if (PRISES.size() > 16) return new byte[0];
        // jamais de terrain chargé d'un coup : on le demande, et la vue attend (l'autre redemande chaque seconde)
        if (!pret(l, new net.minecraft.world.level.ChunkPos(BlockPos.containing(a.x(), 0, a.z())), 0)) return new byte[0];
        Vec3 v = Porte.arrivee(l, a); BlockPos c = BlockPos.containing(v); if (!pret(l, new net.minecraft.world.level.ChunkPos(c), (R >> 4) + 1)) return new byte[0]; Map<BlockState, Integer> m = new LinkedHashMap<>(); m.put(Blocks.AIR.defaultBlockState(), 0); int[] b = new int[L * L * H]; var p = new BlockPos.MutableBlockPos();
        for (int z = 0; z < L; z += 1) for (int x = 0; x < L; x++) {
            var chunk = l.getChunkAt(p.set(c.getX() - R + x, 0, c.getZ() - R + z));
            for (int y = 0; y < H; y++) { p.set(c.getX() - R + x, c.getY() - BAS + y, c.getZ() - R + z); if (l.isOutsideBuildHeight(p)) continue; BlockState e = chunk.getBlockState(p); if (!e.isAir()) b[(y * L + z) * L + x] = m.computeIfAbsent(e, q -> m.size()); }
        }
        CompoundTag o = new CompoundTag(); ListTag pal = new ListTag(); for (BlockState e : m.keySet()) pal.add(NbtUtils.writeBlockState(e)); o.put("palette", pal); o.putIntArray("blocs", b); o.putString("ciel", l.dimensionType().effectsLocation().toString()); o.putDouble("dx", v.x - c.getX()); o.putDouble("dy", v.y - c.getY()); o.putDouble("dz", v.z - c.getZ());
        o.putByteArray("rendu", Rendus.de(a.dimension())); o.putInt("cx", c.getX()); o.putInt("cy", c.getY()); o.putInt("cz", c.getZ()); byte[] r = Voisins.octets(o); PRISES.put(k, new Prise(t, r)); return r;
    }
}
