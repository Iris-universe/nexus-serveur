package nexus;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Le réseau du jeu : les antennes qui ont du courant, reliées à vue, par câble, ou par une porte ouverte entre deux mondes.
 * Refait seulement quand quelque chose change (une pièce, le courant, une porte). Une grande antenne quelque part, et tout ce réseau a le vrai internet.
 * `chemin` est la prise pour le reste du mod : est-ce couvert ici, par quel réseau, et va-t-il jusqu'au vrai monde ?
 */
public final class Toile {
    /** @param reseau deux endroits au même numéro se parlent ; il change quand la toile change, donc on ne le garde pas @param barres de 0 (rien) à 4 */
    public record Chemin(int reseau, int barres, boolean internet) {}
    static final Chemin RIEN = new Chemin(-1, 0, false);
    record Relais(ServerLevel l, Machines.Station s, int reseau) {}
    private static List<Relais> relais = List.of(); private static final Map<Integer, Boolean> NET = new HashMap<>(), NET_ICI = new HashMap<>();
    private static final int RELAIS_MAX = 1024;
    private static volatile boolean sale = true;
    static void changer() { sale = true; }
    static void vider() { relais = List.of(); NET.clear(); NET_ICI.clear(); CABLES.clear(); PORTES.clear(); LOIN.clear(); sorties = List.of(); TEXTOS.clear(); VUS.clear(); sale = true; telephones = 0; numero = 0; fait = 0; }

    static Chemin chemin(ServerLevel l, Vec3 v) {
        Relais m = null; double dm = 0; for (Relais r : relais) if (r.l == l && r.s.portee > 0) { double d = 1 - r.s.p.distanceTo(v) / r.s.portee; if (d >= 0 && (m == null || (d > dm ? !net(m) || net(r) : !net(m) && net(r)))) { m = r; dm = d; } }
        return m == null ? RIEN : new Chemin(m.reseau, Math.clamp((int) (dm * 5) + 1, 1, 4), net(m));
    }
    /** Le réseau de l'antenne posée là, ou -1 si elle ne marche pas. */
    static int reseau(ServerLevel l, BlockPos p) { for (Relais r : relais) if (r.l == l && r.s.portee > 0 && r.s.pos.equals(p)) return r.reseau; return -1; }
    private static boolean net(Relais r) { return NET.getOrDefault(r.reseau, false); }
    private static Set<Integer> autour(List<Relais> l, ServerLevel w, Vec3 v) { Set<Integer> s = new TreeSet<>(); for (int i = 0; i < l.size(); i++) if (l.get(i).l == w && l.get(i).s.portee > 0 && l.get(i).s.p.distanceTo(v) <= l.get(i).s.portee) s.add(i); return s; }

    /** Pour les nids : par quel réseau passe ce câble (-1 : aucun relais dessus), les réseaux d'une grande antenne d'ICI, et les portes ouvertes vers une autre machine. */
    private static final Map<Courant.Circuit, Integer> CABLES = new IdentityHashMap<>();
    static int parCable(Courant.Circuit c) { return CABLES.getOrDefault(c, -1); }
    static Set<Integer> dehors() { return NET_ICI.keySet(); }
    record Passage(String univers, Set<Integer> reseaux, ResourceKey<Level> monde, Vec3 ici) {}
    /** Sans antenne près d'elle, une porte n'a pas de réseau : elle reste un passage. */
    static List<Passage> passages(MinecraftServer s) { long t = System.currentTimeMillis(); List<Passage> l = new ArrayList<>(); for (var e : LOIN.entrySet()) { Loin x = e.getValue(); if (x.fin <= t || x.vu < 0 || sorties.stream().noneMatch(y -> y.paire.equals(e.getKey()))) continue; var v = Voisins.voisin(x.univers); if (v == null || !v.passe()) continue; l.add(new Passage(x.univers, reseaux(s.getLevel(x.monde), x.ici), x.monde, x.ici)); } return l; }

    // --- la toile ------------------------------------------------------------------------------------------------------------------
    private static int tete(int[] u, int i) { while (u[i] != i) i = u[i] = u[u[i]]; return i; }
    private static void unir(int[] u, Collection<Integer> l) { Integer un = null; for (int i : l) if (un == null) un = i; else u[tete(u, i)] = tete(u, un); }
    /** Une porte ouverte vers une autre machine. */
    private record Sortie(ServerLevel l, Vec3 ici, Adresse vers, UUID paire) {}
    private static List<Sortie> sorties = List.of();
    private static void refaire(MinecraftServer s) {
        sale = false; List<Relais> l = new ArrayList<>(); List<Courant.Circuit> c = new ArrayList<>();
        for (ServerLevel w : s.getAllLevels()) { if (Miroir.cache(Acces.nom(w))) continue; Courant k = Courant.de(w); for (var m : Machines.de(w).machines) { if (m.stations.isEmpty()) continue; var x = Machines.circuit(k, m); if (x != null) for (var a : m.stations) { l.add(new Relais(w, a, l.size())); c.add(x); } } }
        if (l.size() > RELAIS_MAX) { l.subList(RELAIS_MAX, l.size()).clear(); c.subList(RELAIS_MAX, c.size()).clear(); } int n = l.size(); int[] u = new int[n]; for (int i = 0; i < n; i++) u[i] = i;
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
            Relais a = l.get(i), b = l.get(j); if (a.l != b.l) continue; if (c.get(i) == c.get(j)) { unir(u, List.of(i, j)); continue; } // montées ensemble, ou sur le même réseau électrique : le câble porte aussi le réseau
            if (a.s.portee == 0 || b.s.portee == 0 || a.s.p.distanceTo(b.s.p) > a.s.portee + b.s.portee) continue; if (Boolean.TRUE.equals(Machines.de(a.l).voit(a.s, b.s))) unir(u, List.of(i, j));
        }
        List<Sortie> dehors = new ArrayList<>();
        for (ServerLevel w : s.getAllLevels()) for (var q : Courant.de(w).portails.values()) if (q.portail.ouvert() && q.circuit.courant) porte(s, l, u, dehors, w, q.portail.cadre.pied(), q.portail.vers, q.portail.paire);
        PORTES.removeIf(p -> p.isRemoved() || p.vers() == null); for (Porte p : PORTES) if (p.ouverte()) porte(s, l, u, dehors, (ServerLevel) p.level(), p.position(), p.vers(), p.paire());
        sorties = List.copyOf(dehors); List<Relais> f = new ArrayList<>(); NET.clear(); NET_ICI.clear();
        for (int i = 0; i < n; i++) { int r = tete(u, i); f.add(new Relais(l.get(i).l, l.get(i).s, r)); if (l.get(i).s.ouverte()) { NET.put(r, true); NET_ICI.put(r, true); } } relais = f; CABLES.clear(); for (int i = 0; i < n; i++) CABLES.put(c.get(i), tete(u, i)); Nid.changer();
        long t = System.currentTimeMillis(); for (Loin x : LOIN.values()) if (x.net && x.fin > t) for (int i : autour(f, s.getLevel(x.monde), x.ici)) NET.put(f.get(i).reseau, true);
        evaluer(s);
    }
    private static void porte(MinecraftServer s, List<Relais> l, int[] u, List<Sortie> dehors, ServerLevel w, Vec3 ici, Adresse vers, UUID paire) {
        if (!vers.ici()) { if (paire != null) dehors.add(new Sortie(w, ici, vers, paire)); return; } Set<Integer> a = autour(l, w, ici); if (a.isEmpty()) return;
        ServerLevel la = s.getLevel(vers.cle()); if (la == null) return; Set<Integer> b; if (vers.y() > Adresse.SURFACE + 1) b = autour(l, la, new Vec3(vers.x(), vers.y(), vers.z()));
        else { b = new TreeSet<>(); for (int i = 0; i < l.size(); i++) { var x = l.get(i); if (x.l == la && x.s.portee > 0 && Math.hypot(x.s.p.x - vers.x(), x.s.p.z - vers.z()) <= x.s.portee) b.add(i); } }
        if (b.isEmpty()) return; List<Integer> tous = new ArrayList<>(a); tous.addAll(b); unir(u, tous);
    }
    /** Les portes de tablette ouvertes et chargées ; un portail électrique, lui, est connu par son cadre. */
    private static final Set<Porte> PORTES = Collections.newSetFromMap(new IdentityHashMap<>());
    static void porte(Porte p) { if (PORTES.add(p)) sale = true; }

    private static int fait;
    static void tour(MinecraftServer s) {
        int t = s.getTickCount(); if (sale && t - fait >= 4) { fait = t; refaire(s); } if (t % 20 != 7) return; long ms = System.currentTimeMillis();
        if (LOIN.values().removeIf(x -> x.fin < ms)) sale = true; if (t % 400 == 7) evaluer(s);   // l'heure avance toute seule
        if (enLigne || telephones > ms) Internet.tour(() -> s.execute(() -> evaluer(s))); if (t % 100 == 7) for (Sortie x : sorties) parler(s, x);
    }

    // --- les bions info ------------------------------------------------------------------------------------------------------------------
    /** Quelqu'un s'en sert en ce moment : un bion info couvert, ou un téléphone ouvert il y a moins d'une minute. */
    private static boolean enLigne; private static volatile long telephones;
    public static final List<String> SENS = List.of("≥", "≤", "=");
    static boolean vrai(net.minecraft.nbt.CompoundTag r) {
        var v = Internet.valeur(r.getString("donnee")); if (v == null || Double.isNaN(v.nombre())) return false; double x = r.getDouble("seuil"); return switch (r.getInt("sens")) { case 1 -> v.nombre() <= x; case 2 -> Math.abs(v.nombre() - x) < 1e-6; default -> v.nombre() >= x; };
    }
    /** Chaque bion info suit sa donnée : vraie, il allume ce qui le touche ; fausse, inconnue ou sans vrai internet, il l'éteint. */
    static void evaluer(MinecraftServer s) {
        enLigne = false;
        for (ServerLevel l : s.getAllLevels()) { if (Miroir.cache(Acces.nom(l))) continue; for (BlockPos p : List.copyOf(Machines.de(l).infos)) {
            if (!l.isLoaded(p) || !(l.getBlockEntity(p) instanceof CadreBE b)) continue;
            for (Posee x : List.copyOf(b.poses())) { var r = Univers.role(x.pose.id()); if (r == null || !r.donnee() || x.reglage.getString("donnee").isEmpty()) continue; boolean net = chemin(l, x.pose.boite().getCenter().add(Vec3.atLowerCornerOf(p))).internet; enLigne |= net; boolean v = net && vrai(x.reglage); if (x.bascule != v) b.basculerVers(x, v); }
        } }
    }
    static void montrerInfo(ServerPlayer j, BlockPos p, Posee x, boolean ouvre) {
        Chemin c = chemin(j.serverLevel(), x.pose.boite().getCenter().add(Vec3.atLowerCornerOf(p))); if (c.internet) telephones = System.currentTimeMillis() + 60_000;
        PacketDistributor.sendToPlayer(j, new nexus.Reseau.InfoVu(ouvre, p, x.pose, donnees(c.internet), x.reglage.getString("donnee"), x.reglage.getInt("sens"), x.reglage.getDouble("seuil"), c.barres, c.internet, x.bascule));
    }
    static void regler(ServerPlayer j, nexus.Reseau.InfoRegle g) {
        var l = j.serverLevel(); if (!j.mayBuild() || !l.isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 2) || !l.mayInteract(j, g.pos()) || Deplacement.verrou(l, g.pos()) || !(l.getBlockEntity(g.pos()) instanceof CadreBE b)) return;
        Posee x = b.trouver(g.pose()); var r = x == null ? null : Univers.role(x.pose.id()); if (r == null || !r.donnee()) return;
        if (g.sens() >= 0) { if (!Internet.toutes().containsKey(g.donnee()) || g.sens() >= SENS.size() || !Double.isFinite(g.seuil()) || Math.abs(g.seuil()) > 1e9) return; x.reglage.putString("donnee", g.donnee()); x.reglage.putInt("sens", g.sens()); x.reglage.putDouble("seuil", g.seuil()); b.setChanged(); evaluer(j.server); }
        montrerInfo(j, g.pos(), x, false);
    }
    private static List<nexus.Reseau.DonneeVue> donnees(boolean net) {
        List<nexus.Reseau.DonneeVue> l = new ArrayList<>(); long t = System.currentTimeMillis(); Internet.toutes().forEach((k, d) -> { var v = net ? Internet.valeur(k) : null; l.add(new nexus.Reseau.DonneeVue(k, d.nom(), v == null ? "" : v.texte(), v == null || Double.isNaN(v.nombre()) ? 0 : v.nombre(), v != null && !Double.isNaN(v.nombre()), v == null ? -1 : (int) ((t - v.quand()) / 1000))); }); return l;
    }
    /** L'état d'une antenne ou d'une passerelle. */
    static void montrerAntenne(ServerPlayer j, BlockPos p, boolean passerelle) {
        ServerLevel l = j.serverLevel(); Machines m = Machines.de(l); Machines.Station s = null; for (var x : m.machines) for (var a : x.stations) if (a.pos.equals(p) && a.passerelle == passerelle) s = a; if (s == null) return;
        Relais r = null; for (Relais x : relais) if (x.s == s) r = x; int n = 0; if (r != null) for (Relais x : relais) if (x != r && x.reseau == r.reseau && x.s.portee > 0) n++;
        PacketDistributor.sendToPlayer(j, new nexus.Reseau.AntenneVu(p, passerelle, s.m.noeuds.isEmpty() ? 1 : r == null ? 2 : 0, s.m.watts, s.portee, (int) (s.hauteur * 10), s.besoin, s.ciel, n, r != null && net(r)));
    }

    // --- le téléphone ------------------------------------------------------------------------------------------------------------------------
    /** Un message du réseau : lu partout où ce réseau arrive. Gardé en mémoire seulement. */
    private record Texto(long n, String origine, String de, UUID qui, String univers, String texte, long quand, ResourceKey<Level> monde, Vec3 ou) {}
    private static final ArrayDeque<Texto> TEXTOS = new ArrayDeque<>(); private static final int GARDES = 60, LONG = 120; private static long numero; private static final Map<UUID, long[]> VUS = new HashMap<>();
    /** Un numéro qui monte toujours, même après un redémarrage : l'autre univers sait ce qu'il a déjà lu. */
    private static long suivant() { return numero = Math.max(numero + 1, System.currentTimeMillis()); }
    private static boolean telephone(ServerPlayer j) { return j.isHolding(x -> x.getItem() instanceof TelephoneItem); }
    static void geste(ServerPlayer j, nexus.Reseau.NetGeste g) {
        if (!telephone(j)) return; long t = System.currentTimeMillis(); long[] v = VUS.computeIfAbsent(j.getUUID(), k -> new long[2]); if (t - v[g.quoi() == 2 ? 1 : 0] < (g.quoi() == 2 ? 1000 : 150)) return; v[g.quoi() == 2 ? 1 : 0] = t;
        Chemin c = chemin(j.serverLevel(), j.getEyePosition());
        if (g.quoi() == 2 && c.barres > 0) { String s = Internet.propre(g.texte(), LONG); if (!s.isEmpty()) recevoir(j.server, new Texto(suivant(), "", j.getScoreboardName(), j.getUUID(), "", s, t, j.level().dimension(), j.getEyePosition())); }
        if (g.quoi() == 3 && c.barres > 0 && j.mayBuild()) { ServerLevel l = j.server.getLevel(g.ou().dimension()); BlockPos p = g.ou().pos(); if (l != null && l.isLoaded(p) && l.mayInteract(j, p) && !Deplacement.verrou(l, p) && l.getBlockEntity(p) instanceof CadreBE b && chemin(l, Vec3.atCenterOf(p)).reseau == c.reseau) for (Posee x : b.poses()) if (x.pose.id().equals("bion_radio")) { b.basculer(x); break; } }
        montrer(j, c, g.quoi() != 0, t);
    }
    private static void montrer(ServerPlayer j, Chemin c, boolean tout, long t) {
        var r = Internet.regle; if (!tout) { PacketDistributor.sendToPlayer(j, new nexus.Reseau.NetVu(false, c.barres, c.internet, r.partout(), "", "", "", List.of(), List.of(), List.of())); return; }
        if (c.internet) telephones = t + 60_000; List<nexus.Reseau.TextoVu> x = new ArrayList<>(); List<nexus.Reseau.AppareilVu> a = new ArrayList<>();
        if (c.barres > 0) {
            for (Texto m : TEXTOS) if (lu(j.server, m, c.reseau)) x.add(new nexus.Reseau.TextoVu(m.n, m.univers.isEmpty() ? m.de : m.de + " · " + m.univers, m.texte, (int) ((t - m.quand) / 1000), m.qui.equals(j.getUUID())));
            Radio.partout((l, b) -> { if (a.size() < 24 && chemin(l, Vec3.atCenterOf(b.getBlockPos())).reseau == c.reseau) a.add(new nexus.Reseau.AppareilVu(GlobalPos.of(l.dimension(), b.getBlockPos()), Univers.nomDe(Acces.nom(l)), b.poses().stream().anyMatch(q -> q.on && q.pose.id().equals("bion_radio")))); }, j.server);
        }
        PacketDistributor.sendToPlayer(j, new nexus.Reseau.NetVu(true, c.barres, c.internet, r.partout(), Univers.id(), r.pageNom(), r.page(), donnees(c.internet), x, a));
    }
    private static boolean lu(MinecraftServer s, Texto m, int reseau) { ServerLevel l = s.getLevel(m.monde); return l != null && chemin(l, m.ou).reseau == reseau; }
    /** Il arrive : les téléphones couverts vibrent. */
    private static void recevoir(MinecraftServer s, Texto m) {
        TEXTOS.addLast(m); while (TEXTOS.size() > GARDES) TEXTOS.removeFirst(); ServerLevel de = s.getLevel(m.monde); if (de == null) return; int r = chemin(de, m.ou).reseau; if (r < 0) return;
        for (ServerPlayer j : s.getPlayerList().getPlayers()) if (!j.getUUID().equals(m.qui) && j.getInventory().contains(x -> x.getItem() instanceof TelephoneItem) && chemin(j.serverLevel(), j.getEyePosition()).reseau == r) { j.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, .4f, 1.6f); j.displayClientMessage(Component.literal(m.de + " : " + m.texte), true); }
    }

    // --- d'une machine à l'autre, par une porte ouverte --------------------------------------------------------------------------------------------
    /** Ce que dit l'univers de l'autre côté d'une porte : a-t-il lui-même le vrai internet ? Jamais ce qu'il tient d'un troisième : pas de rond sans fin. `vu` : son dernier message reçu ici ; `sonVu` : le dernier des nôtres qu'il a. Au premier contact on part de maintenant, sans l'historique. */
    private static final class Loin { final String univers; final ResourceKey<Level> monde; final Vec3 ici; boolean net; long fin, vu = -1, sonVu = -1; Loin(String u, ResourceKey<Level> m, Vec3 v) { univers = u; monde = m; ici = v; fin = System.currentTimeMillis() + BAIL; } }
    private static final Map<UUID, Loin> LOIN = new ConcurrentHashMap<>(); private static final int PORTES_MAX = 64, BAIL = 15_000;
    private static Set<Integer> reseaux(ServerLevel l, Vec3 v) { Set<Integer> r = new HashSet<>(); if (l != null) for (int i : autour(relais, l, v)) r.add(relais.get(i).reseau); return r; }
    /** Notre moitié : le vrai internet d'ici, et les messages écrits ici que l'autre n'a pas encore. */
    private static JsonObject moitie(MinecraftServer s, ServerLevel l, Vec3 v, Loin y) {
        Set<Integer> r = reseaux(l, v); JsonObject o = new JsonObject(); o.addProperty("net", r.stream().anyMatch(NET_ICI::containsKey)); JsonArray a = new JsonArray(); o.addProperty("vu", y.vu); o.addProperty("dernier", numero);
        for (Texto m : TEXTOS) if (y.sonVu >= 0 && m.univers.isEmpty() && m.n > y.sonVu && a.size() < 10 && r.stream().anyMatch(k -> lu(s, m, k))) { JsonObject x = new JsonObject(); x.addProperty("n", m.n); x.addProperty("de", m.de); x.addProperty("texte", m.texte); a.add(x); }
        o.add("textos", a); return o;
    }
    private static void ecouter(MinecraftServer s, Loin x, JsonObject o, String univers) {
        boolean n = o.has("net") && o.get("net").getAsBoolean(); if (x.net != n) sale = true; x.net = n; x.fin = System.currentTimeMillis() + BAIL; int k = 0; x.sonVu = o.get("vu").getAsLong(); if (x.sonVu < 0) x.sonVu = numero; if (x.vu < 0) { x.vu = o.get("dernier").getAsLong(); return; }
        for (JsonElement e : Univers.liste(o, "textos")) { if (k++ >= 10) break; JsonObject m = e.getAsJsonObject(); long i = m.get("n").getAsLong(); if (i <= x.vu) continue; x.vu = i; String q = Internet.propre(m.get("de").getAsString(), 24), w = Internet.propre(m.get("texte").getAsString(), LONG); String cle = univers + "/" + i; if (!w.isEmpty() && !deja(s, cle, x)) recevoir(s, new Texto(suivant(), cle, q, new UUID(0, 0), univers, w, System.currentTimeMillis(), x.monde, x.ici)); }
    }
    /** Deux portes entre les deux mêmes univers : le même message arrive par les deux, on ne le garde qu'une fois. */
    private static boolean deja(MinecraftServer s, String cle, Loin x) { ServerLevel l = s.getLevel(x.monde); int r = l == null ? -1 : chemin(l, x.ici).reseau; for (Texto m : TEXTOS) if (m.origine.equals(cle) && lu(s, m, r)) return true; return false; }
    private static void parler(MinecraftServer s, Sortie p) {
        Voisins.Voisin v = Voisins.voisin(p.vers.univers()); if (v == null || !v.passe() || LOIN.size() >= PORTES_MAX && !LOIN.containsKey(p.paire)) return; Loin x = LOIN.computeIfAbsent(p.paire, k -> new Loin(v.id, p.l.dimension(), p.ici));
        JsonObject o = moitie(s, p.l, p.ici, x); o.addProperty("paire", p.paire.toString()); o.add("ou", Adresse.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, p.vers).getOrThrow());
        Voisins.plusTard(() -> { try { var r = Voisins.demander(v, "/toile", o.toString().getBytes(StandardCharsets.UTF_8)); if (r.code() != 200) { dire(r.code() + " " + r.texte()); return; } JsonObject q = JsonParser.parseString(r.texte()).getAsJsonObject(); s.execute(() -> ecouter(s, x, q, v.nom)); } catch (Exception e) { dire(e.toString()); /* il est éteint : son bail finit tout seul */ } }, 0);
    }
    private static void dire(String t) { if (System.getProperty("nexus.essai.voyage") != null) System.out.println("[nexus] toile : " + t); }
    /** L'autre nous parle : seulement par une porte vraiment ouverte entre nous. Sur le fil du serveur. */
    static JsonObject repondre(MinecraftServer s, Voisins.Voisin v, JsonObject o) {
        Adresse a = Adresse.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, o.get("ou")).getOrThrow(); UUID u = UUID.fromString(o.get("paire").getAsString()); ServerLevel l = a.bonne() ? s.getLevel(a.cle()) : null;
        if (l == null || !v.passe() || Miroir.cache(a.dimension()) || !Porte.tenue(u, l, a, v.id) || LOIN.size() >= PORTES_MAX && !LOIN.containsKey(u)) return null;
        Vec3 ici = a.y() > Adresse.SURFACE + 1 ? new Vec3(a.x(), a.y(), a.z()) : l.hasChunkAt(BlockPos.containing(a.x(), 0, a.z())) ? Porte.surface(l, a.x(), a.z()) : new Vec3(a.x(), l.getSeaLevel(), a.z());
        Loin x = LOIN.computeIfAbsent(u, k -> new Loin(v.id, l.dimension(), ici)); ecouter(s, x, o, v.nom); if (sale) refaire(s); return moitie(s, l, ici, x);
    }
    /** Pour les bancs d'essai : ce qu'un téléphone verrait là ; avec un texte, il l'envoie d'abord. */
    static String essai(ServerLevel l, BlockPos p, String texte) {
        MinecraftServer s = l.getServer(); Vec3 v = Vec3.atCenterOf(p); if (texte != null) recevoir(s, new Texto(suivant(), "", "Essai", new UUID(1, 1), "", Internet.propre(texte, LONG), System.currentTimeMillis(), l.dimension(), v));
        Chemin c = chemin(l, v); if (c.internet) telephones = System.currentTimeMillis() + 60_000; StringBuilder b = new StringBuilder("barres=" + c.barres + " internet=" + c.internet);
        for (var d : donnees(c.internet)) if (!d.texte().isEmpty()) b.append(" ").append(d.id()).append("=").append(d.texte()); for (Texto m : TEXTOS) if (c.barres > 0 && lu(s, m, c.reseau)) b.append(" [").append(m.de).append(m.univers.isEmpty() ? "" : " · " + m.univers).append(" : ").append(m.texte).append("]"); return b.toString();
    }
    private Toile() {}
}
