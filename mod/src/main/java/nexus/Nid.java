package nexus;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les nids de Tic. Tout appareil à puce est un endroit où il peut venir : ce qu'il y sent et ce qu'il y montre dépend de ce que l'appareil a vraiment.
 * Tic n'est JAMAIS dans le jeu ni dans le monde sauvegardé : un nid tourne à côté, le jeu lui dit seulement quels appareils existent et quels chemins sont ouverts, et dessine
 * ce qu'il montre. Chez lui, c'est le sien (nexus/nid.json, outils/nid/module_nexus.py). Partout ailleurs, c'est celui que le mod apporte (lien/src/nid) : lancé quand une porte
 * mène dans un autre univers, il garde Tic dans nexus/tic/UNIVERS.json tant qu'il est là. Rien n'est calculé tant qu'un nid ne demande rien.
 */
public final class Nid {
    // --- ce qu'une pièce a dedans --------------------------------------------------------------------------------------------------
    /** @param puce elle a un firmware @param radio sa puce capte les antennes @param montre 0 rien, 1 anneau, 2 matrice, 3 hologramme, 4 projecteur, 5 nid-jeu, 6 quatre dimensions */
    record Puce(boolean puce, boolean radio, int montre, boolean son, boolean mouvement) {}
    static final int ANNEAU = 1, MATRICE = 2, HOLOGRAMME = 3; public static final int PROJECTION = 4, JEU = 5, QUATRE = 6; private static final List<String> MONTRES = List.of("", "anneau", "matrice", "hologramme");
    /** Il vient d'arriver et n'est encore nulle part : l'univers d'où il vient, dont la porte le fera sortir. */ private static String parOu = "";
    private static final Puce RIEN = new Puce(false, false, 0, false, false); private static final Map<String, Puce> PUCES = new ConcurrentHashMap<>();
    static Puce puce(String id) { return PUCES.computeIfAbsent(id, Nid::lire); }
    static boolean utile(String id) { return puce(id) != RIEN; }
    static void oublierPuces() { PUCES.clear(); }
    private static Puce lire(String id) {
        if (id.equals("cubion_tuyau")) return RIEN; var b = Catalogue.BIONS.get(id); boolean p = false, r = false, s = false, m = false; int v = 0;
        if (b != null) { for (String k : b.recette().keySet()) { var c = Catalogue.PIECES.get(k); p |= !c.puce().isEmpty(); r |= c.puce().equals("radio"); s |= c.sens().equals("son"); m |= c.sens().equals("mouvement"); } v = b.leds() > 0 ? MATRICE : MONTRES.indexOf(Catalogue.MONTRE.getOrDefault(id, "")); }
        else { var d = Univers.connue(id); if (d == null) return RIEN; JsonObject o = d.brut(); if (o.has("puce")) { p = true; r = o.get("puce").getAsString().equals("radio"); if (o.get("puce").getAsString().equals("non")) p = false; } if (o.has("machine") && o.getAsJsonObject("machine").has("projecteur")) v = PROJECTION; if (o.has("affiche") && List.of("points", "image").contains(Univers.texte(o.getAsJsonObject("affiche"), "genre", ""))) v = MATRICE; String jeu = Univers.texte(o, "rayon", ""); if (jeu.equals("jeu")) v = JEU; if (jeu.equals("quatre")) v = QUATRE; var k = Programme.de(id); if (k != null) { s = k.micro(); m = k.gyro(); } }
        return p || s || m || v > 0 ? new Puce(p, r, v, s, m) : RIEN;
    }
    /** Une pièce d'univers qui ne dit rien : sa recette le dit. C'est écrit dans sa description, donc ça voyage avec elle. */
    static void annoter(MinecraftServer s, Map<String, Univers.Def> pieces) {
        for (var e : pieces.entrySet()) if (e.getValue().brut().has("puce")) { String v = e.getValue().brut().get("puce").getAsString(); if (!List.of("radio", "fil", "non").contains(v)) throw new IllegalStateException(e.getKey() + " : puce = radio, fil ou non, pas « " + v + " »"); }
        if (s == null) return;
        for (var h : s.getRecipeManager().getRecipes()) {
            var o = h.value().getResultItem(s.registryAccess()); String k = o.get(Registre.ID_PIECE.get()); var d = k == null ? null : pieces.get(k); if (d == null || d.brut().has("puce")) continue; String v = null;
            for (var i : h.value().getIngredients()) for (var x : i.getItems()) { var n = BuiltInRegistries.ITEM.getKey(x.getItem()); var c = n.getNamespace().equals("nexus") ? Catalogue.PIECES.get(n.getPath()) : null; if (c != null && !c.puce().isEmpty()) v = c.puce().equals("radio") || v == null ? c.puce() : v; }
            if (v != null) d.brut().addProperty("puce", v);
        }
    }

    // --- un appareil : ce qui est monté ensemble, avec au moins une puce --------------------------------------------------------------
    /** Ce qui le montre : une seule face par appareil, il n'y a qu'un Tic. */
    record Vitrine(BlockPos pos, Pose pose, int genre) {}
    record Appareil(String nom, Vec3 p, boolean radio, boolean son, boolean mouvement, Vitrine vitrine, /** Ses projecteurs : allumés, ils passent avant. */ List<Vitrine> projos) {
        CompoundTag ecrire() { CompoundTag t = new CompoundTag(); t.putString("nom", nom); t.putDouble("x", p.x); t.putDouble("y", p.y); t.putDouble("z", p.z); t.putBoolean("radio", radio); t.putBoolean("son", son); t.putBoolean("mvt", mouvement); if (vitrine != null) { t.put("vue", new Posee(vitrine.pose).ecrire()); t.putLong("vp", vitrine.pos.asLong()); t.putInt("vg", vitrine.genre); } if (!projos.isEmpty()) { ListTag l = new ListTag(); for (Vitrine v : projos) { CompoundTag x = new Posee(v.pose).ecrire(); x.putLong("vp", v.pos.asLong()); l.add(x); } t.put("projos", l); } return t; }
        static Appareil lire(CompoundTag t) { List<Vitrine> l = new ArrayList<>(); for (Tag x : t.getList("projos", Tag.TAG_COMPOUND)) if (Posee.lire((CompoundTag) x) instanceof Posee q) l.add(new Vitrine(BlockPos.of(((CompoundTag) x).getLong("vp")), q.pose, PROJECTION)); Posee v = t.contains("vue") ? Posee.lire(t.getCompound("vue")) : null; return new Appareil(t.getString("nom"), new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z")), t.getBoolean("radio"), t.getBoolean("son"), t.getBoolean("mvt"), v == null ? null : new Vitrine(BlockPos.of(t.getLong("vp")), v.pose, t.getInt("vg")), List.copyOf(l)); }
    }
    static Appareil monter(List<CadreBE.Noeud> g) {
        BlockPos ou = null; Pose chef = null; boolean radio = false, son = false, mvt = false, cubion = false; Vitrine v = null; List<Vitrine> projos = new ArrayList<>();
        for (var n : g) {
            String id = n.p().pose.id(); cubion |= n.p().pose.cage(); Puce q = puce(id); if (q == RIEN) continue; BlockPos p = n.be().getBlockPos(); son |= q.son; mvt |= q.mouvement; if (q.montre == PROJECTION) projos.add(new Vitrine(p.immutable(), n.p().pose, PROJECTION)); else if (q.montre > 0 && (v == null || q.montre > v.genre)) v = new Vitrine(p.immutable(), n.p().pose, q.montre);
            if (!q.puce) continue; radio |= q.radio; if (ou == null || p.asLong() < ou.asLong() || p.equals(ou) && n.p().pose.toString().compareTo(chef.toString()) < 0) { ou = p.immutable(); chef = n.p().pose; }
        }
        if (ou == null) return null; String t = cubion ? "cubion" : chef.id().replaceFirst("^.*:", "").replaceAll("[^a-z0-9]", "");
        return new Appareil(t + "-" + (ou.getX() * 64 + chef.x()) + "-" + (ou.getY() * 64 + chef.y()) + "-" + (ou.getZ() * 64 + chef.z()), chef.boite().getCenter().add(Vec3.atLowerCornerOf(ou)), radio, son, mvt, v, List.copyOf(projos));
    }
    /** Un endroit où il peut être en ce moment. `nets` : les réseaux qui y arrivent, par le câble ou par la radio de sa puce. */
    private record Lieu(String nom, ServerLevel l, Vec3 p, Set<Integer> nets, Appareil a, Set<BlockPos> blocs, boolean passerelle, ServerPlayer j, CubionTuyau t) { boolean dehors() { return nom.equals(DEHORS); } boolean relie(Set<Integer> n) { return !Collections.disjoint(nets, n); } }
    /** L'univers entier : il s'y promène dans son corps d'ici (Promeneur). Rien à poser. `"tic": false` dans univers.json : cet univers ne le reçoit pas ; `"tic": {"libre": false}` : seulement dans ses appareils. */
    static final String DEHORS = "univers"; static volatile boolean accueille = true, libre = true; private static final int AUTOUR = 24;
    private static final int LIEUX_MAX = Integer.getInteger("nexus.nid.lieux", 4000), OFFERTS = 12; private static List<Lieu> fixes = List.of(); private static boolean sale = true; private static final Set<CubionTuyau> ROULANTS = Collections.newSetFromMap(new WeakHashMap<>());
    static void changer() { sale = true; }
    static void roulant(CubionTuyau t, boolean la) { if (la) ROULANTS.add(t); else ROULANTS.remove(t); }
    private static String suffixe(ServerLevel l) { String d = Acces.nom(l); return d.equals("minecraft:overworld") ? "" : "-" + d.replaceFirst("^.*:", "").replaceAll("[^a-z0-9]", ""); }
    private static List<Lieu> tous(MinecraftServer s) {
        if (sale || s.getTickCount() - relu > 200 || s.getTickCount() < relu) {
            sale = false; relu = s.getTickCount(); List<Lieu> f = new ArrayList<>(); Map<Courant.Circuit, Integer> seuls = new IdentityHashMap<>();
            for (ServerLevel l : s.getAllLevels()) { if (Miroir.cache(Acces.nom(l))) continue; Courant c = Courant.de(l); for (var m : Machines.de(l).machines) { if (m.appareil == null || f.size() >= LIEUX_MAX) continue; Set<Integer> n = new HashSet<>(); var x = Machines.circuit(c, m); if (x != null) { int r = Toile.parCable(x); n.add(r >= 0 ? r : seuls.computeIfAbsent(x, k -> -2 - seuls.size())); } if (m.appareil.radio) { int r = Toile.chemin(l, m.appareil.p).reseau(); if (r >= 0) n.add(r); } f.add(new Lieu(m.appareil.nom + suffixe(l), l, m.appareil.p, n, m.appareil, m.blocs, m.stations.stream().anyMatch(Machines.Station::ouverte), null, null)); } }
            relier(s, f); fixes = f;
        }
        List<Lieu> l = new ArrayList<>(fixes);
        for (ServerPlayer j : s.getPlayerList().getPlayers()) if (telephone(j)) { int r = Toile.chemin(j.serverLevel(), j.getEyePosition()).reseau(); l.add(new Lieu("telephone-" + j.getUUID().toString().substring(0, 8), j.serverLevel(), j.getEyePosition(), r < 0 ? Set.of() : Set.of(r), null, Set.of(), false, j, null)); }
        for (CubionTuyau t : ROULANTS) if (!t.isRemoved() && t.level() instanceof ServerLevel w) { boolean p = false, r = false, son = false, mvt = false; int g = 0; List<Vitrine> o = new ArrayList<>(); for (Posee x : t.contenu()) { Puce q = puce(x.pose.id()); p |= q.puce; r |= q.radio; son |= q.son; mvt |= q.mouvement; if (q.montre == PROJECTION) o.add(new Vitrine(t.blockPosition(), x.pose, PROJECTION)); else g = Math.max(g, q.montre); } if (!p) continue; int n = r ? Toile.chemin(w, t.position()).reseau() : -1; String nom = "roulant-" + t.getUUID().toString().substring(0, 8); l.add(new Lieu(nom, w, t.position(), n < 0 ? Set.of() : Set.of(n), new Appareil(nom, t.position(), r, false, false, g == 0 ? null : new Vitrine(t.blockPosition(), null, g), o), Set.of(), false, null, t)); }
        return l;
    }
    // --- deux appareils qui se parlent sans réseau : radio, bobine, câble, infrarouge, son… dans les deux sens, donc il peut passer ------------------
    /** Relu toutes les dix secondes si quelqu'un demande : le courant et les canaux changent sans que les pièces bougent. */ private static int relu; /** Par quoi chaque endroit est relié à un autre, pour le dire. */ private static final Map<String, Set<String>> MOYENS = new HashMap<>();
    static final int OREILLE = 8; private record Bout(int lieu, ServerLevel l, Vec3 ou, Vec3 vers, String quoi) {}
    private static void relier(MinecraftServer s, List<Lieu> f) {
        MOYENS.clear(); Map<String, Integer> rang = new HashMap<>(); for (int i = 0; i < f.size(); i++) rang.put(f.get(i).nom, i); Map<Posee, Integer> chez = new IdentityHashMap<>(); Map<Integer, List<CadreBE.Noeud>> groupes = new LinkedHashMap<>(); List<Bout> bouts = new ArrayList<>();
        for (Lieu x : f) for (BlockPos p : x.blocs) if (x.l.isLoaded(p) && x.l.getBlockEntity(p) instanceof CadreBE b) for (Posee q : b.poses()) {
            if (chez.containsKey(q) || !parle(q.pose.id())) continue; var g = b.relies(q); Appareil a = monter(g); Integer i = a == null ? null : rang.get(a.nom + suffixe(x.l)); if (i == null) continue; boolean parleur = false, oreille = false; Vec3 voix = null;
            for (var n : g) { String id = n.p().pose.id(); chez.put(n.p(), i); Vec3 ou = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(n.be().getBlockPos())), vers = Vec3.atLowerCornerOf(n.p().pose.dir().getNormal()); switch (id) { case "bion_ir" -> bouts.add(new Bout(i, x.l, ou, vers, "infrarouge")); case "bion_radio" -> bouts.add(new Bout(i, x.l, ou, vers, "radio")); case "bion_nfc" -> bouts.add(new Bout(i, x.l, ou, vers, "NFC")); default -> { } } oreille |= puce(id).son; if (enceinte(id)) { parleur = true; voix = ou; } }
            if (parleur && oreille) bouts.add(new Bout(i, x.l, voix, Vec3.ZERO, "son")); if (g.stream().anyMatch(n -> Liaison.de(n.p().pose.id()) instanceof Liaison.Fiche k && k.parle())) groupes.put(i, g);
        }
        Map<Long, Set<String>> traits = new HashMap<>();
        for (var e : groupes.entrySet()) { ServerLevel l = f.get(e.getKey()).l; for (var g : Liaison.voisins(l, e.getValue())) { Integer j = null; for (var n : g) if (chez.get(n.p()) instanceof Integer k) j = k; if (j != null && !j.equals(e.getKey())) traits.computeIfAbsent(trait(e.getKey(), j), k -> new TreeSet<>()).addAll(communs(e.getValue(), g)); } }
        bouts.sort(Comparator.comparingDouble(b -> b.ou.x)); // rangés d'ouest en est : on ne regarde que ceux à portée
        for (int i = 0; i < bouts.size(); i++) for (int k = i + 1; k < bouts.size() && bouts.get(k).ou.x - bouts.get(i).ou.x <= Radio.PORTEE; k++) { Bout a = bouts.get(i), b = bouts.get(k); if (a.lieu == b.lieu || a.l != b.l || !a.quoi.equals(b.quoi)) continue; if (atteint(a, b)) traits.computeIfAbsent(trait(a.lieu, b.lieu), x -> new TreeSet<>()).add(a.quoi); if (atteint(b, a)) traits.computeIfAbsent(trait(b.lieu, a.lieu), x -> new TreeSet<>()).add(a.quoi); }
        if (Boolean.getBoolean("nexus.nid.mesure")) System.out.println("[nexus] nids : " + f.size() + " lieux, " + bouts.size() + " bouts, " + traits.size() + " traits");
        int[] tete = new int[f.size()]; for (int i = 0; i < tete.length; i++) tete[i] = i;
        for (var e : traits.entrySet()) { int a = (int) (e.getKey() >> 32), b = (int) (long) e.getKey(); if (a > b || !traits.containsKey(trait(b, a))) continue; for (int i : new int[]{a, b}) MOYENS.computeIfAbsent(f.get(i).nom, k -> new TreeSet<>()).addAll(e.getValue()); tete[tete(tete, a)] = tete(tete, b); }
        Map<Integer, Set<Integer>> nets = new HashMap<>(); for (int i = 0; i < tete.length; i++) if (MOYENS.containsKey(f.get(i).nom)) nets.computeIfAbsent(tete(tete, i), k -> new HashSet<>(Set.of(-1_000_000 - k))).addAll(f.get(i).nets);
        for (int i = 0; i < tete.length; i++) if (MOYENS.containsKey(f.get(i).nom)) f.get(i).nets.addAll(nets.get(tete(tete, i)));
    }
    private static int tete(int[] t, int i) { while (t[i] != i) i = t[i] = t[t[i]]; return i; }
    private static long trait(int a, int b) { return (long) a << 32 | b; }
    private static boolean enceinte(String id) { return id.indexOf(':') > 0 && Univers.connue(id) instanceof Univers.Def d && d.brut().has("son") && d.brut().get("son").isJsonObject() && d.brut().getAsJsonObject("son").has("portee"); }
    private static boolean parle(String id) { return id.equals("bion_ir") || id.equals("bion_radio") || id.equals("bion_nfc") || enceinte(id) || Liaison.de(id) instanceof Liaison.Fiche k && k.parle(); }
    private static Set<String> communs(List<CadreBE.Noeud> a, List<CadreBE.Noeud> b) { Set<String> x = moyens(a); x.retainAll(moyens(b)); return x; }
    private static Set<String> moyens(List<CadreBE.Noeud> g) { Set<String> r = new TreeSet<>(); for (var n : g) if (Liaison.de(n.p().pose.id()) instanceof Liaison.Fiche k) { for (var o : k.ondes()) r.add(Liaison.GENRES.get(o.genre())); if (k.paire() != null) r.add(Liaison.GENRES.get(k.paire().genre())); } return r; }
    /** De a vers b seulement : l'autre sens se demande à part. */
    private static boolean atteint(Bout a, Bout b) {
        Vec3 d = b.ou.subtract(a.ou); double n = d.length(); return switch (a.quoi) { case "radio" -> n <= Radio.PORTEE; case "NFC" -> n < .15; case "son" -> n <= OREILLE;
            default -> n <= Radio.VUE && n > 1e-3 && d.dot(a.vers) >= .819 * n && a.l.isBlockInLine(new net.minecraft.world.level.ClipBlockStateContext(a.ou, b.ou, z -> z.canOcclude() && !(z.getBlock() instanceof CadreBlock))).getType() == HitResult.Type.MISS; };
    }
    /** Pour les essais : par quoi l'appareil posé là est relié à d'autres. */
    static Set<String> moyens(ServerLevel l, BlockPos p) { sale = true; for (Lieu x : tous(l.getServer())) if (x.l == l && x.blocs.contains(p) && MOYENS.containsKey(x.nom)) return MOYENS.get(x.nom); return Set.of(); }

    // --- les projecteurs : ce qu'ils éclairent est l'endroit où il est -------------------------------------------------------------------
    private record Eclaire(Vitrine v, Projection.Terrain t) {} private record Garde(Object cle, long quand, Projection.Terrain t) {}
    private static final Map<Projection.Source, Garde> TERRAINS = new HashMap<>(); /** Ce qui le montre en ce moment. */ private static Eclaire ecran;
    private static Map<Projection.Source, Projection.Foyer> allumes(Lieu c) {
        Map<Projection.Source, Projection.Foyer> m = new LinkedHashMap<>(); if (c.a == null) return m;
        for (Vitrine v : c.a.projos) if (c.t != null) { for (Posee p : c.t.contenu()) if (p.pose.equals(v.pose) && Projection.allume(c.t, p)) m.put(new Projection.Source(c.t.blockPosition(), v.pose, c.t.getId()), Projection.de(c.t, v.pose, c.t.angle(1), c.t.position())); }
            else if (c.l.isLoaded(v.pos) && c.l.getBlockEntity(v.pos) instanceof CadreBE b && b.trouver(v.pose) instanceof Posee p && p.on) m.put(new Projection.Source(v.pos, v.pose, 0), Projection.de(v.pos, v.pose));
        m.values().removeIf(Objects::isNull); return m;
    }
    /** Un projecteur allumé qui touche quelque chose passe avant le reste ; sinon ce que l'appareil a d'autre. */
    private static Eclaire ecran(Lieu c, List<Lieu> tous) {
        if (c == null || c.a == null) return null; var ici = allumes(c);
        if (!ici.isEmpty()) {
            Map<Projection.Source, Projection.Foyer> tout = new LinkedHashMap<>(ici); for (Lieu x : tous) if (x != c && x.a != null && !x.a.projos.isEmpty() && x.l == c.l && x.p.distanceToSqr(c.p) < 32 * 32 && x.relie(c.nets)) tout.putAll(allumes(x)); long t = c.l.getGameTime(); TERRAINS.values().removeIf(g -> t - g.quand > 200 || t < g.quand);
            for (var e : ici.entrySet()) { var g = TERRAINS.get(e.getKey()); if (g == null || t - g.quand > 40 || g.t.l != c.l || !g.cle.equals(tout)) { var autres = new LinkedHashMap<>(tout); autres.remove(e.getKey()); TERRAINS.put(e.getKey(), g = new Garde(tout, t, new Projection.Terrain(c.l, e.getValue(), autres))); } if (!g.t.vide) return new Eclaire(new Vitrine(e.getKey().pos(), e.getKey().pose(), PROJECTION), g.t); }
        }
        return c.a.vitrine == null ? null : new Eclaire(c.a.vitrine, null);
    }
    /** `"tic": {"suit": false}` dans univers.json : on ne lui dit pas où est le joueur. */ static volatile boolean suit = true; /** Pour les bancs : des gens, sans vrais joueurs. */ static final Map<UUID, AABB> quelquun = new java.util.concurrent.ConcurrentHashMap<>(); private static final Suivi suivi = new Suivi();
    /** Ceux qu'il peut voir dans ce monde. */ static Map<UUID, AABB> gens(ServerLevel l) { Map<UUID, AABB> r = new HashMap<>(quelquun); for (ServerPlayer q : l.players()) if (q.isAlive() && !q.isSpectator()) r.put(q.getUUID(), q.getBoundingBox()); return r; }
    /** À qui le tour (Suivi) ? Dehors comme dans un appareil : il est un seul, le tour aussi. */ static AABB suivre(ServerLevel l, Vec3 lui, Map<UUID, AABB> gens) { Map<UUID, Double> d = new HashMap<>(); gens.forEach((i, b) -> d.put(i, Math.sqrt(b.distanceToSqr(lui)))); UUID q = suivi.choisir(l.getServer().getTickCount() / 20., d); return q == null ? null : gens.get(q); }
    /** Le joueur dont c'est le tour, et l'endroit de cette surface (ou de ce volume) qui en est le plus près, en ‰. */
    private static JsonObject cible(Lieu c, Eclaire e, int x, int y) {
        if (!suit || e == null || e.t == null && e.v.genre != HOLOGRAMME && e.v.genre != QUATRE) return null; var ou = e.t == null ? null : e.t.eclaire(x, y); Vec3 lui = ou == null ? c.p : ou.p(); AABB j = suivre(c.l, lui, gens(c.l)); if (j == null) return null; JsonObject r = new JsonObject();
        if (e.t != null) { double[] p = e.t.pres(j); if (p == null) return null; r.addProperty("x", (int) Math.round(p[0])); r.addProperty("y", (int) Math.round(p[1])); return r; }
        // dans l'hologramme : 40 × 24 × 28 mm, tourné comme il est dessiné (client/Tic)
        Vec3 q = j.getCenter().add(0, j.getYsize() * .4, 0).subtract(c.t != null || e.v.pose == null ? c.p : Vec3.atLowerCornerOf(e.v.pos).add(e.v.pose.boite().getCenter())); org.joml.Vector3f f = new org.joml.Vector3f(0, 0, 1); if (c.t == null && e.v.pose != null) { Direction k = e.v.pose.dir(); f = k.getAxis() == Direction.Axis.Y ? Rot.q(e.v.pose.rot()).transform(new org.joml.Vector3f(0, 1, 0)) : new org.joml.Vector3f(k.getStepX(), 0, k.getStepZ()); }
        double a = Math.atan2(f.x, f.z), lx = q.x * Math.cos(a) - q.z * Math.sin(a), lz = q.x * Math.sin(a) + q.z * Math.cos(a); r.addProperty("x", (int) Math.clamp(500 + lx / .02 * 500, 0, 1000)); r.addProperty("y", (int) Math.clamp(500 - q.y / .012 * 500, 0, 1000)); r.addProperty("z", (int) Math.clamp(500 + lz / .014 * 500, 0, 1000)); return r;
    }
    private static boolean telephone(ServerPlayer j) { return !j.isSpectator() && j.getInventory().contains(x -> x.getItem() instanceof TelephoneItem); }

    // --- le nid d'à côté ----------------------------------------------------------------------------------------------------------------
    /** {"port": 25829, "cle": "…"} : le nid de cette machine, lancé à part. Sans ce fichier, le mod apporte le sien. */
    private static Path fichier() { return Path.of(System.getProperty("nexus.nid", "nexus/nid.json")); }
    private static String cle = ""; private static MinecraftServer serveur; private static HttpServer ecoute; private static final int CORPS_MAX = 2 << 20; private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Celui du mod : son programme, et quand on l'a lancé. */ private static boolean apporte; private static Process invite; private static long lance; private static boolean arret;
    static void demarrer(MinecraftServer s) {
        serveur = s; vider(); int port = 0;
        try {
            if (Files.exists(fichier())) { JsonObject o = JsonParser.parseString(Files.readString(fichier())).getAsJsonObject(); port = o.get("port").getAsInt(); cle = o.get("cle").getAsString(); if (cle.length() < 32) throw new IllegalStateException("clé trop courte"); }
            else { if (!Lien.possible()) return; apporte = true; byte[] b = new byte[24]; new java.security.SecureRandom().nextBytes(b); cle = HexFormat.of().formatHex(b); }
            ecoute = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port), 4); ecoute.setExecutor(Executors.newFixedThreadPool(2, x -> { Thread t = new Thread(x, "nexus-nid"); t.setDaemon(true); return t; })); ecoute.createContext("/nid", Nid::demande); ecoute.start();
        } catch (IOException | RuntimeException e) { JOURNAL.warn("Pas de nid ici, {}", e.toString()); if (ecoute != null) ecoute.stop(0); ecoute = null; }
    }
    private static Path garde() { return Path.of("nexus", "tic", Univers.id() + ".json"); }
    /** Le nid du mod ne tourne que s'il sert : une porte vers un autre univers, du courrier, ou Tic qui dort ici. */
    private static void eveiller() {
        if (!apporte || arret || ecoute == null || Univers.id().isEmpty() || invite != null && invite.isAlive() || System.currentTimeMillis() - lance < 15_000) return;
        if (COURRIER.values().stream().allMatch(Deque::isEmpty) && Toile.passages(serveur).isEmpty()) { try { if (!Files.exists(garde()) || Files.size(garde()) < 4096 && Files.readString(garde()).contains("\"tic\":null")) return; } catch (IOException e) { return; } }
        lance = System.currentTimeMillis(); JsonObject o = new JsonObject(); o.addProperty("port", ecoute.getAddress().getPort()); o.addProperty("cle", cle); o.addProperty("fichier", garde().toAbsolutePath().toString());
        try { Process p = new ProcessBuilder(Lien.programme().toString(), "nid").redirectOutput(ProcessBuilder.Redirect.DISCARD).start(); invite = p; Thread.ofVirtual().start(() -> { try (var i = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) { for (String l; (l = i.readLine()) != null; ) JOURNAL.info("[nid] {}", l); } catch (IOException e) { /* fini */ } }); p.getOutputStream().write((o + "\n").getBytes(StandardCharsets.UTF_8)); p.getOutputStream().flush(); }
        catch (IOException e) { JOURNAL.warn("Le nid ne démarre pas : {}", e.toString()); }
    }
    /** Le jeu s'arrête : s'il est là et qu'un chemin est ouvert, il a cinq secondes pour partir s'il en a envie. Sinon il dort ici, entier. */
    static void partir(MinecraftServer s) { arret = true; if (ecoute == null || tic == null && !route || sortes(s).isEmpty() && apporte) return; long fin = System.currentTimeMillis() + 5000; s.managedBlock(() -> { java.util.concurrent.locks.LockSupport.parkNanos(2_000_000); return tic == null && !route || System.currentTimeMillis() > fin; }); }
    static void arreter() {
        if (invite != null) { try { invite.getOutputStream().close(); if (!invite.waitFor(4, TimeUnit.SECONDS)) invite.destroy(); } catch (IOException | InterruptedException e) { invite.destroy(); } }
        if (ecoute != null) { ecoute.stop(0); ((ExecutorService) ecoute.getExecutor()).shutdownNow(); } ecoute = null; vider();
    }
    private static void vider() { suivi.vider(); parOu = ""; fixes = List.of(); sale = true; COURRIER.clear(); RATES.clear(); PUCES.clear(); ROULANTS.clear(); VUS.clear(); tic = null; dernier = lance = 0; apporte = arret = route = false; invite = null; chez = null; bruits = secousses = 0; sonne = secoue = 0; avant = null; ecran = null; TERRAINS.clear(); Promeneur.vider(); maison = null; confiance = null; NidJeu.vider(); MOYENS.clear(); relu = 0; }

    // --- parler au nid d'à côté : cette machine seulement, avec la clé -------------------------------------------------------------------
    private static void demande(HttpExchange x) {
        try (x) {
            String k = Objects.requireNonNullElse(x.getRequestHeaders().getFirst("X-Nid-Cle"), ""); byte[] b = x.getRequestBody().readNBytes(CORPS_MAX + 1);
            if (!x.getRemoteAddress().getAddress().isLoopbackAddress() || !x.getRequestMethod().equals("POST") || b.length > CORPS_MAX || !java.security.MessageDigest.isEqual(k.getBytes(StandardCharsets.UTF_8), cle.getBytes(StandardCharsets.UTF_8))) { x.sendResponseHeaders(403, -1); return; }
            JsonObject o = JsonParser.parseString(new String(b, StandardCharsets.UTF_8)).getAsJsonObject(); byte[] r; int c = 200;
            try { r = serveur.submit(() -> repondre(o)).get(8, TimeUnit.SECONDS).toString().getBytes(StandardCharsets.UTF_8); } catch (Exception e) { JOURNAL.warn("Nid : {}", e.toString()); r = new byte[0]; c = 500; }
            x.sendResponseHeaders(c, r.length == 0 ? -1 : r.length); if (r.length > 0) x.getResponseBody().write(r);
        } catch (IOException | JsonParseException | IllegalStateException e) { /* il redemandera */ }
    }
    private record Etat(String lieu, JsonObject montre) {}
    private static Etat tic; private static long dernier; private static Lieu avant; private static int bruits, secousses; private static double sonne, secoue; private static long demandes; /** Il dort ici, entre deux univers. */ private static boolean route; /** Ce que son nid dit de lui quand il est ailleurs : {univers, route, vu}. */ private static JsonObject chez;
    static JsonArray liste(Object... l) { JsonArray a = new JsonArray(); for (Object o : l) if (o instanceof Number n) a.add(n); else if (o instanceof JsonElement e) a.add(e); else a.add(String.valueOf(o)); return a; }
    /** Un battement : où il est, ce qu'il montre, ce qu'il veut faire ; en retour, les endroits et les chemins de cet instant. */
    private static JsonObject repondre(JsonObject o) {
        demandes++; dernier = System.currentTimeMillis(); chez = o.has("chez") && o.get("chez").isJsonObject() ? o.getAsJsonObject("chez") : null; route = o.has("route") || chez != null && chez.get("route").getAsBoolean(); boolean la = o.has("ici") && o.get("ici").getAsBoolean(); String lieu = Univers.texte(o, "lieu", ""), venu = Univers.texte(o, "venu", ""); List<Lieu> tous = tous(serveur); Lieu ici = libre ? new Lieu(DEHORS, Promeneur.la() ? Promeneur.monde() : serveur.overworld(), Promeneur.ou(), Set.of(), null, Set.of(), false, null, null) : null; if (la && tic == null) parOu = venu; Set<Integer> net = Toile.dehors(); JsonObject r = new JsonObject();
        for (JsonElement e : Univers.liste(o, "courrier")) { JsonObject m = e.getAsJsonObject(); envoyer(m.get("vers").getAsString(), m.getAsJsonObject("msg")); }
        Lieu cur = null; if (la) for (Lieu x : tous) if (x.nom.equals(lieu)) cur = x; if (la && ici != null && lieu.equals(DEHORS)) cur = ici;
        boolean promene = cur != null && cur.dehors();
        if (cur != null && avant != null && !cur.nom.equals(avant.nom)) { bruits = secousses = 0; sonne = secoue = 0; }
        Set<String> portes = new TreeSet<>(), entrees = new TreeSet<>(); Map<String, Toile.Passage> passages = new HashMap<>(), venues = new HashMap<>(); for (var p : Toile.passages(serveur)) { if (RATES.getOrDefault(p.univers(), 0L) > dernier) continue; if (accueille && (ici != null || tous.stream().anyMatch(x -> x.relie(p.reseaux())))) entrees.add(p.univers()); venues.putIfAbsent(p.univers(), p); if (!sur(p.univers())) continue; passages.put(p.univers(), p); if (promene || cur != null && cur.relie(p.reseaux())) portes.add(p.univers()); }
        List<Lieu> l = new ArrayList<>(); Vec3 pres = null; ServerLevel monde = null;
        if (promene) { l.add(cur); if (Promeneur.la()) for (Lieu x : tous) if (x.l == cur.l && x.p.distanceToSqr(cur.p) < AUTOUR * AUTOUR) l.add(x); pres = cur.p; monde = cur.l; }
        else if (cur != null) { Lieu c = cur; for (Lieu x : tous) if (x == c || x.relie(c.nets)) l.add(x); pres = c.p; monde = c.l; }
        else if (la && !lieu.isEmpty() && avant != null) { // son appareil n'est plus là : le plus proche encore relié
            for (Lieu x : tous) if (x.l == avant.l && !x.nets.isEmpty() && x.p.distanceToSqr(avant.p) < 128 * 128) l.add(x); pres = avant.p; monde = avant.l; }
        else if (venues.containsKey(venu)) { var p = venues.get(venu); for (Lieu x : tous) if (x.relie(p.reseaux())) l.add(x); pres = p.ici(); monde = serveur.getLevel(p.monde()); }
        else { for (Lieu x : tous) if (x.relie(net)) { l.add(x); if (x.passerelle && pres == null) { pres = x.p; monde = x.l; } }
            if (la && l.isEmpty()) l.addAll(tous); // il dormait ici pendant que le jeu redémarrait : il se réveille dans un appareil d'ici
            if (pres == null && !l.isEmpty()) { pres = l.getFirst().p; monde = l.getFirst().l; } }
        Vec3 q = pres; ServerLevel w = monde; if (q != null) l.sort(Comparator.comparingDouble((Lieu x) -> x.l == w ? x.p.distanceToSqr(q) : 1e12 + x.p.distanceToSqr(q))); if (cur != null) { l.remove(cur); l.addFirst(cur); }
        if (ici != null && !promene) l.add(cur != null || !l.isEmpty() && la && !lieu.isEmpty() && avant != null ? 1 : 0, ici); // dehors est toujours à côté ; celui qui arrive y arrive
        // les plus proches, et quelques places gardées pour les autres mondes, derrière une porte
        List<Lieu> choix = new ArrayList<>(); int loin = (int) Math.min(3, l.stream().filter(x -> x.l != w && !x.dehors()).count()); for (Lieu x : l) if ((x.l == w || x.dehors()) && choix.size() < OFFERTS - loin) choix.add(x); for (Lieu x : l) if (x.l != w && !x.dehors() && choix.size() < OFFERTS) choix.add(x);
        JsonArray noms = new JsonArray(); for (Lieu x : choix) noms.add(x.nom); r.add("lieux", noms); r.addProperty("moi", Univers.id()); r.addProperty("arret", arret); r.addProperty("internet", cur != null && (promene || cur.relie(net))); r.addProperty("entree", !arret && accueille && (ici != null || tous.stream().anyMatch(x -> x.relie(net))));
        JsonArray a = new JsonArray(), b = new JsonArray(), c = new JsonArray(); portes.forEach(a::add); entrees.forEach(b::add); passages.keySet().forEach(c::add); r.add("portes", a); r.add("entrees", b); r.add("passages", c);
        JsonArray recu = new JsonArray(); COURRIER.forEach((u, f) -> { JsonObject m; while ((m = f.poll()) != null) { JsonObject e = new JsonObject(); e.addProperty("de", u); e.add("msg", m); recu.add(e); } }); r.add("courrier", recu);
        // qui pourrait le voir : les joueurs près d'un appareil qui le montre
        int vus = 0; ServerLevel chezLui = promene ? cur.l : null; Vec3 lui = promene ? cur.p : null; Lieu la1 = cur; for (ServerPlayer j : serveur.getPlayerList().getPlayers()) if (!j.isSpectator()) {
            if (ici != null && (la1 == null && !Miroir.cache(Acces.nom(j.level())) || promene && j.level() == chezLui && j.position().distanceToSqr(lui) < 48 * 48)) { vus++; continue; }
            for (Lieu x : tous) if ((x.j == j || x.a != null && (x.a.vitrine != null || !x.a.projos.isEmpty()) && x.l == j.level() && x.p.distanceToSqr(j.position()) < 24 * 24) && (la1 != null ? x.relie(la1.nets) : x.relie(net))) { vus++; break; } }
        r.addProperty("vus", Math.min(3, vus));
        ecran = ecran(cur, tous); if (promene) { if (!Promeneur.la()) Promeneur.arriver(serveur, venues.get(parOu), avant != null && !avant.dehors() ? avant.l : null, avant == null ? null : avant.p); Promeneur.battre(serveur, o, r); avant = new Lieu(DEHORS, Promeneur.monde(), Promeneur.ou(), Set.of(), null, Set.of(), false, null, null); }
        else if (cur != null) { sentir(cur, r); if (cur.t != null && cur.t.roule()) { int[] f = cur.t.ticFait(); r.add("moteur", liste(liste("avance", f[0], f[1]), liste("tourne", f[2], f[3]))); if (o.has("bouge")) { int[] v = new int[2]; for (JsonElement e : Univers.liste(o, "bouge")) { JsonArray z = e.getAsJsonArray(); int n = z.get(0).getAsString().equals("avance") ? 0 : z.get(0).getAsString().equals("tourne") ? 1 : -1; if (n >= 0) v[n] = Math.clamp((int) z.get(1).getAsDouble(), -100, 100); } cur.t.tic(v[0], v[1]); } } avant = cur; }
        else if (!la) avant = null; if (cur != null) parOu = ""; if (!promene) { String ou = o.has("route") ? Univers.texte(o, "route", "") : route ? Univers.texte(chez, "univers", "") : ""; Promeneur.partir(serveur, la ? null : venues.get(ou)); }
        r.addProperty("ecran", cur == null ? "" : cur.j != null ? "x,y" : axes(ecran)); tic = la ? new Etat(cur == null ? "" : cur.nom, o.has("montre") && o.get("montre").isJsonObject() ? o.getAsJsonObject("montre") : new JsonObject()) : null;
        // projeté, il est toujours sur une surface éclairée : là où il n'y en a pas, il revient au bord
        if (cur != null && tic.montre.has("pos") && tic.montre.get("pos").isJsonObject() && tic.montre.getAsJsonObject("pos") instanceof JsonObject p && p.has("x") && p.has("y") && p.has("z") == axes(ecran).contains("z")) {
            int x = part(p, "x"), y = part(p, "y"); if (ecran != null && ecran.t != null) { double[] z = ecran.t.rentrer(x, y); if (z != null) { JsonObject n = new JsonObject(); n.addProperty("x", x = (int) Math.round(z[0])); n.addProperty("y", y = (int) Math.round(z[1])); r.add("place", n); tic.montre.add("pos", n); }
                var u = ecran.t.eclaire(x, y); if (u != null) { JsonArray s = r.getAsJsonArray("sens"); s.add(liste("lumiere", ecran.t.nettete(u))); s.add(liste(u.cote() == Direction.UP ? "sol" : u.cote() == Direction.DOWN ? "plafond" : "mur", 100)); } }
            JsonObject k = cible(cur, ecran, x, y); if (k != null) r.add("cible", k); }
        montrer(promene ? avant : cur); return rendu = r;
    }
    /** Les directions où il peut bouger ici ; un nid à quatre dimensions en a une de plus, et il s'y débrouille seul. */
    private static String axes(Eclaire e) { return e == null ? "" : e.t != null ? "x,y" : switch (e.v.genre) { case JEU -> "x,y"; case HOLOGRAMME -> "x,y,z"; case QUATRE -> "x,y,z,w"; default -> ""; }; }
    /** Seulement ce que l'appareil a : un micro, un gyroscope, une radio qui entend les téléphones à 10 m, la main qui le tient. */
    private static void sentir(Lieu c, JsonObject r) {
        JsonArray s = new JsonArray(); sonne = Math.min(100, sonne * .7 + 25 * bruits); secoue = Math.min(100, secoue * .7 + 34 * secousses); bruits = secousses = 0;
        boolean jeu = c.a != null && c.a.vitrine != null && c.a.vitrine.genre == JEU; if (jeu) s.add(liste("jeu", NidJeu.joie(c.nom))); int joueurs = jeu && NidJeu.joue(c.nom) ? 2 : 0;
        if (c.a != null && c.a.son) s.add(liste("son", (int) sonne)); if (c.a != null && c.a.mouvement) s.add(liste("mouvement", (int) secoue)); if (c.j != null) s.add(liste("personnes", 2));
        else if (c.a != null && c.a.radio) { int n = 0; for (ServerPlayer j : c.l.players()) if (telephone(j) && j.position().distanceToSqr(c.p) < 100) n++; s.add(liste("telephones", Math.min(100, n))); s.add(liste("personnes", Math.min(100, 2 * n + joueurs))); }
        r.add("sens", s);
    }
    static void entendre(BlockPos p, boolean son) { if (tic != null && avant != null && avant.blocs.contains(p)) if (son) bruits++; else secousses++; }

    // --- d'un univers à l'autre ----------------------------------------------------------------------------------------------------------------
    private static final Map<String, Deque<JsonObject>> COURRIER = new TreeMap<>(); private static final Set<String> TYPES = Set.of("fiche", "tic", "as-tu", "recu", "refus", "ici");
    /** Tic ne passe que si une porte est ouverte. Les questions et les réponses passent toujours, même scellé : c'est par elles qu'il n'y en a jamais deux. */
    private static boolean passe(Voisins.Voisin v, JsonObject m) { String t = Univers.texte(m, "t", ""); return TYPES.contains(t) && (!t.equals("tic") || v.passe() && Toile.passages(serveur).stream().anyMatch(p -> p.univers().equals(v.id))); }
    private static void envoyer(String univers, JsonObject m) {
        var v = Voisins.voisin(univers); byte[] b = m.toString().getBytes(StandardCharsets.UTF_8); if (v == null || !passe(v, m) || Univers.texte(m, "t", "").equals("tic") && !sur(univers) || b.length > Voisins.CORPS_MAX) { pasParti(univers, m); return; }
        Voisins.plusTard(() -> { try { if (Voisins.demander(v, "/nid", b).code() == 409) serveur.execute(() -> pasParti(univers, m)); } catch (ConnectException e) { serveur.execute(() -> pasParti(univers, m)); } catch (Exception e) { /* on ne sait pas : son nid redemandera */ } }, 0);
    }
    /** Certain qu'il n'est jamais arrivé : son nid le réveille tout de suite, et cette porte-là attend dix secondes. */
    private static void pasParti(String univers, JsonObject m) { if (!Univers.texte(m, "t", "").equals("tic")) return; JsonObject r = new JsonObject(); r.addProperty("t", "refus"); r.add("h", m.get("h")); deposer(univers, r); RATES.put(univers, System.currentTimeMillis() + 10_000); }
    private static final Map<String, Long> RATES = new HashMap<>();
    private static boolean deposer(String univers, JsonObject m) { var f = COURRIER.computeIfAbsent(univers, k -> new ArrayDeque<>()); if (f.size() >= 32) return false; f.add(m); return true; }
    static boolean recevoir(Voisins.Voisin v, JsonObject m) { boolean lui = Univers.texte(m, "t", "").equals("tic"); if (ecoute == null || !passe(v, m) || lui && (arret || !accueille && !chezNous())) return false; if (lui && tic == null && !route) maison = Univers.texte(m, "maison", ""); return deposer(v.id, m); }
    private static boolean chezNous() { return !apporte; }

    // --- où il a le droit d'aller ----------------------------------------------------------------------------------------------------------------
    /** Aucun univers venu du multivers au départ : quelqu'un d'ici dit oui, une fois. Ceux que l'hôte a réglés lui-même (voisins.json) sont les siens. Retenu avec leur clé : un autre qui prend le même nom n'en hérite pas. */
    private static Map<String, String> confiance; /** L'univers de sa maison, tant qu'il est notre invité : il rentre toujours. */ private static String maison;
    private static Path fichierConfiance() { return Path.of("nexus", "tic", "confiance.json"); }
    private static Map<String, String> confiance() { if (confiance == null) { confiance = new TreeMap<>(); try { if (Files.exists(fichierConfiance())) JsonParser.parseString(Files.readString(fichierConfiance())).getAsJsonObject().entrySet().forEach(e -> confiance.put(e.getKey(), e.getValue().getAsString())); } catch (IOException | RuntimeException e) { JOURNAL.warn("Confiance de Tic illisible : personne. {}", e.toString()); } } return confiance; }
    private static String maison() { if (maison == null) { maison = ""; if (apporte) try { if (Files.exists(garde())) maison = Univers.texte(JsonParser.parseString(Files.readString(garde())).getAsJsonObject(), "maison", ""); } catch (IOException | RuntimeException e) { /* personne n'est là */ } } return maison; }
    static boolean sur(String u) { var v = Voisins.voisin(u); return v != null && (v.cle == null || v.cle.equals(confiance().get(u)) || apporte && u.equals(maison())); }
    private static List<Toile.Passage> sortes(MinecraftServer s) { return Toile.passages(s).stream().filter(p -> sur(p.univers())).toList(); }
    /** null : fait. */
    static String confier(String u, boolean oui) {
        var v = Voisins.voisin(u); if (oui && v == null) return "Univers inconnu"; if (v != null && v.cle == null) return oui ? null : "Il est réglé dans voisins.json : c'est un des tiens"; var m = new TreeMap<>(confiance()); if (oui) m.put(u, v.cle); else if (m.remove(u) == null) return "Tic n'y allait déjà pas";
        JsonObject o = new JsonObject(); m.forEach(o::addProperty); try { Files.createDirectories(fichierConfiance().getParent()); Path t = fichierConfiance().resolveSibling("confiance.tmp"); Files.writeString(t, o.toString()); Files.move(t, fichierConfiance(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (IOException e) { return "Pas pu l'écrire : " + e.getMessage(); } confiance = m; return null;
    }

    // --- le montrer -------------------------------------------------------------------------------------------------------------------------
    private static final Set<UUID> VUS = new HashSet<>();
    private static void montrer(Lieu c) {
        var z = ecran == null ? null : ecran.v; Reseau.TicVu v = null; double loin = 0; JsonObject m = tic == null ? null : tic.montre;
        boolean dehors = c != null && c.dehors(); if (c != null && m != null && (c.j != null || z != null || dehors && Promeneur.entite() >= 0)) {
            String[] h = Univers.texte(m, "heure", "0:0").split(":"); int min = 0; try { min = Integer.parseInt(h[0]) % 24 * 60 + Integer.parseInt(h[1]) % 60; } catch (RuntimeException e) { /* pas d'heure */ }
            JsonObject p = m.has("pos") && m.get("pos").isJsonObject() ? m.getAsJsonObject("pos") : new JsonObject(); String al = m.has("allure") ? m.get("allure").toString() : "";
            int gros = m.has("gros") && m.get("gros").isJsonPrimitive() ? Math.clamp(m.get("gros").getAsInt(), 1000, 2500) : 1000, px = part(p, "x"), py = part(p, "y"), pz = part(p, "z");
            if (z != null && z.genre == QUATRE) { double k = pres4(part(p, "w")); px = (int) (500 + (px - 500) * k); py = (int) (500 + (py - 500) * k); pz = (int) (500 + (pz - 500) * k); gros = (int) (Math.min(gros, 1400) * k); }
            v = new Reseau.TicVu(dehors ? 4 : c.j != null ? 3 : c.t != null ? 2 : 1, z == null ? BlockPos.ZERO : z.pos, z == null || z.pose == null ? new Pose("nid", 0, 0, 0, 0) : z.pose, dehors ? Promeneur.entite() : c.t != null ? c.t.getId() : 0, z == null ? 0 : z.genre, min, m.has("sec") && m.get("sec").isJsonPrimitive() ? Math.floorMod(m.get("sec").getAsInt(), 60) : 0, court(Univers.texte(m, "humeur", "")), al.length() > 4096 ? "" : al, px, py, pz, gros, ecran == null || ecran.t == null ? Projection.Vue.RIEN : ecran.t.vue); loin = 64 * 64;
        }
        for (ServerPlayer j : serveur.getPlayerList().getPlayers()) { boolean le = v != null && (c.j != null ? c.j == j : j.level() == c.l && j.position().distanceToSqr(c.p) < loin) && j.connection.hasChannel(Reseau.TicVu.T); if (le) { PacketDistributor.sendToPlayer(j, v); VUS.add(j.getUUID()); } else if (VUS.remove(j.getUUID()) && j.connection.hasChannel(Reseau.TicVu.T)) PacketDistributor.sendToPlayer(j, Reseau.TicVu.RIEN); }
    }
    /** La quatrième direction, vue d'ici : plus il est près de nous dans celle-là, plus tout est grand. La même perspective que d'une boîte en volume à une feuille. */
    public static double pres4(int w) { return .45 + .75 * w / 1000; }
    /** Est-il sur cette pièce-là ? Sa place en ‰, sinon null. */
    static int[] ici(ServerLevel l, BlockPos p, Pose q) { if (tic == null || avant == null || ecran == null || avant.l != l || !ecran.v.pos.equals(p) || !q.equals(ecran.v.pose) || !tic.montre.has("pos") || !tic.montre.get("pos").isJsonObject()) return null; var o = tic.montre.getAsJsonObject("pos"); return new int[]{part(o, "x"), part(o, "y")}; }
    /** Le nom de l'appareil qui a cette pièce ; vide : aucun. */
    static String nom(ServerLevel l, BlockPos p, Pose q) { for (Lieu x : tous(l.getServer())) if (x.l == l && x.a != null && x.a.vitrine != null && x.a.vitrine.pos.equals(p) && q.equals(x.a.vitrine.pose)) return x.nom; return ""; }
    private static String court(String s) { return s.length() > 60 ? s.substring(0, 60) : s; }
    private static int part(JsonObject p, String k) { return (int) Math.clamp(Univers.nombre(p, k, 500, 1000), 0, 1000); }
    /** Le nid d'à côté s'est tu : on ne montre plus rien. */
    static void tour(MinecraftServer s) { NidJeu.tour(s); Promeneur.tour(s); if (s.getTickCount() % 40 == 31) eveiller(); if (tic != null && s.getTickCount() % 40 == 11 && System.currentTimeMillis() - dernier > 8000) { tic = null; Promeneur.partir(s, null); montrer(null); } }

    // --- dire où on en est --------------------------------------------------------------------------------------------------------------------
    static String etat() {
        if (ecoute == null) return "Pas de nid ici : Tic ne peut pas venir"; List<Lieu> t = tous(serveur); Set<Integer> n = Toile.dehors(); long r = t.stream().filter(x -> x.relie(n)).count(); boolean parle = System.currentTimeMillis() - dernier < 20_000;
        String ou = !parle ? apporte ? "Tic n'est pas ici" : "Le nid ne répond pas" : tic != null ? (tic.lieu.equals(DEHORS) ? "Tic se promène ici" : "Tic est ici") + (tic.lieu.isEmpty() ? "" : (tic.lieu.equals(DEHORS) ? "" : " : " + tic.lieu) + (avant == null ? "" : " (" + Univers.nomDe(Acces.nom(avant.l)) + " " + BlockPos.containing(avant.p).toShortString() + ")")) : chez != null ? dehors() : route ? "Tic dort ici : il attend la réponse de l'univers où il va" : apporte ? "Tic n'est pas ici" : !accueille ? "Cet univers ne reçoit pas Tic" : r > 0 || libre ? "Tic peut venir" : "Aucun chemin depuis le vrai internet";
        Set<String> p = new TreeSet<>(); for (var x : Toile.passages(serveur)) p.add(x.univers() + (sur(x.univers()) ? "" : " (il n'y va pas : /nexus tic confiance " + x.univers() + " oui)")); return ou + "\nAppareils à puce : " + t.size() + (apporte ? "" : ", reliés au vrai internet : " + r) + "\nPar les portes ouvertes : " + (p.isEmpty() ? "aucun univers" : String.join(", ", p));
    }
    private static String dehors() { String u = Univers.texte(chez, "univers", "?"); var v = Voisins.voisin(u); int s = (int) Univers.nombre(chez, "vu", 0, 1e9); String nom = "« " + (v == null || v.nom.isEmpty() ? Origine.court(u) : v.nom) + " »"; return chez.get("route").getAsBoolean() ? "Tic est entre ici et " + nom + " : on attend la réponse de là-bas" : "Tic est dans l'univers " + nom + (s < 180 ? "" : ", dernières nouvelles il y a " + (s < 7200 ? s / 60 + " min" : s / 3600 + " h")); }
    /** Clic droit sur un nid. */
    static void dire(ServerPlayer j, BlockPos p) {
        Lieu c = null; for (Lieu x : tous(j.server)) if (x.blocs.contains(p) && x.l == j.level()) c = x; Lieu q = c; var par = c == null ? null : MOYENS.get(c.nom); boolean la = c != null && tic != null && tic.lieu.equals(c.nom), net = c != null && !apporte && c.relie(Toile.dehors()), porte = c != null && Toile.passages(j.server).stream().anyMatch(x -> q.relie(x.reseaux()));
        String m = la ? "Tic est ici" : ecoute == null ? "Pas de nid ici" : chez != null ? dehors() : c == null || c.nets.isEmpty() ? "Pas de réseau : il faut un câble, ou une antenne pas trop loin" : net ? "Relié au vrai internet : Tic peut venir" : porte ? "Relié à une porte vers un autre univers : Tic peut passer" : "Relié : il manque une porte vers un autre univers" + (apporte ? "" : ", ou une grande antenne"); if (par != null) m += " · par " + String.join(", ", par); j.displayClientMessage(Component.literal(m).withColor(la || net || porte ? 0x46BE78 : 0xFF9A3D), true);
    }
    private static JsonObject rendu; /** Pour les bancs : une balle droit sur lui, comme avec le doigt. */
    static int essaiBalle() { if (ecran == null || avant == null || ecran.v.genre != JEU || !(avant.l.getBlockEntity(ecran.v.pos) instanceof CadreBE b) || !(b.trouver(ecran.v.pose) instanceof Posee p)) return 0; int[] t = ici(avant.l, ecran.v.pos, ecran.v.pose); if (t == null) return 0; NidJeu.lancer(avant.l, b, p, NidJeu.vers(t[0], t[1], t, false, avant.l.getGameTime()), avant.nom, 25); return 1; }
    /** Pour les bancs d'essai. */
    static String essai() { JsonObject o = new JsonObject(); o.addProperty("tic", tic == null ? "" : tic.lieu); o.addProperty("ici", tic != null); o.addProperty("demandes", demandes); if (Promeneur.la()) { o.addProperty("monde", Acces.nom(Promeneur.monde())); o.add("la", liste(Promeneur.ou().x, Promeneur.ou().y, Promeneur.ou().z)); o.addProperty("corps", Promeneur.entite()); } if (rendu != null) { if (rendu.has("moteur")) o.add("moteur", rendu.get("moteur")); o.add("axes", rendu.get("ecran")); o.add("sens", rendu.get("sens")); } if (tic != null) o.add("pos", tic.montre.get("pos")); if (ecran != null) { o.addProperty("ecran", ecran.v.genre); if (ecran.t != null && tic != null && tic.montre.has("pos") && tic.montre.get("pos").isJsonObject()) { var p = tic.montre.getAsJsonObject("pos"); var q = ecran.t.eclaire(part(p, "x"), part(p, "y")); if (q != null) { o.add("place", liste(q.p().x, q.p().y, q.p().z)); o.addProperty("cote", q.cote().getName()); } } } JsonArray a = new JsonArray(); Set<Integer> n = Toile.dehors(); for (Lieu x : tous(serveur)) { JsonObject y = new JsonObject(); y.addProperty("nom", x.nom); y.addProperty("net", x.relie(n)); y.addProperty("relie", !x.nets.isEmpty()); a.add(y); } o.add("lieux", a); return o.toString(); }
    /** Pour les essais du mod : les appareils d'un monde. */
    static List<Appareil> appareils(ServerLevel l) { return Machines.de(l).machines.stream().map(m -> m.appareil).filter(Objects::nonNull).toList(); }
    private Nid() {}
}
