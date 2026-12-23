package nexus;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Remettre une boule de terrain comme à l'origine : l'action `remise` d'une pièce posée. On règle le rayon, la bulle montre ce qui partirait, un compte à rebours s'annule,
 * puis une onde remet le terrain né de la graine (Terrain) ; tout ce qui n'en fait pas partie part ailleurs, tel quel (Deplacement). Une seule à la fois.
 */
final class Remise {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    static final int RAYON_MAX = 48, MONTRES = 12000; private static final int MS = 8, PATIENCE = 6000;
    /** 0 fini, 1 calcul, 2 prêt, 3 compte à rebours, 4 l'onde passe. */
    static final int FINI = 0, CALCUL = 1, PRET = 2, COMPTE = 3, ONDE = 4;
    record Regle(String vers, int max, int depart, int secondes, boolean tous, int zones, int blocs) {
        static Regle lire(JsonObject o) { int m = (int) Math.clamp(Univers.nombre(o, "max", 32, RAYON_MAX), 2, RAYON_MAX); return new Regle(Univers.texte(o, "vers", ""), m, (int) Math.clamp(Univers.nombre(o, "rayon", 8, m), 2, m), (int) Math.clamp(Univers.nombre(o, "secondes", 10, 60), 0, 60), Univers.texte(o, "droit", "admin").equals("tous"), (int) Math.abs(Univers.nombre(o, "zones", 64, 1000)), (int) Math.abs(Univers.nombre(o, "blocs", 400_000, 5_000_000))); }
    }
    private static Remise active;
    private static final Map<UUID, Integer> VUE = new HashMap<>(); private static int version;

    private final ServerLevel l, la; private final BlockPos centre; private final Regle regle; private final UUID qui; private final String par; private final String piece; private int rayon, etat = CALCUL, attend, age; private long fin; private Terrain terrain; private String mot = ""; private boolean auto;
    // le calcul en cours : colonne par colonne
    private int cx, cz; private List<Deplacement.Trait> traits = new ArrayList<>(); private int partent, reviennent, coffres; private int[] montres = {}; private BoundingBox sortent; private Map<Long, Integer> bas = new HashMap<>(); private Integer essai; private BlockPos d; private Deplacement parti;

    private Remise(ServerLevel l, ServerLevel la, BlockPos c, Regle r, int rayon, ServerPlayer j, String piece) throws IOException { this.l = l; this.la = la; centre = c; regle = r; this.rayon = rayon; qui = j == null ? null : j.getUUID(); par = Envoi.nom(j); this.piece = piece; terrain = new Terrain(l); recalculer(); }

    // --- ouvrir --------------------------------------------------------------------------------------------------------
    static void ouvrir(ServerPlayer j, BlockPos p, String piece, JsonObject action) {
        Regle r = Regle.lire(action); if (!r.tous && !j.hasPermissions(2)) { dire(j, "Réservé aux admins de cet univers"); return; }
        if (active != null) { if (active.centre.equals(p) && active.l == j.level()) active.montrer(j); else dire(j, "Une remise à l'origine est déjà en cours"); return; }
        String non = commencer(j.serverLevel(), p, r, r.depart, j, piece); if (non != null) dire(j, non); else active.montrer(j);
    }
    /** Sans appareil ni attente, pour une commande. */
    static String directe(ServerLevel l, BlockPos p, int rayon, String vers, ServerPlayer j) { if (active != null) return "Une remise à l'origine est déjà en cours"; JsonObject o = new JsonObject(); o.addProperty("vers", vers); o.addProperty("max", RAYON_MAX); o.addProperty("secondes", 0); String non = commencer(l, p, Regle.lire(o), Math.clamp(rayon, 2, RAYON_MAX), j, null); if (non == null) active.auto = true; return non; }
    private static String commencer(ServerLevel l, BlockPos p, Regle r, int rayon, ServerPlayer j, String piece) {
        ServerLevel la = Envoi.monde(l.getServer(), r.vers); if (la == null) return "L'endroit où envoyer n'existe pas : « " + r.vers + " »"; if (la == l || Miroir.cache(Acces.nom(l))) return "Pas ici : c'est là que tout arrive"; if (Deplacement.occupe()) return "Un déplacement est en cours";
        String non = Porte.refus(l, Acces.TABLETTE, new Adresse("", r.vers, p.getX(), Adresse.SURFACE, p.getZ(), "")); if (non != null) return non;
        try { active = new Remise(l, la, p.immutable(), r, rayon, j, piece); active.dater(); return null; } catch (IOException | RuntimeException e) { JOURNAL.error("Terrain d'origine impossible", e); return "Le terrain d'origine ne se fabrique pas (voir le journal)"; }
    }
    private static void dire(ServerPlayer j, String s) { j.displayClientMessage(Component.literal(s).withColor(0xB7A6FF), true); }
    static String arreterTout() { if (active == null) return "Rien en cours"; if (active.etat == ONDE) return "Trop tard : l'onde passe. Ensuite : /nexus remise annuler"; active.finir("Arrêté"); return null; }
    static void vider() { if (active != null) { active.terrain.fermer(); active = null; } Terrain.vider(); VUE.clear(); }
    private void recalculer() { etat = CALCUL; traits = new ArrayList<>(); partent = reviennent = coffres = 0; montres = new int[0]; sortent = null; bas = new HashMap<>(); d = null; essai = null; cx = -rayon; cz = -rayon; terrain.demander(centre, rayon); }
    private void dater() { version++; age = 0; }
    private void finir(String s) { if (etat != FINI) { if (!s.isEmpty()) JOURNAL.info("Remise à l'origine en {} : {}", centre.toShortString(), s); terrain.fermer(); etat = FINI; mot = s; dater(); rafraichir(true); } active = null; }

    // --- le tour de jeu ------------------------------------------------------------------------------------------------
    static void tour(MinecraftServer s) { Terrain.tours(); if (active != null) try { active.avancer(); } catch (RuntimeException e) { JOURNAL.error("Remise à l'origine arrêtée", e); if (active != null) active.finir("Arrêté : une erreur, voir le journal"); } }
    private ServerPlayer joueur() { return qui == null ? null : l.getServer().getPlayerList().getPlayer(qui); }
    private void avancer() {
        age++; if (etat != ONDE && age % 20 == 0) {
            if (piece != null && !(l.getBlockEntity(centre) instanceof CadreBE b && b.a(piece))) { finir("L'appareil n'est plus là"); return; }
            if (qui != null) { ServerPlayer j = joueur(); if (j == null || etat != COMPTE && (j.level() != l || j.distanceToSqr(Vec3.atCenterOf(centre)) > 128 * 128)) { finir(""); return; } } if (etat == PRET && age > PATIENCE) { finir(""); return; }
        }
        Deplacement.charge(l, zone());
        if (etat == CALCUL) calculer(); else if (etat == COMPTE) compter();
        if (active == this) rafraichir(false);
    }
    private BoundingBox zone() { return new BoundingBox(centre).inflatedBy(rayon + 1); }
    private void calculer() {
        terrain.tour(MS); if (terrain.pct() < 100) return; if (terrain.rate()) { finir("Le terrain d'origine ne se fabrique pas ici"); return; } if (!Deplacement.charge(l, zone())) return;
        if (cx <= rayon) { long t = System.nanoTime() + MS * 1_000_000L; while (cx <= rayon && System.nanoTime() < t) { colonne(cx, cz); if (++cz > rayon) { cz = -rayon; cx++; } } if (cx > rayon) completer(); return; }
        if (d == null && !placer()) return;
        etat = PRET; dater(); if (auto) lancer();
    }

    // --- comparer ------------------------------------------------------------------------------------------------------
    private static final Set<Block> POUSSE = Set.of(Blocks.SNOW, Blocks.ICE, Blocks.FIRE, Blocks.VINE, Blocks.KELP, Blocks.KELP_PLANT, Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT, Blocks.GLOW_LICHEN, Blocks.BUBBLE_COLUMN, Blocks.POINTED_DRIPSTONE);
    private static boolean herbe(BlockState s) { return s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK); }
    /** La roche que le monde fait lui-même : un filon d'un ancien mod, un minerai au bord d'un morceau. Pierre pour pierre, ce n'est pas une construction. */
    private static boolean roche(BlockState s) { return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(Blocks.CALCITE) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES); }
    /** 0 : on n'y touche pas · 1 : l'origine revient, rien à envoyer · 2 : ce qui est là part, l'origine revient. Ce que le monde fait tout seul (herbe, neige, algues, eau qui coule) n'est pas une construction. */
    static int juger(BlockState vrai, BlockState origine) {
        if (vrai == origine || vrai.is(origine.getBlock()) || vrai.isAir() && origine.isAir()) return 0; if (vrai.isAir()) return origine.is(Blocks.FIRE) || origine.is(Blocks.BUBBLE_COLUMN) ? 0 : 1;
        if (POUSSE.contains(vrai.getBlock()) && origine.canBeReplaced()) return 0; if (origine.is(Blocks.ICE) && vrai.is(Blocks.WATER) || vrai.getBlock() instanceof AmethystClusterBlock && origine.getBlock() instanceof AmethystClusterBlock) return 0;
        if (vrai.getBlock() instanceof LiquidBlock && !vrai.getFluidState().isSource()) return origine.isAir() ? 0 : 1; if (roche(vrai) && roche(origine)) return 0; return herbe(vrai) && herbe(origine) ? 1 : 2;
    }
    private void colonne(int dx, int dz) {
        int h2 = rayon * rayon + rayon - dx * dx - dz * dz; if (h2 < 0) return; int h = (int) Math.sqrt(h2); var p = new BlockPos.MutableBlockPos(centre.getX() + dx, 0, centre.getZ() + dz); LevelChunk c = l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4); if (c == null) { finir("Le terrain s'est déchargé"); return; }
        for (int y = Math.max(l.getMinBuildHeight(), centre.getY() - h); y <= Math.min(l.getMaxBuildHeight() - 1, centre.getY() + h); y++) { p.setY(y); if (piece != null && p.equals(centre)) continue; BlockState v = c.getBlockState(p), o = terrain.etat(p); int k = juger(v, o); if (k > 0 && !Envoi.protege(l, p, null)) ajouter(p.immutable(), k, v, o); }
    }
    private void ajouter(BlockPos p, int k, BlockState v, BlockState o) {
        traits.add(new Deplacement.Trait(p, k == 2 ? 1 : 0, o, o.hasBlockEntity() ? terrain.contenu(p) : null)); if (!o.isAir()) reviennent++; if (k != 2) return;
        partent++; if (l.getBlockEntity(p) instanceof net.minecraft.world.Container) coffres++; sortent = sortent == null ? new BoundingBox(p) : BoundingBox.encapsulatingBoxes(List.of(sortent, new BoundingBox(p))).orElseThrow(); bas.merge(BlockPos.asLong(p.getX(), 0, p.getZ()), p.getY(), Math::min);
    }
    /** Au bord de la bulle : l'autre moitié d'une porte, d'un lit ou d'un grand coffre part avec. Puis ce que la bulle montre : seulement ce qui se voit. */
    private void completer() {
        Set<BlockPos> la = new HashSet<>(), tous = new HashSet<>(); for (var t : traits) { tous.add(t.p()); if (t.sens() > 0) la.add(t.p()); }
        for (BlockPos p : List.copyOf(la)) { BlockPos q = Deplacement.moitie(l, p, l.getBlockState(p)); if (q != null && la.add(q)) { if (!tous.add(q)) traits.removeIf(t -> t.p().equals(q)); ajouter(q, 2, l.getBlockState(q), terrain.etat(q)); } }
        List<Integer> m = new ArrayList<>(); for (int k = 1; k >= 0; k--) for (var t : traits) { if (m.size() >= MONTRES) break; if ((t.sens() > 0 ? 1 : 0) != k || k == 0 && t.reste().isAir()) continue; boolean vu = false; for (Direction z : Direction.values()) if (k == 1 ? !la.contains(t.p().relative(z)) : !tous.contains(t.p().relative(z))) { vu = true; break; } if (vu) { BlockPos o = t.p().subtract(centre); m.add(o.getX() + 64 | o.getY() + 64 << 7 | o.getZ() + 64 << 14 | k << 21); } }
        montres = m.stream().mapToInt(i -> i).toArray();
    }
    private List<Entity> poses() { return l.getEntities((Entity) null, AABB.of(zone()), e -> e.isAlive() && e.distanceToSqr(Vec3.atCenterOf(centre)) <= (rayon + .5) * (rayon + .5) && (e instanceof HangingEntity && !(e instanceof LeashFenceKnotEntity) || e instanceof ArmorStand || e instanceof VehicleEntity || e instanceof Display || e instanceof ItemEntity || e instanceof CubionTuyau) && !Envoi.protege(l, e.blockPosition(), null)); }

    // --- une place là-bas ----------------------------------------------------------------------------------------------
    /** Le plus près possible des mêmes X et Z, sur un sol encore vierge, loin des autres zones. Posé sur le relief, jamais dedans : rien n'est écrasé. Un essai par tour. */
    private boolean placer() {
        if (sortent == null) { d = BlockPos.ZERO; for (Entity e : poses()) sortent = sortent == null ? new BoundingBox(e.blockPosition()) : BoundingBox.encapsulatingBoxes(List.of(sortent, new BoundingBox(e.blockPosition()))).orElseThrow(); if (sortent == null) return true; d = null; bas.put(BlockPos.asLong(sortent.minX(), 0, sortent.minZ()), sortent.minY()); }
        if (Deplacement.Places.zones(la) >= regle.zones || Deplacement.Places.blocs(la) + partent > regle.blocs) { finir("Il n'y a plus de place là-bas : " + Deplacement.Places.zones(la) + " zones gardées"); return false; }
        if (essai == null) essai = 0; int pas = Math.max(16, (Math.max(sortent.getXSpan(), sortent.getZSpan()) + 8 + 15) / 16 * 16);
        for (int k = 0; k < 400; k++) {
            int[] s = spirale(essai); BlockPos v = new BlockPos(s[0] * pas, 0, s[1] * pas); BoundingBox z = sortent.moved(v.getX(), 0, v.getZ()), sol = new BoundingBox(z.minX() - 2, la.getMinBuildHeight(), z.minZ() - 2, z.maxX() + 2, la.getMaxBuildHeight() - 1, z.maxZ() + 2);
            if (essai > 2000) { finir("Aucune place libre là-bas"); return false; } if (!Deplacement.Places.libre(la, sol)) { essai++; continue; } if (!Deplacement.charge(la, sol)) return false;
            essai++; if (!vierge(sol) && essai < 100) return false; int dy = Integer.MIN_VALUE; boolean vide = true; for (var e : bas.entrySet()) { int h = la.getHeight(Heightmap.Types.WORLD_SURFACE, BlockPos.getX(e.getKey()) + v.getX(), BlockPos.getZ(e.getKey()) + v.getZ()); if (h > la.getMinBuildHeight()) vide = false; dy = Math.max(dy, h - e.getValue()); } if (vide) dy = Math.max(la.getMinBuildHeight() + 1, la.getSeaLevel()) - sortent.minY();
            if (sortent.maxY() + dy >= la.getMaxBuildHeight() || sortent.minY() + dy < la.getMinBuildHeight()) return false; d = v.above(dy); if (libre(d)) return true; d = null; return false;
        }
        return false;
    }
    private boolean libre(BlockPos d) { for (var t : traits) if (t.sens() > 0 && !la.getBlockState(t.p().offset(d)).isAir()) return false; return true; }
    /** Le sol y est encore celui de la génération : personne n'y a rien bâti ni posé. */
    private boolean vierge(BoundingBox z) { var g = la.getChunkSource().getGenerator(); var r = la.getChunkSource().randomState(); for (int x = z.minX(); x <= z.maxX(); x += 4) for (int w = z.minZ(); w <= z.maxZ(); w += 4) if (la.getHeight(Heightmap.Types.WORLD_SURFACE, x, w) != g.getBaseHeight(x, w, Heightmap.Types.WORLD_SURFACE_WG, la, r)) return false; return true; }
    static int[] spirale(int n) { if (n == 0) return new int[]{0, 0}; int k = (int) Math.ceil((Math.sqrt(n + 1) - 1) / 2), t = 2 * k, m = (t + 1) * (t + 1) - 1 - n; if (m < t) return new int[]{k - m, -k}; m -= t; if (m < t) return new int[]{-k, -k + m}; m -= t; if (m < t) return new int[]{-k + m, k}; return new int[]{k, k - (m - t)}; }

    // --- partir --------------------------------------------------------------------------------------------------------
    private void lancer() { if (etat != PRET) return; if (traits.isEmpty() && poses().isEmpty()) { finir("Rien n'a changé ici depuis l'origine"); return; } etat = COMPTE; fin = l.getGameTime() + regle.secondes * 20L; dater(); }
    private void compter() {
        long r = fin - l.getGameTime(); if (r % 20 == 0 && r > 0) { for (ServerPlayer j : l.players()) if (j.distanceToSqr(Vec3.atCenterOf(centre)) < (rayon + 8) * (rayon + 8)) dire(j, "Cette zone revient à l'origine dans " + r / 20 + " s"); l.playSound(null, centre, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 1, r <= 60 ? 1.2f : .7f); } if (r > 0) return;
        // tout est relu maintenant, au même tour que le départ : la bulle date de quelques secondes
        if (!Deplacement.charge(l, zone())) return; BlockPos avant = d; int etait = partent; long t0 = System.nanoTime(); recalculer(); for (cx = -rayon; cx <= rayon; cx++) for (cz = -rayon; cz <= rayon; cz++) { colonne(cx, cz); if (etat == FINI) return; } completer(); d = avant; List<Entity> o = poses();
        if (sortent != null || !o.isEmpty()) { BoundingBox z = sortent; for (Entity e : o) z = z == null ? new BoundingBox(e.blockPosition()) : BoundingBox.encapsulatingBoxes(List.of(z, new BoundingBox(e.blockPosition()))).orElseThrow(); sortent = z; if (d == null || !Deplacement.charge(la, z.moved(d.getX(), d.getY(), d.getZ())) || !Deplacement.Places.libre(la, z.moved(d.getX(), d.getY(), d.getZ())) || !libre(d)) { d = null; auto = true; etat = CALCUL; return; } }
        parti = Deplacement.partir(partent + " blocs, rayon " + rayon, par, l, la, d, centre, traits, o, true, true); if (parti == null) { finir("Impossible d'écrire la sauvegarde : rien n'a bougé"); return; }
        if (sortent != null) Deplacement.Places.garder(parti.n, la, sortent.moved(d.getX(), d.getY(), d.getZ()), partent); JOURNAL.info("Remise n° {} : {} partent ({} au premier regard), {} reviennent, {} objets posés ; relu et sauvé en {} ms", parti.n, partent, etait, reviennent, o.size(), (System.nanoTime() - t0) / 1000000);
        BoundingBox z = sortent == null ? null : sortent.moved(d.getX(), d.getY(), d.getZ()); String ou = z == null ? "" : " · " + Univers.nomDe(regle.vers) + " : X " + z.getCenter().getX() + ", Z " + z.getCenter().getZ(); Envoi.noter(par + " remet à l'origine " + Acces.nom(l) + " " + centre.toShortString() + " rayon " + rayon + " : n° " + parti.n + ", " + partent + " blocs et " + o.size() + " objets posés" + ou);
        parti.ensuite = () -> { l.playSound(null, centre, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 2, .6f); ServerPlayer j = joueur(); if (j != null) dire(j, "Comme à l'origine" + ou); finir(""); };
        etat = ONDE; dater(); l.playSound(null, centre, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 3, .5f);
    }

    // --- montrer -------------------------------------------------------------------------------------------------------
    static void geste(ServerPlayer j, Reseau.RemiseGeste g) {
        Remise r = active; if (r == null || !r.centre.equals(g.pos()) || r.l != j.level() || !r.regle.tous && !j.hasPermissions(2) || j.distanceToSqr(Vec3.atCenterOf(r.centre)) > 128 * 128) return;
        if (g.quoi() == 1 && (r.etat == CALCUL || r.etat == PRET)) { int n = Math.clamp(g.rayon(), 2, r.regle.max); if (n != r.rayon) { r.rayon = n; r.recalculer(); r.dater(); } } else if (g.quoi() == 2) r.lancer(); else if (g.quoi() == 3 && r.etat != ONDE) { r.finir(""); return; } r.montrer(j);
    }
    private void montrer(ServerPlayer j) { PacketDistributor.sendToPlayer(j, new Reseau.RemiseVu(centre, rayon, regle.max, etat, etat == CALCUL ? terrain.pct() : 100, partent, reviennent, coffres, etat == COMPTE ? (int) Math.max(0, fin - l.getGameTime()) : 0, regle.secondes, Univers.nomDe(regle.vers), mot)); }
    /** La bulle est vue par tous ceux qui sont près, pas seulement par celui qui l'ouvre. */
    private void rafraichir(boolean toutDeSuite) {
        if (!toutDeSuite && age % 10 != 1) return; boolean chiffres = etat == PRET || etat == COMPTE;
        for (ServerPlayer j : l.players()) { if (j.distanceToSqr(Vec3.atCenterOf(centre)) > 160 * 160 || Objects.equals(VUE.get(j.getUUID()), version) || !j.connection.hasChannel(Reseau.Bulle.T)) continue; VUE.put(j.getUUID(), version); PacketDistributor.sendToPlayer(j, new Reseau.Bulle(centre, rayon, etat, etat == COMPTE ? (int) (fin - l.getGameTime()) : 0, chiffres || etat == ONDE ? montres : new int[0])); }
        ServerPlayer j = joueur(); if (j != null && j.connection.hasChannel(Reseau.RemiseVu.T)) montrer(j); if (etat == FINI) VUE.clear();
    }
}
