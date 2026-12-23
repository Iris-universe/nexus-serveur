package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;

/**
 * Une machine, c'est ce qui est monté ensemble : un bion secteur lui donne le courant du câble, les autres bions disent ce qu'elle sait faire.
 * Rien ne tourne : elle est relue quand une de ses pièces change, puis elle vit dans la sauvegarde, même là où rien n'est chargé.
 */
public final class Machines extends SavedData {
    /** Ce qu'une pièce apporte, écrit par l'univers : `machine` dans son fichier. Watts pris ; portée d'une antenne en blocs, ce qu'elle gagne par mètre de haut, et son maximum ; hauteur qu'il faut à une passerelle. */
    record Role(boolean secteur, int watts, int portee, int parMetre, int max, boolean passerelle, int hauteur, boolean donnee, /** On y conçoit des bions ; ce que l'univers y met (Etabli). null : non. */ JsonObject etabli,
                /** Elle imprime (Imprimante) : descente seule en mm, travers en mm, ms par gramme. null : non. */ int[] tete, /** Un portique : largeur, profondeur, hauteur parcourues, en mm. */ int[] axes, boolean plateau, /** Grammes de filament au plus. */ int bobine, /** Un fer à souder (Brasage). null : non. */ Brasage.Fer fer, /** Dixièmes de gramme d'étain au plus. */ int etain, /** Une plaque de cuivre : une fraise y taille un circuit. */ boolean cuivre, /** Un bout de ligne de fabrication (Chaine). null : non. */ Chaine.Bout bout) {
        static Role lire(JsonObject o) {
            JsonObject a = o.has("antenne") ? o.getAsJsonObject("antenne") : null, p = o.has("passerelle") ? o.getAsJsonObject("passerelle") : null; JsonObject t = o.has("tete") ? o.getAsJsonObject("tete") : null, x = o.has("portique") ? o.getAsJsonObject("portique") : null; int portee = a == null ? 0 : n(a, "portee", 48, 1, 512);
            return new Role(vrai(o, "secteur"), n(o, "watts", 0, 0, 1_000_000), portee, a == null ? 0 : n(a, "par-metre", 0, 0, 64), a == null ? 0 : n(a, "max", portee, portee, 512), p != null, p == null ? 0 : n(p, "hauteur", 0, 0, 256), vrai(o, "donnee"), o.has("etabli") ? Etabli.verifier(o.getAsJsonObject("etabli")) : null,
                t == null ? null : new int[]{n(t, "course", 256, 16, 2048), n(t, "travers", 128, 16, 1024), t.has("ms-par-mm") ? n(t, "ms-par-mm", 50, 1, 10_000) : n(t, "ms-par-gramme", 500, 10, 10_000), t.has("ms-par-mm") ? 1 : 0}, x == null ? null : new int[]{n(x, "largeur", 256, 16, 1024), n(x, "profondeur", 256, 16, 1024), n(x, "hauteur", 256, 16, 1024)}, vrai(o, "plateau"), n(o, "bobine", 0, 0, 10_000), o.has("fer") ? Brasage.Fer.lire(o.getAsJsonObject("fer")) : null, n(o, "etain", 0, 0, 100_000), vrai(o, "cuivre"), Chaine.Bout.lire(o));
        }
        private static boolean vrai(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
        private static int n(JsonObject o, String k, int d, int min, int max) { int v = o.has(k) ? o.get(k).getAsInt() : d; if (v < min || v > max) throw new IllegalStateException("machine : " + k + " de " + min + " à " + max); return v; }
        boolean relais() { return portee > 0 || passerelle; }
        boolean bouton() { return secteur || relais() || donnee || etabli != null || imprime() || fer != null || bout != null && (regie() || bout.quoi().equals("caisse")); }
        boolean regie() { return bout != null && bout.regie(); }
        /** Un bout d'imprimante. */ boolean imprime() { return tete != null || axes != null || plateau || cuivre; }
        /** Sa tête porte une fraise : elle taille au lieu d'imprimer. */ boolean fraise() { return tete != null && tete[3] == 1; }
    }
    /** Une antenne, ou une passerelle (portée 0) : au plus une de chaque par bloc. */
    static final class Station {
        final BlockPos pos; final Vec3 p; final int portee; final boolean passerelle, ciel; final double hauteur; final int besoin; Machine m;
        Station(BlockPos pos, Vec3 p, int portee, boolean passerelle, double hauteur, int besoin, boolean ciel) { this.pos = pos; this.p = p; this.portee = portee; this.passerelle = passerelle; this.hauteur = hauteur; this.besoin = besoin; this.ciel = ciel; }
        /** Assez haute, à l'air libre : elle voit le vrai monde. */
        boolean ouverte() { return passerelle && ciel && hauteur >= besoin - .01; }
    }
    static final class Machine { final Set<BlockPos> blocs = new LinkedHashSet<>(), bornes = new LinkedHashSet<>(); final List<Station> stations = new ArrayList<>(); int watts; /** Ce qu'elle est pour Tic ; null : pas de puce. */ Nid.Appareil appareil; /** Sa ligne de fabrication, ou "" ; ce qu'elle prend est déjà dans watts. */ String ligne = ""; }
    /** Deux antennes : se voient-elles ? */
    record Paire(BlockPos a, BlockPos b) { static Paire de(BlockPos a, BlockPos b) { return a.asLong() < b.asLong() ? new Paire(a, b) : new Paire(b, a); } }

    final Set<Machine> machines = new LinkedHashSet<>(); private final Map<BlockPos, Set<Machine>> parBloc = new HashMap<>();
    /** Les blocs chargés qui ont un bion info. */ final Set<BlockPos> infos = new LinkedHashSet<>();
    private final Set<BlockPos> aRevoir = new LinkedHashSet<>(), attente = new LinkedHashSet<>();
    private final Map<Paire, Boolean> vues = new HashMap<>(); private final Set<Paire> aVoir = new LinkedHashSet<>(); private long demande;

    static Machines de(ServerLevel l) { return l.getDataStorage().computeIfAbsent(new Factory<>(Machines::new, Machines::lire), "nexus_machines"); }
    private static boolean suivi(Level l) { return l instanceof ServerLevel s && !Miroir.cache(Acces.nom(s)); }
    private static boolean aRole(CadreBE b) { for (Posee p : b.poses()) if (Univers.role(p.pose.id()) != null || Nid.utile(p.pose.id())) return true; return false; }

    // --- quand une pièce change -------------------------------------------------------------------------------------------------
    /** Une pièce posée ou retirée là. Un mur de cubions sans machine à côté ne coûte que sept regards. */
    static void change(CadreBE b) { if (!suivi(b.getLevel())) return; Machines m = de((ServerLevel) b.getLevel()); BlockPos p = b.getBlockPos(); if (aRole(b) || m.infos.contains(p) || m.touche(p)) m.aRevoir.add(p.immutable()); }
    /** Un bloc vient d'être chargé : ce qu'on savait de lui reste vrai. */
    static void charge(CadreBE b) { if (!suivi(b.getLevel()) || !aRole(b)) return; Machines m = de((ServerLevel) b.getLevel()); BlockPos p = b.getBlockPos().immutable(); if (!m.parBloc.containsKey(p) || m.infosDans(b) || m.parBloc.get(p).stream().allMatch(x -> x.appareil == null) && puceDans(b)) m.aRevoir.add(p); }
    private static boolean puceDans(CadreBE b) { for (Posee p : b.poses()) if (Nid.puce(p.pose.id()).puce()) return true; return false; }
    private boolean infosDans(CadreBE b) { for (Posee p : b.poses()) { Role r = Univers.role(p.pose.id()); if (r != null && r.donnee) return true; } return false; }
    /** Le bloc entier a disparu, quelle que soit la façon. */
    static void parti(ServerLevel l, BlockPos p) {
        if (!suivi(l)) return; Nid.changer(); Machines m = de(l); m.infos.remove(p); if (m.touche(p)) m.aRevoir.add(p.immutable());
        Courant c = Courant.de(l); var n = c.noeud(p); if (n != null && n.genre == Courant.Genre.CADRE) tomber(l, p, c.enlever(p));
    }
    private static void tomber(ServerLevel l, BlockPos p, int cables) { if (cables > 0 && l.isLoaded(p)) Block.popResource(l, p, new ItemStack(Registre.CABLE.get(), cables)); }
    private boolean touche(BlockPos p) { if (parBloc.isEmpty()) return false; if (parBloc.containsKey(p)) return true; for (Direction d : Direction.values()) if (parBloc.containsKey(p.relative(d))) return true; return false; }
    /** L'univers a changé de règles : tout est relu. */
    static void toutRevoir(net.minecraft.server.MinecraftServer s) { for (ServerLevel l : s.getAllLevels()) if (suivi(l)) { Machines m = de(l); m.aRevoir.addAll(m.parBloc.keySet()); m.aRevoir.addAll(m.infos); } }
    /** On regarde une antenne de près : le terrain a pu changer autour. */
    void revoir(BlockPos p) { aRevoir.add(p.immutable()); vues.keySet().removeIf(v -> v.a.equals(p) || v.b.equals(p)); setDirty(); Toile.changer(); }

    static void tour(ServerLevel l) {
        if (!suivi(l)) return; Machines m = de(l); long t = l.getGameTime(); if (!m.attente.isEmpty() && t % 100 == 0) { m.aRevoir.addAll(m.attente); m.attente.clear(); }
        if (!m.aRevoir.isEmpty()) m.relire(l); if (!m.aVoir.isEmpty()) m.regarder(l, t);
    }
    private void relire(ServerLevel l) {
        List<BlockPos> zones = List.copyOf(aRevoir); aRevoir.clear(); Set<Machine> vieilles = Collections.newSetFromMap(new IdentityHashMap<>()); Set<BlockPos> graines = new LinkedHashSet<>();
        for (BlockPos p : zones) {
            Set<Machine> ici = Collections.newSetFromMap(new IdentityHashMap<>()); ici.addAll(parBloc.getOrDefault(p, Set.of())); for (Direction d : Direction.values()) ici.addAll(parBloc.getOrDefault(p.relative(d), Set.of()));
            // un bout de la machine n'est pas chargé : on la relira entière, plus tard
            if (!l.isLoaded(p) || ici.stream().anyMatch(m -> m.blocs.stream().anyMatch(q -> !l.isLoaded(q)))) { attente.add(p); continue; }
            graines.add(p); for (Machine m : ici) { vieilles.add(m); graines.addAll(m.blocs); }
        }
        if (graines.isEmpty()) return; Set<BlockPos> bornes = new LinkedHashSet<>(); boolean reseau = false; for (Machine m : vieilles) { bornes.addAll(m.bornes); reseau |= !m.stations.isEmpty(); oublier(m); }
        Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BlockPos p : graines) {
            infos.remove(p); if (!(l.getBlockEntity(p) instanceof CadreBE b)) continue; if (infosDans(b)) infos.add(p);
            for (Posee x : b.poses()) { Role r = Univers.role(x.pose.id()); if ((r == null || !r.secteur && !r.relais() && !r.regie()) && !Nid.puce(x.pose.id()).puce() || vus.contains(x)) continue; List<CadreBE.Noeud> g = b.relies(x); for (var n : g) vus.add(n.p()); Machine m = monter(l, g); String k = Chaine.lire(l, g); if (k != null) { m.ligne = k; m.watts += Chaine.watts(l, k); } retenir(m); bornes.addAll(m.bornes); reseau |= !m.stations.isEmpty(); }
        }
        // le courant suit : une prise de plus, une de moins, ou d'autres watts
        Courant c = Courant.de(l);
        for (BlockPos p : bornes) {
            double w = 0; boolean la = false; for (Machine m : parBloc.getOrDefault(p, Set.of())) if (m.bornes.contains(p)) { la = true; w += m.watts / (double) m.bornes.size(); }
            if (!la) { var n = c.noeud(p); if (n != null && n.genre == Courant.Genre.CADRE) tomber(l, p, c.enlever(p)); continue; }
            var n = c.poser(p, Courant.Genre.CADRE); if (n.watts != w) { n.watts = w; c.toucher(n); }
        }
        Chaine.verifier(l, graines); setDirty(); Nid.changer(); if (reseau || !bornes.isEmpty()) Toile.changer();
    }
    private void retenir(Machine m) { machines.add(m); for (BlockPos p : m.blocs) parBloc.computeIfAbsent(p, k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(m); }
    private void oublier(Machine m) { machines.remove(m); for (BlockPos p : m.blocs) { var s = parBloc.get(p); if (s != null && s.remove(m) && s.isEmpty()) parBloc.remove(p); } }
    private static Machine monter(ServerLevel l, List<CadreBE.Noeud> g) {
        Machine m = new Machine(); double bas = Double.MAX_VALUE; for (var n : g) { BlockPos p = n.be().getBlockPos(); m.blocs.add(p.immutable()); bas = Math.min(bas, p.getY() + n.p().pose.boite().minY); }
        boolean imprime = g.stream().anyMatch(n -> n.p().reglage.contains("imp"));   // une imprimante au repos ne prend rien
        Map<BlockPos, Station> antennes = new LinkedHashMap<>(), portes = new LinkedHashMap<>();
        for (var n : g) {
            Role r = Univers.role(n.p().pose.id()); if (r == null) continue; BlockPos p = n.be().getBlockPos().immutable(); m.watts = Math.min(100_000_000, m.watts + (r.bout != null || r.imprime() && !imprime || r.fer != null && !n.p().reglage.getBoolean("chaud") ? 0 : r.watts)); if (r.secteur) m.bornes.add(p); if (!r.relais()) continue;
            Vec3 v = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(p)); double h = v.y - bas; boolean ciel = ciel(l, p); Map<BlockPos, Station> ou = r.passerelle ? portes : antennes;
            Station s = new Station(p, v, r.passerelle ? 0 : (int) Math.min(r.max, r.portee + r.parMetre * Math.floor(h)), r.passerelle, h, r.hauteur, ciel), la = ou.get(p); if (la == null || s.portee > la.portee) ou.put(p, s);
        }
        m.stations.addAll(antennes.values()); m.stations.addAll(portes.values()); for (Station s : m.stations) s.m = m; m.appareil = Nid.monter(g); return m;
    }
    private Machine ligne(BlockPos p, String cle) { for (Machine m : parBloc.getOrDefault(p, Set.of())) if (m.ligne.equals(cle)) return m; return null; }
    /** Les lignes de fabrication dont une prise est là. */
    List<String> lignes(BlockPos p) { List<String> r = new ArrayList<>(); for (Machine m : parBloc.getOrDefault(p, Set.of())) if (!m.ligne.isEmpty() && m.bornes.contains(p)) r.add(m.ligne); return r; }
    static boolean alimentee(ServerLevel l, BlockPos p, String ligne) { Machine m = de(l).ligne(p, ligne); return m != null && circuit(Courant.de(l), m) != null; }
    /** Une ligne se met au travail ou se repose : tant de watts en plus ou en moins. */
    static void demander(ServerLevel l, BlockPos p, String ligne, int plus) { Machines o = de(l); Machine m = o.ligne(p, ligne); if (m == null) return; m.watts += plus; Courant c = Courant.de(l); for (BlockPos q : m.bornes) { var n = c.noeud(q); if (n != null) { n.watts = Math.max(0, n.watts + plus / (double) m.bornes.size()); c.toucher(n); } } o.setDirty(); }
    /** Le circuit qui la nourrit en ce moment, ou null : pas de prise, pas de courant, ou disjoncté. */
    static Courant.Circuit circuit(Courant c, Machine m) { for (BlockPos p : m.bornes) { var n = c.noeud(p); if (n != null && n.circuit.courant) return n.circuit; } return null; }

    // --- à vue --------------------------------------------------------------------------------------------------------------------
    /** Se voient-elles ? null : on ne sait pas encore, on va regarder, sans jamais attendre le terrain. */
    Boolean voit(Station a, Station b) { Paire k = Paire.de(a.pos, b.pos); Boolean v = vues.get(k); if (v == null && aVoir.size() < 256) aVoir.add(k); return v; }
    private Station antenne(BlockPos p) { for (Machine m : parBloc.getOrDefault(p, Set.of())) for (Station s : m.stations) if (s.portee > 0 && s.pos.equals(p)) return s; return null; }
    private void regarder(ServerLevel l, long t) {
        Paire k = aVoir.iterator().next(); Station a = antenne(k.a), b = antenne(k.b); if (a == null || b == null) { aVoir.remove(k); return; }
        Set<ChunkPos> c = new LinkedHashSet<>(); double n = Math.max(1, a.p.distanceTo(b.p) / 4); for (int i = 0; i <= n + 1; i++) c.add(new ChunkPos(BlockPos.containing(a.p.lerp(b.p, Math.min(1, i / n))))); boolean pret = true, redire = t >= demande;
        for (ChunkPos q : c) { if (redire) l.getChunkSource().addRegionTicket(TicketType.PORTAL, q, 1, q.getWorldPosition()); pret &= l.getChunkSource().getChunkNow(q.x, q.z) != null; } if (redire) demande = t + 100;
        if (!pret) return; aVoir.remove(k); demande = 0; vues.put(k, degage(l, a.p, b.p)); vues.keySet().removeIf(v -> !parBloc.containsKey(v.a) || !parBloc.containsKey(v.b)); setDirty(); Toile.changer();
    }
    /** Rien d'opaque au-dessus, jusqu'en haut : lu sur les blocs, la lumière arrive en retard. */
    static boolean ciel(ServerLevel l, BlockPos p) { if (!l.dimensionType().hasSkyLight()) return false; var c = l.getChunk(p.getX() >> 4, p.getZ() >> 4); int haut = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()); for (var q = p.mutable().move(Direction.UP); q.getY() < haut; q.move(Direction.UP)) if (c.getBlockState(q).canOcclude()) return false; return true; }
    /** Rien d'opaque sur la ligne. Le verre, les feuilles et les machines laissent passer. */
    static boolean degage(ServerLevel l, Vec3 a, Vec3 b) { return BlockGetter.traverseBlocks(a, b, l, (w, p) -> { var c = w.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4); return c == null || !c.getBlockState(p).canOcclude() ? null : false; }, w -> true); }

    // --- garder -------------------------------------------------------------------------------------------------------------------------
    private static long[] longs(Collection<BlockPos> l) { return l.stream().mapToLong(BlockPos::asLong).toArray(); }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag(), v = new ListTag();
        for (Machine m : machines) {
            CompoundTag x = new CompoundTag(); x.putLongArray("blocs", longs(m.blocs)); x.putLongArray("bornes", longs(m.bornes)); x.putInt("w", m.watts); ListTag s = new ListTag();
            for (Station a : m.stations) { CompoundTag y = new CompoundTag(); y.putLong("p", a.pos.asLong()); y.putDouble("x", a.p.x); y.putDouble("y", a.p.y); y.putDouble("z", a.p.z); y.putInt("portee", a.portee); y.putBoolean("passerelle", a.passerelle); y.putDouble("h", a.hauteur); y.putInt("besoin", a.besoin); y.putBoolean("ciel", a.ciel); s.add(y); }
            x.put("stations", s); if (!m.ligne.isEmpty()) x.putString("ligne", m.ligne); if (m.appareil != null) x.put("puce", m.appareil.ecrire()); l.add(x);
        }
        vues.forEach((k, ok) -> { CompoundTag x = new CompoundTag(); x.putLongArray("p", new long[]{k.a.asLong(), k.b.asLong()}); x.putBoolean("ok", ok); v.add(x); });
        t.put("machines", l); t.put("vues", v); if (!attente.isEmpty()) t.putLongArray("attente", longs(attente)); return t;
    }
    private static Machines lire(CompoundTag t, HolderLookup.Provider r) {
        Machines o = new Machines();
        for (Tag g : t.getList("machines", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) g; Machine m = new Machine(); for (long p : x.getLongArray("blocs")) m.blocs.add(BlockPos.of(p)); for (long p : x.getLongArray("bornes")) m.bornes.add(BlockPos.of(p)); m.watts = x.getInt("w"); m.ligne = x.getString("ligne");
            for (Tag h : x.getList("stations", Tag.TAG_COMPOUND)) { CompoundTag y = (CompoundTag) h; Station s = new Station(BlockPos.of(y.getLong("p")), new Vec3(y.getDouble("x"), y.getDouble("y"), y.getDouble("z")), y.getInt("portee"), y.getBoolean("passerelle"), y.getDouble("h"), y.getInt("besoin"), y.getBoolean("ciel")); s.m = m; m.stations.add(s); }
            if (x.contains("puce")) m.appareil = Nid.Appareil.lire(x.getCompound("puce")); o.retenir(m);
        }
        for (Tag g : t.getList("vues", Tag.TAG_COMPOUND)) { long[] p = ((CompoundTag) g).getLongArray("p"); if (p.length == 2) o.vues.put(new Paire(BlockPos.of(p[0]), BlockPos.of(p[1])), ((CompoundTag) g).getBoolean("ok")); }
        for (long p : t.getLongArray("attente")) o.attente.add(BlockPos.of(p)); return o;
    }
}
