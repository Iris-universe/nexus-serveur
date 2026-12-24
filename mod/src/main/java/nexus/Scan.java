package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.tags.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Du monde vers une forme, et d'une feuille vers une pièce.
 * Scanner (geste `scan`) : un passage de lumière sur ce qu'il a devant lui, pièces, bloc ou construction entière ; il en garde la forme, qu'une imprimante proche propose.
 * Laser (geste `laser`) : il découpe une planche posée devant lui selon le dessin 16 × 16 d'une face branchée avec lui ; sans dessin, le côté ajouré d'un cubion.
 * Dans les deux cas la forme est un Modele : 256 boîtes au plus, une couleur, rien d'autre.
 */
final class Scan {
    /** Une passe, en tours ; ce qu'il voit devant lui, en blocs ; le plus grand côté d'une construction ; celui d'une copie, en mm ; d'où une imprimante le voit. */
    static final int PASSE = 60, LOIN = 3, GRAND = 16, COPIE = 200, REDUITE = 128, PRES = 8; static final String CLE = "scan";
    private static final DustParticleOptions ROUGE = new DustParticleOptions(new org.joml.Vector3f(1, .15f, .2f), .35f);

    static int avancer(ServerLevel l, CadreBE b, Posee p, Automate.Etat x, long t) {
        boolean laser = Univers.role(p.pose.id()).nature().geste().equals("laser"); Vise v = laser ? null : viser(l, b, p); Feuille f = laser ? feuille(l, b, p, true) : null; if (v == null && f == null) { x.fin = 0; Automate.montrer(b, p, Automate.VIDE); return fini(b, p); }
        Automate.montrer(b, p, Automate.MINE); if (x.fin == 0) { x.fin = t + PASSE; l.playSound(null, b.getBlockPos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .2f, 2); }
        if (t < x.fin) { raie(l, laser ? new AABB(f.ou.subtract(.06, 0, .06), f.ou.add(.06, .004, .06)) : v.boite, p.pose.dir(), 1 - (x.fin - t) / (double) PASSE, laser); return 2; } x.fin = 0;
        if (laser) { decouper(l, b, p); return fini(b, p); } Modele m = v.modele(); if (m == null) { Automate.montrer(b, p, Automate.VIDE); return fini(b, p); }
        p.reglage.put(CLE, ecrire(m)); b.setChanged(); l.playSound(null, b.getBlockPos(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, .5f, 1.6f); Automate.montrer(b, p, Automate.ARRET); return fini(b, p);
    }
    private static int fini(CadreBE b, Posee p) { p.reglage.putBoolean("arret", true); b.setChanged(); Machines.change(b); b.rafraichir(); return -1; }
    /** Un trait de lumière qui descend (ou qui suit la coupe). */
    private static void raie(ServerLevel l, AABB a, Direction d, double k, boolean laser) {
        for (int i = 0; i < (laser ? 1 : 12); i++) { double u = laser ? .5 + .5 * Math.cos(k * 25) : l.random.nextDouble(), y = laser ? a.maxY : a.maxY - k * a.getYsize(), w = laser ? .5 + .5 * Math.sin(k * 25) : l.random.nextDouble(); double x = Mth(a.minX, a.maxX, u), z = Mth(a.minZ, a.maxZ, w); if (!laser) { if (d.getAxis() == Direction.Axis.X) x = d.getStepX() > 0 ? a.minX - .01 : a.maxX + .01; if (d.getAxis() == Direction.Axis.Z) z = d.getStepZ() > 0 ? a.minZ - .01 : a.maxZ + .01; } l.sendParticles(ROUGE, x, y, z, 1, 0, 0, 0, 0); }
        if (laser && l.random.nextInt(4) == 0) l.playSound(null, BlockPos.containing(a.getCenter()), SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, .25f, 2);
    }
    private static double Mth(double a, double b, double k) { return a + (b - a) * k; }

    // --- scanner ------------------------------------------------------------------------------------------------------------------------
    /** Ce qu'il voit : des boîtes, en blocs. */
    record Vise(String nom, List<AABB> boites, AABB boite) {
        Modele modele() {
            double[] e = {boite.getXsize(), boite.getYsize(), boite.getZsize()}, o = {boite.minX, boite.minY, boite.minZ}; double grand = Math.max(e[0], Math.max(e[1], e[2])), k = grand * 1024 <= COPIE + 1e-6 ? 1024 : REDUITE / grand; /* une bobine de 200 g y suffit */ int[] mm = new int[3]; for (int i = 0; i < 3; i++) mm[i] = Math.clamp((int) Math.round(e[i] * k), 1, Modele.MM_MAX);
            for (int g : new int[]{96, 80, 64, 48, 40, 32, 24, 20, 16, 12, 8, 6, 4, 2, 1}) {
                double pas = Math.max(grand / g, 1 / 1024.); int[] n = new int[3]; for (int i = 0; i < 3; i++) n[i] = Math.clamp((int) Math.round(e[i] / pas), 1, Modele.GRILLE_MAX); BitSet s = new BitSet(n[0] * n[1] * n[2]);
                for (AABB a : boites) { double[] lo = {a.minX, a.minY, a.minZ}, hi = {a.maxX, a.maxY, a.maxZ}; int[] p = new int[3], q = new int[3]; for (int i = 0; i < 3; i++) { p[i] = Math.clamp((int) Math.floor((lo[i] - o[i]) / e[i] * n[i] + .5), 0, n[i] - 1); q[i] = Math.clamp((int) Math.floor((hi[i] - o[i]) / e[i] * n[i] + .5), p[i] + 1, n[i]); } for (int y = p[1]; y < q[1]; y++) for (int z = p[2]; z < q[2]; z++) s.set((y * n[2] + z) * n[0] + p[0], (y * n[2] + z) * n[0] + q[0]); }
                byte[] r = Modele.regrouper(s, n); if (r != null && r.length > 0) { Modele m = new Modele(nom, mm, n, r); return m.refus() == null ? m : null; }
            } return null;
        }
    }
    private static Vise vise(String nom, List<AABB> l) { if (l.isEmpty()) return null; AABB a = l.get(0); for (AABB q : l) a = a.minmax(q); return a.getXsize() < 1e-4 || a.getYsize() < 1e-4 || a.getZsize() < 1e-4 ? null : new Vise(Plan.propre(nom, 32), l, a); }
    /** Ce qui est dans son bloc devant lui, sinon le premier bloc plein devant ; un mur, une maison : tout ce qui se tient, sans le sol. */
    static Vise viser(ServerLevel l, CadreBE b, Posee p) {
        Direction d = p.pose.dir(); var a = d.getAxis(); boolean plus = d.getAxisDirection() == Direction.AxisDirection.POSITIVE; Set<Posee> moi = Collections.newSetFromMap(new IdentityHashMap<>()); for (var n : b.relies(p)) moi.add(n.p());
        List<Posee> ici = b.poses().stream().filter(q -> !moi.contains(q) && (plus ? q.pose.min(a) >= p.pose.max(a) : q.pose.max(a) <= p.pose.min(a))).toList(); if (!ici.isEmpty()) return vise(nom(ici), boites(ici, b.getBlockPos()));
        for (int i = 1; i <= LOIN; i++) { BlockPos q = b.getBlockPos().relative(d, i); if (!l.isLoaded(q)) return null; BlockState s = l.getBlockState(q); if (s.getBlock() instanceof CadreBlock) { if (l.getBlockEntity(q) instanceof CadreBE c) { List<Posee> r = c.poses().stream().filter(z -> !moi.contains(z)).toList(); if (!r.isEmpty()) return vise(nom(r), boites(r, q)); } continue; } if (s.isAir() || !s.getFluidState().isEmpty() || s.getShape(l, q).isEmpty()) continue; return tenu(l, q, s); }
        return null;
    }
    private static String nom(List<Posee> l) { for (Posee p : l) if (p.pose.cage()) return "Copie de " + p.pose.bion().nom(); return "Copie de " + l.get(0).pose.bion().nom(); }
    private static List<AABB> boites(List<Posee> l, BlockPos o) { List<AABB> r = new ArrayList<>(); for (Posee p : l) for (int[] b : Forme.vues(p.pose)) r.add(new AABB(b[0] / 128., b[1] / 128., b[2] / 128., b[3] / 128., b[4] / 128., b[5] / 128.).move(o)); return r; }
    private static boolean sol(BlockState s) { return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.ICE) || s.is(BlockTags.SNOW) || s.is(Blocks.GRAVEL) || s.is(Blocks.END_STONE) || s.is(Blocks.BEDROCK); }
    private static Vise tenu(ServerLevel l, BlockPos o, BlockState s0) {
        List<AABB> r = new ArrayList<>(); if (sol(s0)) { s0.getShape(l, o).toAabbs().forEach(a -> r.add(a.move(o))); return vise("Copie d'un bloc", r); }
        Set<BlockPos> vus = new HashSet<>(Set.of(o)); Deque<BlockPos> file = new ArrayDeque<>(vus); int[] lo = {o.getX(), o.getY(), o.getZ()}, hi = lo.clone();
        while (!file.isEmpty()) {
            BlockPos q = file.poll(); BlockState s = l.getBlockState(q); if (l.getBlockEntity(q) instanceof CadreBE c) r.addAll(boites(c.poses(), q)); else s.getShape(l, q).toAabbs().forEach(a -> r.add(a.move(q)));
            for (Direction d : Direction.values()) { BlockPos n = q.relative(d); if (vus.contains(n) || !l.isLoaded(n)) continue; BlockState k = l.getBlockState(n); if (k.isAir() || k.canBeReplaced() || !k.getFluidState().isEmpty() && k.getShape(l, n).isEmpty() || k.getShape(l, n).isEmpty() || sol(k) || k.getBlock() instanceof CadreBlock) continue;
                int[] v = {n.getX(), n.getY(), n.getZ()}; boolean ok = true; for (int i = 0; i < 3; i++) ok &= Math.max(hi[i], v[i]) - Math.min(lo[i], v[i]) < GRAND; if (!ok) continue; for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], v[i]); hi[i] = Math.max(hi[i], v[i]); } vus.add(n); file.add(n); }
        }
        return vise(vus.size() == 1 ? "Copie d'un bloc" : "Copie de " + vus.size() + " blocs", r);
    }

    // --- le garder, le proposer -----------------------------------------------------------------------------------------------------------
    private static CompoundTag ecrire(Modele m) { CompoundTag t = new CompoundTag(); t.putString("nom", m.nom()); t.putIntArray("mm", m.mm()); t.putIntArray("n", m.n()); t.putByteArray("b", m.boites()); return t; }
    static Modele lire(Posee p) { CompoundTag t = p.reglage.getCompound(CLE); if (t.isEmpty()) return null; Modele m = new Modele(Plan.propre(t.getString("nom"), 32), t.getIntArray("mm"), t.getIntArray("n"), t.getByteArray("b")); return m.refus() == null ? m : null; }
    record Garde(String cle, Modele modele) {}
    /** Les formes que gardent les scanners tout près de là. */
    static List<Garde> pres(ServerLevel l, BlockPos o) {
        List<Garde> r = new ArrayList<>(); for (int x = o.getX() - PRES >> 4; x <= o.getX() + PRES >> 4; x++) for (int z = o.getZ() - PRES >> 4; z <= o.getZ() + PRES >> 4; z++) { var c = l.getChunkSource().getChunkNow(x, z); if (c == null) continue;
            for (var e : c.getBlockEntities().entrySet()) if (e.getValue() instanceof CadreBE b && e.getKey().closerThan(o, PRES)) for (int i = 0; i < b.poses().size(); i++) { Posee p = b.poses().get(i); if (p.reglage.contains(CLE) && lire(p) instanceof Modele m && r.size() < 16) r.add(new Garde("scan:" + e.getKey().asLong() + ":" + i + ":" + p.pose.id(), m)); } } return r;
    }

    // --- découper --------------------------------------------------------------------------------------------------------------------------
    /** Une planche posée devant : où, et ce que c'est. */ private record Feuille(Vec3 ou, ItemStack s) {}
    private static boolean coupe(ItemStack s) { return s.is(ItemTags.PLANKS) || s.is(ItemTags.WOODEN_SLABS) || s.is(ItemTags.WOOL) || s.is(Items.LEATHER) || s.is(Items.PAPER); }
    /** Combien de plaques dans l'une : un mètre cube de planches en ferait des centaines, le jeu en donne quatre. */ private static int plaques(ItemStack s) { return s.is(ItemTags.PLANKS) || s.is(ItemTags.WOOL) ? 4 : s.is(ItemTags.WOODEN_SLABS) ? 2 : 1; }
    private static int teinte(ServerLevel l, ItemStack s) { return s.getItem() instanceof BlockItem k ? k.getBlock().defaultBlockState().getMapColor(l, BlockPos.ZERO).col : s.is(Items.LEATHER) ? 0xA5603A : 0xF2EEE2; }
    private static Feuille feuille(ServerLevel l, CadreBE b, Posee p, boolean essai) {
        BlockPos q = Automate.cible(b.getBlockPos(), p.pose); if (!l.isLoaded(q) || Foreuse.ferme(l, q, Automate.main(l))) return null; Direction d = p.pose.dir(); var c = l.getCapability(Capabilities.ItemHandler.BLOCK, q, d.getOpposite());
        if (c != null) { for (int i = 0; i < c.getSlots(); i++) if (coupe(c.getStackInSlot(i)) && !c.extractItem(i, 1, true).isEmpty()) return new Feuille(Vec3.atCenterOf(q).add(0, .4, 0), c.extractItem(i, 1, essai)); return null; }
        for (ItemEntity e : l.getEntitiesOfClass(ItemEntity.class, new AABB(q).expandTowards(Vec3.atLowerCornerOf(d.getOpposite().getNormal()).scale(.5)))) if (e.isAlive() && coupe(e.getItem())) { ItemStack s = e.getItem().copyWithCount(1); if (!essai) { ItemStack n = e.getItem().copy(); n.shrink(1); if (n.isEmpty()) e.discard(); else e.setItem(n); } return new Feuille(e.position().add(0, .02, 0), s); } return null;
    }
    /** Le dessin de la première face branchée qui en a un ; sinon le côté ajouré d'un cubion. Vrai : la matière reste. */
    private static boolean[][] dessin(CadreBE b, Posee p) {
        boolean[][] m = new boolean[16][16]; for (var n : b.relies(p)) if (n.p().reglage.contains(Affiche.DESSIN)) { byte[] d = Affiche.dessin(n.p().reglage); for (int i = 0; i < 256; i++) m[15 - i / 16][i % 16] = (d[i] & 63) != 0; return m; }
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) m[y][x] = x < 2 || y < 2 || x > 13 || y > 13 || x == y || x == 15 - y || x == y + 1 || x == 16 - y; return m;
    }
    /** Ce qui ne tient à rien tombe : il ne reste que le plus gros morceau. */
    static boolean[][] tenir(boolean[][] m) {
        boolean[][] vu = new boolean[16][16]; List<int[]> gros = List.of(); for (int i = 0; i < 256; i++) { if (!m[i / 16][i % 16] || vu[i / 16][i % 16]) continue; List<int[]> g = new ArrayList<>(); g.add(new int[]{i / 16, i % 16}); vu[i / 16][i % 16] = true; for (int k = 0; k < g.size(); k++) for (int[] d : new int[][]{{0, 1}, {1, 0}, {0, -1}, {-1, 0}}) { int y = g.get(k)[0] + d[0], x = g.get(k)[1] + d[1]; if (y >= 0 && x >= 0 && y < 16 && x < 16 && m[y][x] && !vu[y][x]) { vu[y][x] = true; g.add(new int[]{y, x}); } } if (g.size() > gros.size()) gros = g; }
        boolean[][] r = new boolean[16][16]; for (int[] c : gros) r[c[0]][c[1]] = true; return r;
    }
    /** 128 × 128, 3 mm, et quatre cales derrière pour se clipser sur un cubion. */
    static Modele plaque(boolean[][] m) {
        m = tenir(m); BitSet s = new BitSet(4096); int k = 0; for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) if (m[y][x]) { k++; for (int z = 0; z < 3; z++) s.set((y * 16 + z) * 16 + x); if ((x < 1 || x > 14) && (y < 1 || y > 14)) for (int z = 3; z < 16; z++) s.set((y * 16 + z) * 16 + x); } if (k == 0) return null;
        byte[] b = Modele.regrouper(s, new int[]{16, 16, 16}); return b == null ? null : new Modele("Face découpée", new int[]{128, 128, 16}, new int[]{16, 16, 16}, b);
    }
    static final String AUTEUR = "Laser";
    private static void decouper(ServerLevel l, CadreBE b, Posee p) {
        Modele m = plaque(dessin(b, p)); if (m == null || !apprendre(m)) { Automate.montrer(b, p, m == null ? Automate.VIDE : Automate.INTERDIT); return; } Feuille f = feuille(l, b, p, false); if (f == null || f.s.isEmpty()) { Automate.montrer(b, p, Automate.VIDE); return; }
        ItemStack s = CadreBE.objet(Modele.id(m)).copyWithCount(plaques(f.s)); CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.putInt("teinte", teinte(l, f.s)); t.put("r", r); s.set(Registre.DONNEES.get(), CustomData.of(t));
        BlockPos q = Automate.cible(b.getBlockPos(), p.pose); var c = l.getCapability(Capabilities.ItemHandler.BLOCK, q, p.pose.dir().getOpposite()); if (c != null) s = ItemHandlerHelper.insertItemStacked(c, s, false); if (!s.isEmpty()) { ItemEntity e = new ItemEntity(l, f.ou.x, f.ou.y, f.ou.z, s, 0, 0, 0); e.setDefaultPickUpDelay(); l.addFreshEntity(e); }
        l.playSound(null, q, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .2f, 1.8f); Automate.montrer(b, p, Automate.ARRET);
    }
    /** Ce monde apprend cette forme, dans la limite d'un joueur : un laser laissé seul ne remplit pas la réserve de tous. */
    private static boolean apprendre(Modele m) {
        String id = Modele.id(m); if (Univers.connue(id) != null) return true; if (!Plans.regle.fabriquer().equals("tous")) return false; int tous = 0, moi = 0; for (var d : Univers.connues().values()) if (Modele.est(d)) { tous++; if (Univers.texte(d.brut().getAsJsonObject("modele"), "auteur", "").equals(AUTEUR)) moi++; } if (tous >= Plans.regle.max() || moi >= Plans.regle.parJoueur()) return false;
        var o = new com.google.gson.JsonObject(); o.add("modele", m.json(AUTEUR)); var d = Univers.def(id, o); Univers.apprendre(id, d); Plans.ecrire(id, d); Plans.dire(id, d); return true;
    }
    private Scan() {}
}
