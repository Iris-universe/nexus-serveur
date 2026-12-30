package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Assembler par points : un fer, un tapis (tout ce qui est `plateau`), de l'étain, du courant. Aucun bloc à part : ce qui est posé ensemble décide.
 * L'ouvrage est écrit dans le réglage du fer (`bra`) : on peut le laisser à moitié fait, redémarrer, reprendre le fer en main, rien ne se perd.
 * Le joueur dit seulement « j'ai touché ce point » ; le serveur vérifie le courant, l'étain et le rythme.
 */
public final class Brasage {
    /** Dixièmes de gramme par point ; ticks entre deux points au moins ; le fer refroidit après, en ticks. */ static final int GOUTTE = 1, RYTHME = 3, CHAUD = 200;
    /** Le tapis et l'étain n'ont pas à toucher le fer : il suffit qu'ils soient à portée de main, en blocs. */ static final double MAIN = .6;
    /** Ce que l'univers écrit dans `machine.fer`. pointe : le bout du fer, en mm sur la pièce. recettes : pour quel bion → composants. */
    record Fer(float[] pointe, Map<String, List<Electronique.Broche>> broches, Map<String, List<String>> recettes) {
        static Fer lire(JsonObject o) {
            JsonArray p = Univers.liste(o, "pointe"); float[] t = new float[3]; if (p.size() != 3) throw new IllegalStateException("fer : pointe = [x, y, z]"); for (int i = 0; i < 3; i++) t[i] = p.get(i).getAsFloat();
            var b = Electronique.broches(o.has("broches") ? o.getAsJsonObject("broches") : new JsonObject()); Map<String, List<String>> r = new LinkedHashMap<>(); if (Univers.liste(o, "recettes").size() > 128) throw new IllegalStateException("fer : 128 recettes au plus");
            for (JsonElement e : Univers.liste(o, "recettes")) {
                JsonObject x = e.isJsonObject() ? e.getAsJsonObject() : new JsonObject(); String k = e.isJsonObject() ? x.get("pour").getAsString() : e.getAsString(); Map<String, Integer> m = new LinkedHashMap<>(); if (x.has("composants")) for (JsonElement c : x.getAsJsonArray("composants")) m.merge(c.getAsString(), 1, Integer::sum); else if (Catalogue.BIONS.containsKey(k)) m.putAll(Catalogue.BIONS.get(k).recette()); else throw new IllegalStateException("fer : « " + k + " » sans composants");
                if (x.has("composants")) for (String c : m.keySet()) if (!b.containsKey(c)) throw new IllegalStateException("fer : « " + c + " » n'a pas de broches"); List<String> l = Electronique.aBraser(m, b); Electronique.de(l, b); r.put(k, l);
            }
            return new Fer(t, b, Collections.unmodifiableMap(r));
        }
    }

    // --- où ça se passe -------------------------------------------------------------------------------------------------------------------
    static Fer fer(Pose p) { var r = Univers.role(p.id()); return r == null ? null : r.fer(); }
    public static boolean occupe(Collection<Posee> l) { for (Posee p : l) if (p.reglage.contains("bra")) return true; return false; }
    public static CompoundTag ouvrage(Posee p) { return p.reglage.contains("bra") ? p.reglage.getCompound("bra") : null; }
    /** L'ouvrage sur le tapis ; null : illisible. */
    public static Electronique sur(CompoundTag b) { return Electronique.deTexte(b.getString("e")); }
    public static boolean brase(CompoundTag b, int n) { long[] l = b.getLongArray("fait"); return n >> 6 < l.length && (l[n >> 6] >> (n & 63) & 1) != 0; }
    /** La carte est-elle retournée sur le tapis ? */
    public static boolean retournee(CompoundTag b, Electronique x) { return x.retournee(i -> brase(b, i), b.getBoolean("de")); }
    private static int combien(CompoundTag b) { int n = 0; for (long x : b.getLongArray("fait")) n += Long.bitCount(x); return n; }
    private static long[] tous(int n) { long[] l = new long[(n + 63) / 64]; for (int i = 0; i < n; i++) l[i >> 6] |= 1L << (i & 63); return l; }

    static int etainMax(Posee p) { var r = Univers.role(p.pose.id()); return r == null ? 0 : r.etain(); }
    static int etain(Posee p) { return p.reglage.contains("etain") ? Math.clamp(p.reglage.getInt("etain"), 0, etainMax(p)) : etainMax(p); }
    /** Tout ce qui est posé à moins de MAIN de cette boîte (dans le monde). */
    private static List<CadreBE.Noeud> pres(ServerLevel l, AABB a) {
        List<CadreBE.Noeud> r = new ArrayList<>(); AABB z = a.inflate(MAIN); for (BlockPos o : BlockPos.betweenClosed(BlockPos.containing(z.minX, z.minY, z.minZ), BlockPos.containing(z.maxX, z.maxY, z.maxZ))) if (l.isLoaded(o) && l.getBlockEntity(o) instanceof CadreBE k) for (Posee p : k.poses()) if (p.pose.boite().move(o).intersects(z)) r.add(new CadreBE.Noeud(k, p)); return r;
    }
    private static AABB boite(Imprimante.Bloc h) { return h.tete().boite().move(h.pos()); }
    private static int etain(Imprimante.Bloc h) { int n = 0; for (var k : pres(h.monde(), boite(h))) n += etain(k.p()); return n; }
    private static int watts(Posee fer) { return Univers.role(fer.pose.id()).watts(); }

    /** Une face batterie à portée de main suffit à un petit fer ; sinon la prise, comme toute machine. null : il chauffe. */
    static String courant(Imprimante.Bloc h, Posee f) { int w = watts(f); if (w > Imprimante.PILE) return h.courant(w); for (var n : pres(h.monde(), boite(h))) if (n.p().pose.id().equals("face_batterie")) return null; String non = h.courant(w); return non == null || non.startsWith("Pas de") ? non : "Il lui faut du courant : colle-lui une face batterie, ou un bion secteur"; }
    /** Un autre fer travaille déjà sur ce tapis. */
    private static boolean pris(Imprimante.Bloc h, CadreBE.Noeud t) { for (var n : pres(h.monde(), t.p().pose.boite().move(t.be().getBlockPos()))) if (n.p().reglage.contains("bra") && n.p() != h.posee()) { CompoundTag m = ouvrage(n.p()).getCompound("tapis"); Posee q = Posee.de(m.getCompound("pose")); if (m.getLong("pos") == t.be().getBlockPos().asLong() && q != null && q.pose.equals(t.p().pose)) return true; } return false; }
    /** Le tapis libre le plus proche de ce fer, à plat. */
    private static CadreBE.Noeud tapis(Imprimante.Bloc h) {
        CadreBE.Noeud m = null; double dm = 1e9; Vec3 a = h.tete().boite().getCenter().add(Vec3.atLowerCornerOf(h.pos()));
        for (var n : pres(h.monde(), boite(h))) { var r = Univers.role(n.p().pose.id()); if (r == null || !r.plateau() || Rot.tourner(n.p().pose.rot(), Direction.UP) != Direction.UP) continue; double d = n.p().pose.boite().move(n.be().getBlockPos()).distanceToSqr(a); if (d < dm && !pris(h, n)) { dm = d; m = n; } } return m;
    }
    /** Pose l'ouvrage au milieu du tapis : on écrit où, pour que chaque jeu le dessine. Un texte : pourquoi non. */
    private static String placer(Imprimante.Bloc h, CompoundTag b, Electronique x) { return placer(h, b, -x.mm[0] / 2.0, -x.mm[2] / 2.0, x.mm[0] / 2.0, x.mm[2] / 2.0, x.mm[1]); }
    /** Un circuit libre est où on l'a mis. */
    static String placer(Imprimante.Bloc h, CompoundTag b, Ouvrage w) { int[] d = dessus(h); if (d == null) return "Il lui faut un tapis libre à côté"; double x0 = 1e9, z0 = 1e9, x1 = -1e9, z1 = -1e9, y = 1; for (float[] q : w.boites()) { x0 = Math.min(x0, q[0]); z0 = Math.min(z0, q[2]); x1 = Math.max(x1, q[3]); z1 = Math.max(z1, q[5]); y = Math.max(y, q[4]); } if (x1 < x0) { x0 = z0 = 0; x1 = z1 = 1; } return placer(h, b, Math.max(0, x0) - d[0] / 2.0, Math.max(0, z0) - d[1] / 2.0, Math.min(d[0], x1) - d[0] / 2.0, Math.min(d[1], z1) - d[1] / 2.0, y); }
    /** Le dessus du tapis de ce fer, en mm : largeur, profondeur ; null : il n'en a pas. */
    static int[] dessus(Imprimante.Bloc h) { var t = tapis(h); if (t == null) return null; int[] d = t.p().pose.bion().enMm(); return new int[]{Math.min(Ouvrage.COTE_MAX, d[0]), Math.min(Ouvrage.COTE_MAX, d[2])}; }
    /** En mm depuis le milieu du tapis. */
    private static String placer(Imprimante.Bloc h, CompoundTag b, double x0, double z0, double x1, double z1, double haut) {
        var t = tapis(h); if (t == null) return "Il lui faut un tapis libre à côté"; Pose p = t.p().pose; int[] d = p.bion().enMm(); if (x1 - x0 > d[0] || z1 - z0 > d[2]) return "Trop grand pour ce tapis";
        AABB a = p.boite().move(t.be().getBlockPos()); double[] u = Rot.tourner(p.rot(), x0, 0, z0), v = Rot.tourner(p.rot(), x1, 0, z1); Vec3 c = a.getCenter(); AABB z = new AABB(c.x + u[0] / 1024, a.maxY, c.z + u[2] / 1024, c.x + v[0] / 1024, a.maxY + haut / 1024, c.z + v[2] / 1024).deflate(1e-4);
        for (BlockPos o : BlockPos.betweenClosed(BlockPos.containing(z.minX, z.minY, z.minZ), BlockPos.containing(z.maxX, z.maxY, z.maxZ))) {
            if (!h.monde().isLoaded(o)) return "Le terrain n'est pas chargé"; if (h.monde().getBlockEntity(o) instanceof CadreBE k) { for (Posee i : k.poses()) if (!i.pose.cage() && i != t.p() && i.pose.boite().move(o).intersects(z)) return "Débarrasse le tapis : " + i.pose.bion().nom(); } else if (!h.monde().getBlockState(o).getCollisionShape(h.monde(), o).isEmpty()) return "Il y a un bloc sur le tapis"; }
        CompoundTag m = new CompoundTag(); m.putDouble("x", c.x); m.putDouble("y", a.maxY); m.putDouble("z", c.z); m.putInt("rot", p.rot()); m.putLong("pos", t.be().getBlockPos().asLong()); m.put("pose", new Posee(p).ecrire()); m.putIntArray("mm", dessus(h)); b.put("tapis", m); return null;
    }

    // --- le fer chaud : il ne prend du courant que quand on s'en sert ----------------------------------------------------------------------
    private static final Map<List<Object>, Long> CHAUDS = new HashMap<>();
    private static List<Object> cle(ServerLevel l, BlockPos p, Pose q) { return List.of(l, p.immutable(), q); }
    static void vider() { CHAUDS.clear(); }
    static void chauffer(Imprimante.Bloc h, Posee f) { CHAUDS.put(cle(h.monde(), h.pos(), f.pose), h.monde().getGameTime() + CHAUD); if (!f.reglage.getBoolean("chaud")) { f.reglage.putBoolean("chaud", true); Machines.change(h.be()); } }
    static void charge(CadreBE b) { for (Posee p : b.poses()) if (p.reglage.getBoolean("chaud")) CHAUDS.putIfAbsent(cle((ServerLevel) b.getLevel(), b.getBlockPos(), p.pose), b.getLevel().getGameTime() + CHAUD); }
    static void tour(MinecraftServer s) {
        if (CHAUDS.isEmpty() || s.getTickCount() % 20 != 0) return;
        for (var it = CHAUDS.entrySet().iterator(); it.hasNext(); ) { var e = it.next(); ServerLevel l = (ServerLevel) e.getKey().get(0); BlockPos p = (BlockPos) e.getKey().get(1); if (l.getGameTime() < e.getValue() || !l.isLoaded(p)) continue; it.remove(); if (l.getBlockEntity(p) instanceof CadreBE b) { Posee f = b.trouver((Pose) e.getKey().get(2)); if (f != null && f.reglage.contains("chaud")) { f.reglage.remove("chaud"); b.setChanged(); Machines.change(b); } } }
    }

    // --- ce qu'on peut braser ou dessouder -----------------------------------------------------------------------------------------------------
    /** Le plan de ce bion inventé, ou null. */
    private static Plan plan(ItemStack s) { var d = s.is(Registre.PIECE.get()) ? Univers.connue(s.getOrDefault(Registre.ID_PIECE.get(), "")) : null; return d != null && Plans.est(d) ? Plan.lire(d.brut().getAsJsonObject("plan")) : null; }
    /** Ce qu'il y a dans cet objet, si on sait l'ouvrir ici : tout ce qu'il rend. null : rien à dessouder. */
    private static Map<String, Integer> ouvrir(ItemStack s, Fer f) {
        if (s.isEmpty() || !(s.getItem() instanceof BionItem i) || s.has(Registre.ORIGINE.get()) || !Paquet.contenu(Paquet.de(s)).isEmpty()) return null; if (Paillasse.dans(s) != null || Circuit.brasee(s.getOrDefault(Registre.ID_PIECE.get(), "")) && Electronique.dans(s).isEmpty()) return null; var e = Electronique.dans(s); if (!e.isEmpty()) { Map<String, Integer> m = new LinkedHashMap<>(); for (String k : e) m.merge(k, 1, Integer::sum); return m; }
        String k = i.id(s); if (f.recettes.containsKey(k) && Catalogue.BIONS.containsKey(k)) return Catalogue.BIONS.get(k).recette(); Plan p = plan(s); return p == null || p.composants.isEmpty() && !p.libre() ? null : p.besoin();
    }
    private static Electronique dedans(Map<String, Integer> m, Fer f) { try { return Electronique.de(Electronique.aBraser(m, f.broches), f.broches); } catch (IllegalStateException e) { return null; } }
    private static List<Reseau.Brasable> liste(ServerPlayer j, Fer f) {
        List<Reseau.Brasable> l = new ArrayList<>(); var sac = j.getInventory().items;
        for (int i = 0; i < sac.size(); i++) { Plan p = Plan.deballer(Etabli.PlanItem.octets(sac.get(i))); Electronique e = p == null ? null : dedans(p.besoin(), f); if (e != null) l.add(new Reseau.Brasable("plan:" + i, p.nom, String.join(",", e.ids), e.points.size())); }
        for (int i = 0; i < sac.size(); i++) { Electronique e = nue(sac.get(i)); if (e != null) l.add(new Reseau.Brasable("carte:" + i, Catalogue.nom(e.carte), compte(e.ids), e.points.size())); }
        f.recettes.forEach((k, ids) -> { var b = Catalogue.bion(k); l.add(new Reseau.Brasable("pour:" + k, b == null ? k : b.nom(), String.join(",", ids), Electronique.de(ids, f.broches).points.size())); });
        for (int i = 0; i < sac.size(); i++) { var m = ouvrir(sac.get(i), f); Electronique e = m == null ? null : brasee(sac.get(i)); if (e == null && m != null) e = dedans(m, f); Ouvrage w = m == null ? null : libre(sac.get(i)); if (w != null) l.add(new Reseau.Brasable("sac:" + i, sac.get(i).getHoverName().getString(), compte(w.ids()), w.gouttes())); else if (e != null) l.add(new Reseau.Brasable("sac:" + i, sac.get(i).getHoverName().getString(), compte(e.ids), e.points.size())); }
        return l;
    }

    /** Un circuit nu de ce sac, prêt à être garni. */
    private static Electronique nue(ItemStack s) { String k = s.is(Registre.PIECE.get()) ? s.getOrDefault(Registre.ID_PIECE.get(), "") : ""; return k.isEmpty() || Circuit.brasee(k) || s.has(Registre.ORIGINE.get()) || !Univers.ici(k) ? null : Electronique.carte(k); }
    /** L'ouvrage d'un circuit déjà brasé. */
    private static Electronique brasee(ItemStack s) { String k = s.is(Registre.PIECE.get()) ? s.getOrDefault(Registre.ID_PIECE.get(), "") : ""; if (!Circuit.brasee(k)) k = Paquet.de(s).copyTag().getCompound("r").getString("circuit"); return Circuit.brasee(k) && Univers.ici(k) ? Electronique.carte(Circuit.nue(k)) : null; }
    /** « condo*30,ws2812*64 » */
    private static String compte(List<String> ids) { Map<String, Integer> m = new LinkedHashMap<>(); for (String k : ids) m.merge(k, 1, Integer::sum); StringJoiner j = new StringJoiner(","); m.forEach((k, n) -> j.add(n > 1 ? k + "*" + n : k)); return j.toString(); }

    // --- les gestes ------------------------------------------------------------------------------------------------------------------------------
    /** Pose les composants sur le tapis. null : c'est fait. */
    static String commencer(ServerPlayer j, Imprimante.Bloc h, String cle) {
        Posee f = h.posee(); Fer r = f == null ? null : fer(f.pose); if (r == null) return "Il lui faut un fer"; if (f.reglage.contains("bra")) return "Il y a déjà quelque chose sur le tapis"; if (Chaine.tient(h.monde(), h.pos(), h.tete())) return "Il travaille pour la ligne"; Electronique x; Map<String, Integer> rend = Map.of(); ItemStack ouvert = ItemStack.EMPTY, plaque = ItemStack.EMPTY; Electronique sur = null; List<String> ids;
        if (cle.startsWith("pour:")) { ids = r.recettes.get(cle.substring(5)); if (ids == null) return "Choisis quelque chose"; }
        else {
            int i; try { i = Integer.parseInt(cle.substring(cle.indexOf(':') + 1)); } catch (NumberFormatException e) { return "Choisis quelque chose"; } if (i < 0 || i >= j.getInventory().items.size()) return "Choisis quelque chose"; ItemStack s = j.getInventory().items.get(i); Map<String, Integer> m;
            if (cle.startsWith("carte:")) { sur = nue(s); if (sur == null) return "Ce circuit n'est plus dans ton sac"; plaque = s; m = Map.of(); } else if (cle.startsWith("plan:")) { Plan p = Plan.deballer(Etabli.PlanItem.octets(s)); if (p == null) return "Ce plan n'est plus dans ton sac"; m = p.besoin(); } else if (cle.startsWith("sac:")) { m = ouvrir(s, r); if (m == null) return "Rien à dessouder là-dedans"; ouvert = s; sur = brasee(s); } else return "Choisis quelque chose";
            Ouvrage lib = ouvert.isEmpty() ? null : libre(ouvert); if (lib != null) {
                // un bion à circuit libre : la coque et le reste reviennent, le circuit se pose tel quel
                Map<String, Integer> r1 = new LinkedHashMap<>(m); if (Paillasse.dans(s) == null) { Plan p = plan(s); List<String> l = p != null && p.libre() ? p.dessin.carte.ids() : lib.utiles(); for (String k : l) r1.merge(k, -1, Integer::sum); } else r1.clear(); ItemStack o = s; Plan p = plan(s); String coque = p == null ? null : coque(p);
                return Paillasse.etaler(j, h, lib, () -> { o.shrink(1); if (coque != null) { r1.remove("coque"); Registre.donner(j, coque(p, coque)); } rendre(j, r1); }); }
            ids = sur != null ? sur.ids : Electronique.aBraser(m, r.broches); if (!ouvert.isEmpty()) { rend = new LinkedHashMap<>(m); for (String k : ids) rend.merge(k, -1, Integer::sum); }
        }
        try { x = sur != null ? sur : Electronique.de(ids, r.broches); } catch (IllegalStateException e) { return e.getMessage(); } CompoundTag b = new CompoundTag(); String non = placer(h, b, x); if (non != null) return non;
        if (!ouvert.isEmpty()) {
            Plan p = plan(ouvert); ouvert.shrink(1); String coque = p == null ? null : coque(p); if (coque != null) { rend.remove("coque"); Registre.donner(j, coque(p, coque)); }
            rendre(j, rend); b.putLongArray("fait", tous(x.points.size())); b.putBoolean("de", true);
        } else { Map<Item, Integer> m = new LinkedHashMap<>(); for (String k : ids) m.merge(Registre.PIECES.get(k).get(), 1, Integer::sum); if (!j.hasInfiniteMaterials() && !Etabli.prendre(j, m)) return "Il manque des composants"; if (!j.hasInfiniteMaterials()) plaque.shrink(1); b.putLongArray("fait", new long[(x.points.size() + 63) / 64]); }
        b.putString("e", x.json().toString()); b.putInt("n", -1); b.putLong("t", 0); f.reglage.put("bra", b); chauffer(h, f); h.redire(); h.monde().playSound(null, h.pos(), SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, .5f, 1.8f); return null;
    }
    /** La coque imprimée dont ce bion est fait, si ce monde la connaît encore. */
    private static String coque(Plan p) { if (p.couleurs.length != 1) return null; String k = Plans.nom(p.coque(p.couleurs[0])); return Univers.connue(k) != null ? k : null; }
    private static ItemStack coque(Plan p, String coque) { ItemStack c = CadreBE.objet(coque); var t = new CompoundTag(); var q = new CompoundTag(); q.putString("coque", p.forme()); t.put("r", q); c.set(Registre.DONNEES.get(), net.minecraft.world.item.component.CustomData.of(t)); return c; }
    /** Le circuit libre de cet objet, seul ou dans un bion ; null : il n'en a pas. */
    private static Ouvrage libre(ItemStack s) { Ouvrage w = Paillasse.dans(s); if (w != null) return w; String k = Paquet.de(s).copyTag().getCompound("r").getString("circuit"); return Univers.ici(k) ? Ouvrage.de(k) : null; }
    private static void rendre(ServerPlayer j, Map<String, Integer> m) { m.forEach((k, n) -> { if (n > 0) Registre.donner(j, new ItemStack(Registre.PIECES.get(k).get(), n)); }); }
    /** Le fer touche ce point. null : c'est fait. */
    static String toucher(ServerPlayer j, Imprimante.Bloc h, int n) {
        Posee f = h.posee(); CompoundTag b = f == null ? null : ouvrage(f); Electronique x = b == null ? null : sur(b); if (x == null || n < 0 || n >= x.points.size()) return "Rien à souder"; long t = h.monde().getGameTime(); boolean de = b.getBoolean("de"); if (brase(b, n) != de || x.verso(n) != retournee(b, x)) return ""; if (t - b.getLong("t") < (x.plat(n) ? 1 : RYTHME) && t >= b.getLong("t")) return "";
        String non = placer(h, b, x); if (non == null) non = courant(h, f); if (non != null) return non; 
        if (!de && !etainer(h)) return "Il n'y a plus d'étain";
        long[] l = b.getLongArray("fait").clone(); for (int q : x.ensemble(n)) if (brase(b, q) == de) l[q >> 6] ^= 1L << (q & 63); Vec3 v = point(b, x, n); b.putLongArray("fait", l); b.putInt("n", n); b.putLong("t", t); chauffer(h, f); h.monde().playSound(null, v.x, v.y, v.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .12f, 1.9f + (float) j.getRandom().nextDouble() * .1f);
        int k = combien(b); if (de ? k == 0 : k == x.points.size()) finir(j, h, f, b, x); h.redire(); return null;
    }
    /** Une goutte, au tube le plus entamé ; faux : il n'y en a plus. */
    static boolean etainer(Imprimante.Bloc h) { CadreBE.Noeud tube = null; for (var k : pres(h.monde(), boite(h))) if (etain(k.p()) >= GOUTTE && (tube == null || etain(k.p()) < etain(tube.p()))) tube = k; if (tube == null) return false; tube.p().reglage.putInt("etain", etain(tube.p()) - GOUTTE); if (tube.be() != h.be()) tube.be().rafraichir(); return true; }
    /** Un point du tapis (mm) dans le monde. */
    public static Vec3 point(CompoundTag b, Ouvrage w, float[] p) { CompoundTag m = b.getCompound("tapis"); int[] d = m.getIntArray("mm"); double[] v = Rot.tourner(m.getInt("rot"), p[0] - d[0] / 2.0, p[1], p[2] - d[1] / 2.0); return new Vec3(m.getDouble("x") + v[0] / 1024, m.getDouble("y") + v[1] / 1024, m.getDouble("z") + v[2] / 1024); }
    /** Où est ce point dans le monde. */
    public static Vec3 point(CompoundTag b, Electronique x, int n) { CompoundTag m = b.getCompound("tapis"); var p = x.points.get(n); boolean dos = retournee(b, x); double[] v = Rot.tourner(m.getInt("rot"), p.x() - x.mm[0] / 2.0, dos ? x.mm[1] - p.y() : p.y(), (p.z() - x.mm[2] / 2.0) * (dos ? -1 : 1)); return new Vec3(m.getDouble("x") + v[0] / 1024, m.getDouble("y") + v[1] / 1024, m.getDouble("z") + v[2] / 1024); }
    /** Tout est brasé : une électronique. Plus rien ne tient, ou à moitié : les composants, l'étain est perdu. */
    private static void finir(ServerPlayer j, Imprimante.Bloc h, Posee f, CompoundTag b, Electronique x) {
        f.reglage.remove("bra"); if (combien(b) == x.points.size()) { Registre.donner(j, x.objet()); Progres.fait(j, "souder"); h.monde().playSound(null, h.pos(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, .6f, 1.4f); } else { Map<String, Integer> m = new LinkedHashMap<>(); for (String k : x.ids) m.merge(k, 1, Integer::sum); rendre(j, m); if (x.carte != null) Registre.donner(j, CadreBE.objet(x.carte)); h.monde().playSound(null, h.pos(), SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, .5f, 1.7f); }
    }
    static void reprendre(ServerPlayer j, Imprimante.Bloc h) { if (Paillasse.est(ouvrage(h.posee()))) { Paillasse.geste(j, h, "tout", Paillasse.serie(ouvrage(h.posee()))); return; } Posee f = h.posee(); CompoundTag b = f == null ? null : ouvrage(f); Electronique x = b == null ? null : sur(b); if (x == null) return; finir(j, h, f, b, x); h.redire(); }

    /** Un fer alimenté à portée de ce joueur : de quoi souder trois fils. null : oui ; sinon ce qui manque. */
    static String pret(ServerPlayer j) {
        String non = "Va près d'un fer à souder allumé"; for (var n : pres(j.serverLevel(), new AABB(j.position(), j.getEyePosition()).inflate(3))) if (fer(n.p().pose) != null) { var h = new Imprimante.Bloc(j.serverLevel(), n.be().getBlockPos().immutable(), n.p().pose); String k = courant(h, n.p()); if (k == null) { chauffer(h, n.p()); return null; } non = k; } return non;
    }

    // --- son écran -------------------------------------------------------------------------------------------------------------------------------
    /** Le fer le plus proche de ce qu'on a touché. Faux : pas de fer ici. */
    static boolean ouvrir(ServerPlayer j, CadreBE b, Posee v) {
        Imprimante.Bloc m = null; double dm = 1e9; Vec3 a = v.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos()));
        for (var n : pres((ServerLevel) b.getLevel(), v.pose.boite().move(b.getBlockPos()))) { if (fer(n.p().pose) == null) continue; double d = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(n.be().getBlockPos())).distanceTo(a); if (d < dm) { dm = d; m = new Imprimante.Bloc((ServerLevel) b.getLevel(), n.be().getBlockPos().immutable(), n.p().pose); } }
        if (m == null) return false; montrer(j, m, "", true); return true;
    }
    private static void montrer(ServerPlayer j, Imprimante.Bloc h, String mot, boolean ouvre) {
        Posee f = h.posee(); if (f == null || !j.connection.hasChannel(Reseau.BrasageVu.T)) return; Fer r = fer(f.pose); CompoundTag b = ouvrage(f); Electronique x = b == null ? null : sur(b); String manque = "";
        Ouvrage w = Paillasse.lire(b); if (w != null) { CompoundTag avant = b.getCompound("tapis").copy(); String non = placer(h, b, w); if (non != null) manque = non; if (!avant.equals(b.getCompound("tapis"))) h.redire(); } else if (x != null) { CompoundTag avant = b.getCompound("tapis").copy(); String non = placer(h, b, x); if (non != null) manque = non; if (!avant.equals(b.getCompound("tapis"))) h.redire(); } else if (tapis(h) == null) manque = "Il lui faut un tapis libre à côté";
        if (manque.isEmpty()) manque = Objects.requireNonNullElse(courant(h, f), ""); int e = etain(h); if (manque.isEmpty() && e < GOUTTE && (b == null || !b.getBoolean("de"))) manque = "Il lui faut de l'étain à côté";
        PacketDistributor.sendToPlayer(j, new Reseau.BrasageVu(ouvre, h.pos(), h.tete(), x == null && w == null ? liste(j, r) : List.of(), e, manque, mot));
    }
    /** quoi : 0 relire, 1 poser les composants (cle), 2 toucher le point n, 3 tout reprendre, 4 passer de braser à dessouder, 10 un geste du tapis libre (cle, n : la série vue ; voir Paillasse). */
    /** Le fer que ce joueur a le droit de toucher là ; null : non. */
    private static Imprimante.Bloc permis(ServerPlayer j, BlockPos pos, Pose fer) { var l = j.serverLevel(); if (j.isSpectator() || !j.mayBuild() || !l.isLoaded(pos) || !j.canInteractWithBlock(pos, 4) || !l.mayInteract(j, pos) || Deplacement.verrou(l, pos) || !(l.getBlockEntity(pos) instanceof CadreBE c)) return null; Posee f = c.trouver(fer); return f == null || fer(f.pose) == null ? null : new Imprimante.Bloc(l, pos.immutable(), f.pose); }
    static void refaire(ServerPlayer j, Reseau.OuvrageGeste g) { var h = permis(j, g.pos(), g.fer()); if (h != null) montrer(j, h, Objects.requireNonNullElse(Paillasse.refaire(j, h, Ouvrage.deballer(g.ouvrage())), ""), false); }
    static void geste(ServerPlayer j, Reseau.BrasageGeste g) {
        var h = permis(j, g.pos(), g.fer()); if (h == null) return; Posee f = h.posee(); String mot = "";
        switch (g.quoi()) { case 1 -> mot = Objects.requireNonNullElse(commencer(j, h, g.cle()), ""); case 2 -> mot = Objects.requireNonNullElse(toucher(j, h, g.n()), ""); case 3 -> reprendre(j, h); case 10 -> mot = Objects.requireNonNullElse(Paillasse.geste(j, h, g.cle(), g.n()), ""); case 4 -> { CompoundTag b = ouvrage(f); if (b != null) { b.putBoolean("de", !b.getBoolean("de")); h.redire(); } } default -> { if (f.reglage.contains("bra") && courant(h, f) == null) chauffer(h, f); } }
        montrer(j, h, mot, false);
    }
    private Brasage() {}
}
