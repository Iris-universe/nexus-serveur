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
 * On ne voit ni ses joueurs ni ses mobs, et une pièce posée d'univers n'y est pas : ce n'est qu'un décor. On l'entend (Bruits), et ses portes ouvertes y sont, avec ce qu'elles montrent.
 */
final class Miroir {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Demi-largeur, dessous, dessus, en blocs autour de l'arrivée. */
    static final int R = 28, BAS = 10, HAUT = 26, L = 2 * R + 1, H = BAS + HAUT + 1, Y = 40;
    /** Blocs changés par tour de jeu, places, et temps entre deux regards. */
    private static final int PAR_TOUR = 12_000, PLACES = 16, SOUVENT = 200, LENT = 600;
    private static final Miroir[] PRIS = new Miroir[PLACES];

    final int place; private final Adresse vers; private ServerLevel monde; private Vec3 arrivee; private int[] blocs; private BlockState[] palette; private int ici = -1; private long demande = -SOUVENT; private boolean entier, ferme; /** Ce que ce serveur ne connaît pas dans ce décor, et qui le sait déjà. */ private byte[] calque = {}; private final Map<UUID, byte[]> dit = new HashMap<>();
    /** La porte de là-bas dont on veut la vue, au lieu de la sienne. */ private final UUID par; /** Elle ramène chez nous : pas de copie, le vrai endroit. */ private Adresse chez;
    private final Bruits.Oreille oreille; private final Map<UUID, Porte> portes = new HashMap<>(); private ListTag dites = new ListTag();
    private Miroir(int p, Adresse a, UUID u) { place = p; vers = a; par = u; oreille = u == null ? new Bruits.Oreille(a) : null; PRIS[p] = this; }
    static int placeDe(Vec3 v) { return (int) Math.round(v.x / 512); }
    Adresse chez() { return chez; }
    static Miroir ouvrir(Adresse a, UUID par) {
        if (Arrays.stream(PRIS).allMatch(m -> m != null && !(m.ferme && !m.habite()))) for (Miroir m : PRIS) if (m.dort && !m.habite()) { m.fermer(); break; }
        for (int i = 0; i < PLACES; i++) if (PRIS[i] == null || PRIS[i].ferme && !PRIS[i].habite()) return new Miroir(i, a, par); return null; }
    /** Porte fermée : le décor reste tel quel tant que quelqu'un y marche encore, entre deux mondes. */
    void fermer() { ferme = true; portes.values().forEach(Porte::discard); portes.clear(); if (oreille != null && arrivee != null) oreille.taire(monde, arrivee); if (PRIS[place] == this && !habite()) PRIS[place] = null; }
    /** Personne ne regarde plus : le décor reste prêt un moment, sans rien demander ; sa place est à prendre. */ boolean dort; boolean ferme() { return ferme; }
    boolean habite() { if (monde != null) for (var j : monde.players()) if (Math.abs(j.getX() - place * 512) < 256) return true; return false; }
    static void vider() { Arrays.fill(PRIS, null); }
    static boolean cache(String dim) { return dim.startsWith("nexus:miroir"); }
    /** Le monde caché et l'endroit à montrer, quand la première copie est finie. */
    ServerLevel monde() { return entier ? monde : null; }
    Vec3 arrivee() { return arrivee; }
    private BlockPos coin() { return new BlockPos(place * 512 - R, Y - BAS, -R); }

    /** Un tour, tant que quelqu'un est près de la porte. */
    void tour(MinecraftServer s) {
        long t = s.getTickCount(); if (ici < 0 && t - demande >= (par != null ? entier || chez != null ? LENT : 60 : entier ? SOUVENT : 20)) { demande = t; Voisins.voir(vers, par, c -> { if (!ferme) recevoir(s, c); }); }
        if (ici < 0) return;
        BlockPos o = coin(); if (!pret(monde, new net.minecraft.world.level.ChunkPos(o.offset(R, 0, R)), (R >> 4) + 1)) return; var p = new BlockPos.MutableBlockPos(); int n = 0, change = 0;
        for (; ici < blocs.length && n < PAR_TOUR && change < 800; ici++, n++) { p.set(o.getX() + ici % L, o.getY() + ici / (L * L), o.getZ() + ici / L % L); BlockState b = palette[blocs[ici]]; if (monde.getBlockState(p) != b) { monde.setBlock(p, b, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS); change++; } }
        // un décor ne coule pas et ne tombe pas
        if (change > 0) { var z = new BoundingBox(o.getX() - 1, o.getY() - 1, o.getZ() - 1, o.getX() + L, o.getY() + H, o.getZ() + L); monde.getFluidTicks().clearArea(z); monde.getBlockTicks().clearArea(z); }
        if (ici >= blocs.length) { ici = -1; entier = true; poser(); }
    }
    /** Rejoue ce qu'on entend là-bas, pour ceux qui sont tout près de la porte ou déjà dans le décor. */
    void ecouter(List<net.minecraft.server.level.ServerPlayer> pres) { if (oreille == null || !entier || ferme) return; List<net.minecraft.server.level.ServerPlayer> l = new ArrayList<>(pres); for (var j : monde.players()) if (Math.abs(j.getX() - place * 512) < 256) l.add(j); oreille.tour(monde, arrivee, l); }
    /** Ses portes ouvertes, à leur place dans le décor : des images de portes, elles ne font passer personne. */
    private void poser() {
        Set<UUID> la = new HashSet<>(); for (Tag q : dites) { CompoundTag c = (CompoundTag) q; if (la.size() >= Porte.DEDANS || !c.hasUUID("id")) break; UUID u = c.getUUID("id"); double x = c.getDouble("x"), y = c.getDouble("y"), z = c.getDouble("z"); if (!(Math.abs(x) < R && Math.abs(z) < R && y > -BAS && y < HAUT) || !la.add(u)) continue;
            Vec3 v = arrivee.add(x, y, z); Porte p = portes.get(u); if (p != null && !p.isRemoved() && p.position().distanceToSqr(v) < 1e-4) continue; if (p != null) p.discard(); p = Porte.decor(monde, v, c, vers, u); if (p != null) portes.put(u, p); }
        portes.entrySet().removeIf(e -> { if (la.contains(e.getKey())) return false; e.getValue().discard(); return true; });
    }
    /** Ceux qui sont près de la porte apprennent quels vrais blocs sont dans le décor : leur jeu les a peut-être. */
    void montrer(List<net.minecraft.server.level.ServerPlayer> l) { if (blocs == null) return; dit.keySet().removeIf(u -> l.stream().noneMatch(j -> j.getUUID().equals(u))); for (var j : l) if (dit.get(j.getUUID()) != calque) { nexus.pions.Decalque.envoyer(j, place, calque); dit.put(j.getUUID(), calque); } }
    private void recevoir(MinecraftServer s, CompoundTag t) {
        if (par != null && t.contains("chez")) { Adresse a = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("chez")).result().orElse(null); ServerLevel w = a != null && a.bonne() && !cache(a.dimension()) ? s.getLevel(a.cle()) : null; /* il ne choisit pas l'endroit : il y a là une vraie porte vers chez lui */ chez = w != null && w.hasChunkAt(BlockPos.containing(a.x(), 0, a.z())) && Porte.pres(w, new Adresse("", a.dimension(), a.x(), Porte.arrivee(w, a).y, a.z(), ""), vers.univers()) ? a : null; return; }
        chez = null; dites = par == null ? t.getList("portes", Tag.TAG_COMPOUND) : new ListTag();
        int[] b = t.getIntArray("blocs"); ListTag l = t.getList("palette", Tag.TAG_COMPOUND); if (b.length != L * L * H || l.isEmpty() || l.size() > 4096) { JOURNAL.warn("Vue illisible depuis {}", vers.univers()); return; } for (int x : b) if (x < 0 || x >= l.size()) return;
        String ciel = t.getString("ciel"); ServerLevel m = s.getLevel(ResourceKey.create(Registries.DIMENSION, Registre.id(ciel.equals("minecraft:the_end") ? "miroir_end" : ciel.equals("minecraft:the_nether") ? "miroir_nether" : "miroir"))); if (m == null) return;
        BlockState[] q = new BlockState[l.size()]; BitSet quels = new BitSet(); for (int i = 0; i < q.length; i++) { CompoundTag c = l.getCompound(i); if (c.contains("nu") && nexus.pions.Decalque.inconnu(c)) { quels.set(i); c = c.getCompound("nu"); } BlockState x = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), c); q[i] = x.hasBlockEntity() && !(x.getBlock() instanceof AnneauBlock || x.getBlock() instanceof AbstractChestBlock || x.getBlock() instanceof SignBlock || x.getBlock() instanceof BedBlock || x.getBlock() instanceof AbstractFurnaceBlock || x.getBlock() instanceof BarrelBlock) ? Blocks.AIR.defaultBlockState() : x; }
        if (m != monde) entier = false; monde = m; palette = q; blocs = b; BlockPos o = coin(); byte[] n = nexus.pions.Decalque.ecrire(Acces.nom(m), o, L, H, b, l, quels, t); if (!Arrays.equals(n, calque)) calque = n; Rendus.miroir(Acces.nom(m) + "|" + place, t.getByteArray("rendu"), t.getInt("cx") - (o.getX() + R), t.getInt("cy") - Y, t.getInt("cz") - (o.getZ() + R)); arrivee = new Vec3(o.getX() + R + t.getDouble("dx"), Y + t.getDouble("dy"), o.getZ() + R + t.getDouble("dz")); ici = 0;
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
        CompoundTag o = new CompoundTag(); ListTag pal = new ListTag(); for (BlockState e : m.keySet()) { CompoundTag q = NbtUtils.writeBlockState(e), nu = nexus.pions.Decalque.nu(e); if (nu != null) q.put("nu", nu); pal.add(q); } o.put("palette", pal); o.putIntArray("blocs", b); o.putString("ciel", l.dimensionType().effectsLocation().toString()); o.putDouble("dx", v.x - c.getX()); o.putDouble("dy", v.y - c.getY()); o.putDouble("dz", v.z - c.getZ());
        nexus.pions.Decalque.teintes(l, new BlockPos(c.getX() - R, c.getY(), c.getZ() - R), L, o); o.putByteArray("rendu", Rendus.de(a.dimension())); o.putInt("cx", c.getX()); o.putInt("cy", c.getY()); o.putInt("cz", c.getZ()); o.put("portes", portes(l, v)); byte[] r = Voisins.octets(o); PRISES.put(k, new Prise(t, r)); return r;
    }
    /** Les portes ouvertes qu'on voit d'ici, sauf celle par où l'on regarde : où, leur taille, leur nom. Pas où elles mènent. */
    private static ListTag portes(ServerLevel l, Vec3 v) {
        ListTag r = new ListTag(); for (Porte p : Porte.vues(l, v, null, Porte.DEDANS)) { CompoundTag c = new CompoundTag(); c.putUUID("id", p.getUUID()); c.putDouble("x", p.getX() - v.x); c.putDouble("y", p.getY() - v.y); c.putDouble("z", p.getZ() - v.z); c.putFloat("yaw", p.getYRot()); c.putInt("w", p.largeur()); c.putInt("h", p.hauteur()); c.putBoolean("tab", p.sorte().equals(Acces.TABLETTE)); c.putString("nom", p.destination()); c.putBoolean("scene", !p.scene().isEmpty()); r.add(c); } return r;
    }
}
