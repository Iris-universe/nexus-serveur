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
 * Produire, garder, éclairer, couper, commander un portail sont des rôles de bion comme les autres : un générateur est un foyer, un moteur et ce qu'on veut autour.
 * Rien ne tourne : elle est relue quand une de ses pièces change, puis elle vit dans la sauvegarde, même là où rien n'est chargé.
 */
public final class Machines extends SavedData {
    /** Ce qu'une pièce apporte, écrit par l'univers : `machine` dans son fichier. Watts pris ; portée d'une antenne en blocs, ce qu'elle gagne par mètre de haut, et son maximum ; hauteur qu'il faut à une passerelle. */
    record Role(boolean secteur, int watts, int portee, int parMetre, int max, boolean passerelle, int hauteur, boolean donnee, /** On y conçoit des bions ; ce que l'univers y met (Etabli). null : non. */ JsonObject etabli,
                /** Elle imprime (Imprimante) : descente seule en mm, travers en mm, ms par gramme. null : non. */ int[] tete, /** Un portique : largeur, profondeur, hauteur parcourues, en mm ; puis 1 si c'est le plateau qui avance. */ int[] axes, boolean plateau, /** Grammes de filament au plus. */ int bobine, /** Un fer à souder (Brasage). null : non. */ Brasage.Fer fer, /** Dixièmes de gramme d'étain au plus. */ int etain, /** Une plaque de cuivre : une fraise y taille un circuit. */ boolean cuivre, /** Un bout de ligne de fabrication (Chaine). null : non. */ Chaine.Bout bout,
                /** Watts qu'elle peut donner : au soleil, ou d'un foyer allumé monté avec elle. */ int produit, boolean soleil, /** Un foyer : joules de combustible au plus. */ int combustible, /** Des accus : joules, watts donnés au plus, watts repris au plus. null : non. */ int[] reserve, /** Lumière sous tension, de 0 à 15. */ int lampe, boolean interrupteur, /** Sous tension, un signal de redstone. */ boolean redstone, /** Le pupitre d'un portail : il commande le cadre à côté. */ boolean portail, /** Un tapis roulant (Convoi). null : non. */ Convoi.Sens tapis, /** Une foreuse (Foreuse). null : non. */ Foreuse.Foret foreuse, boolean pince, boolean poseuse, /** Il tient un univers dehors (Sceau). */ boolean sceau, /** Le guichet du magasin (Comptoir). */ boolean comptoir, /** Elle projette une image (Projection). null : non. */ Projection.Lampe projecteur, /** Tension, chaleur, chimie, geste. */ Nature nature) {
        static Role lire(JsonObject o) {
            JsonObject a = o.has("antenne") ? o.getAsJsonObject("antenne") : null, p = o.has("passerelle") ? o.getAsJsonObject("passerelle") : null; JsonObject t = o.has("tete") ? o.getAsJsonObject("tete") : null, x = o.has("portique") ? o.getAsJsonObject("portique") : null; int portee = a == null ? 0 : n(a, "portee", 48, 1, 512);
            return new Role(vrai(o, "secteur"), n(o, "watts", 0, 0, 1_000_000), portee, a == null ? 0 : n(a, "par-metre", 0, 0, 64), a == null ? 0 : n(a, "max", portee, portee, 512), p != null, p == null ? 0 : n(p, "hauteur", 0, 0, 256), vrai(o, "donnee"), o.has("etabli") ? Etabli.verifier(o.getAsJsonObject("etabli")) : null,
                t == null ? null : new int[]{n(t, "course", 256, 16, 2048), n(t, "travers", 128, 16, 1024), t.has("ms-par-mm") ? n(t, "ms-par-mm", 50, 1, 10_000) : n(t, "ms-par-gramme", 500, 10, 10_000), t.has("ms-par-mm") ? 1 : 0}, x == null ? null : new int[]{n(x, "largeur", 256, 16, 1024), n(x, "profondeur", 256, 16, 1024), n(x, "hauteur", 256, 16, 1024), vrai(x, "lit") ? 1 : 0}, vrai(o, "plateau"), n(o, "bobine", 0, 0, 10_000), o.has("fer") ? Brasage.Fer.lire(o.getAsJsonObject("fer")) : null, n(o, "etain", 0, 0, 100_000), vrai(o, "cuivre"), Chaine.Bout.lire(o),
                n(o, "produit", 0, 0, 1_000_000), vrai(o, "soleil"), n(o, "combustible", 0, 0, 1_000_000_000), o.has("reserve") ? accus(o.getAsJsonObject("reserve")) : null, n(o, "lampe", 0, 0, 15), vrai(o, "interrupteur"), vrai(o, "redstone"), vrai(o, "portail"), Convoi.Sens.lire(o), Foreuse.Foret.lire(o), vrai(o, "pince"), vrai(o, "poseuse"), vrai(o, "sceau"), vrai(o, "comptoir"), Projection.Lampe.lire(o), Nature.lire(o)).verifier();
        }
        private static int[] accus(JsonObject o) { return new int[]{n(o, "joules", 0, 1, 1_000_000_000), n(o, "sort", 0, 1, 1_000_000), n(o, "entre", 0, 1, 1_000_000)}; }
        private Role verifier() { int k = 0; for (boolean b : new boolean[]{secteur, soleil, combustible > 0, reserve != null, portail, nature.chaud() != null}) if (b) k++; if (k > 1) throw new IllegalStateException("machine : secteur, soleil, combustible, reserve, portail ou chaud, un seul par pièce"); if (soleil && produit == 0) throw new IllegalStateException("machine : soleil sans produit"); return this; }
        /** Le nœud qu'elle a dans le réseau ; null : elle ne fait que prendre, ou agir. */
        Courant.Genre genre() { return secteur ? Courant.Genre.CADRE : soleil ? Courant.Genre.PANNEAU : combustible > 0 ? Courant.Genre.GENERATEUR : reserve != null ? Courant.Genre.BATTERIE : portail ? Courant.Genre.PORTAIL : nature.chaud() != null ? Courant.Genre.CHALEUR : null; }
        /** Elle garde de l'énergie : reprise en main, elle part avec. */ boolean garde() { return combustible > 0 || reserve != null; }
        /** Le courant se voit sur elle : elle s'allume avec lui, et pas avec un signal. */ boolean voyant() { return produit > 0 || nature.chaud() != null || nature.douze() > 0 || combustible > 0 || reserve != null || lampe > 0 || interrupteur || redstone || portail || sceau || automate() || projecteur != null || nature.deplie().equals("tiges"); }
        /** Une face qui fait un travail toute seule. */ boolean automate() { return tapis != null || seule(); }
        /** Elle a son interrupteur et ses rendez-vous (Automate). */ boolean seule() { return foreuse != null || pince || poseuse || comptoir || !nature.geste().isEmpty(); }
        /** Un clic ou un signal l'arrête et la relance. */ boolean commandee() { return seule() && !nature.geste().equals("aimant") || projecteur != null; }
        private static boolean vrai(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }
        private static int n(JsonObject o, String k, int d, int min, int max) { int v = o.has(k) ? o.get(k).getAsInt() : d; if (v < min || v > max) throw new IllegalStateException("machine : " + k + " de " + min + " à " + max); return v; }
        boolean relais() { return portee > 0 || passerelle; }
        boolean bouton() { return nature.appui() != null || !nature.jeu().isEmpty() || tapis == null && !nature.geste().equals("aimant") && (secteur || voyant() || relais() || donnee || etabli != null || imprime() || fer != null || bout != null && (regie() || bout.quoi().equals("caisse"))); }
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
    static final class Machine { final Set<BlockPos> blocs = new LinkedHashSet<>(); /** Ses nœuds dans le réseau, ses bions secteur d'abord ; le premier porte ce qu'elle prend. */ final List<Borne> noeuds = new ArrayList<>(); /** Ses bions où le courant se voit. */ final Set<Borne> voyants = new LinkedHashSet<>(); /** Un interrupteur est ouvert : elle est coupée du câble et d'elle-même. */ boolean coupe; /** Elle a assez de 12 V pour tout ce qui en demande. */ boolean douze; /** Le temps de la relire : une pièce la garde à bonne température ; un ventilateur la refroidit. */ boolean abri, souffle; /** Le temps de la relire. */ List<CadreBE.Noeud> bouts = List.of(); final List<Station> stations = new ArrayList<>(); int watts; /** Ce qu'elle est pour Tic ; null : pas de puce. */ Nid.Appareil appareil; /** Les univers que ses sceaux engagés tiennent dehors. */ final Set<Sceau.Cible> sceaux = new LinkedHashSet<>(); /** Sa ligne de fabrication, ou "" ; ce qu'elle prend est déjà dans watts. */ String ligne = ""; }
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
    static void charge(CadreBE b) { if (!suivi(b.getLevel()) || !aRole(b)) return; Machines m = de((ServerLevel) b.getLevel()); BlockPos p = b.getBlockPos().immutable(); var c = Courant.de((ServerLevel) b.getLevel()); if (c.noeud(Borne.de(p)) != null) m.aRevoir.add(p); c.revoir(p); for (Machine x : m.parBloc.getOrDefault(p, Set.of())) if (!x.noeuds.isEmpty() && !x.voyants.isEmpty()) c.revoir(x.noeuds.get(0)); if (!m.parBloc.containsKey(p) || m.infosDans(b) || m.parBloc.get(p).stream().allMatch(x -> x.appareil == null) && puceDans(b)) m.aRevoir.add(p); }
    private static boolean puceDans(CadreBE b) { for (Posee p : b.poses()) if (Nid.puce(p.pose.id()).puce()) return true; return false; }
    private boolean infosDans(CadreBE b) { for (Posee p : b.poses()) { Role r = Univers.role(p.pose.id()); if (r != null && r.donnee) return true; } return false; }
    /** Le bloc entier a disparu, quelle que soit la façon. */
    static void parti(ServerLevel l, BlockPos p) {
        if (!suivi(l)) return; Nid.changer(); Machines m = de(l); m.infos.remove(p); if (m.touche(p)) m.aRevoir.add(p.immutable());
        Courant c = Courant.de(l); for (Borne b : List.copyOf(c.ici(p))) if (c.noeud(b).monte()) oter(l, c, b);
    }
    /** Ce bion n'est plus dans le réseau : son portail se ferme, ses câbles tombent. */
    private static void oter(ServerLevel l, Courant c, Borne b) { var n = c.noeud(b); if (n == null) return; tomber(l, b.pos(), c.enlever(b)); }
    /** On reprend cette pièce : elle part avec l'énergie qu'elle garde, qui n'est donc plus ici. */
    static void sortir(CadreBE b, Posee p) { if (noter(b, p)) oter((ServerLevel) b.getLevel(), Courant.de((ServerLevel) b.getLevel()), Borne.de(b.getBlockPos(), p.pose)); }
    /** Écrit dans la pièce l'énergie qu'elle garde en ce moment. */
    static boolean noter(CadreBE b, Posee p) {
        Role r = Univers.role(p.pose.id()); if (r == null || !r.garde() || !suivi(b.getLevel())) return false; ServerLevel l = (ServerLevel) b.getLevel(); Courant c = Courant.de(l); var n = c.noeud(Borne.de(b.getBlockPos(), p.pose)); if (n == null) return false;
        c.aJour(l); int j = (int) (Courant.maintenant(n, l.getGameTime()) + 1e-6); if (p.pose.id().equals("face_batterie") ? j < n.reserve() - 1 : j > 0) p.reglage.putInt("J", j); else p.reglage.remove("J"); return true;
    }
    /** L'énergie d'une pièce en main. */ public static String energie(int j) { return j < 1000 ? j + " J" : j < 1_000_000 ? j / 1000 + " kJ" : String.format(Locale.FRENCH, "%.2f MJ", j / 1e6); }
    static int joules(CompoundTag reglage) { return Math.max(0, reglage.getInt("J")); }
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
        if (graines.isEmpty()) return; Set<Borne> avant = new LinkedHashSet<>(); List<Machine> neuves = new ArrayList<>(); boolean reseau = false; for (Machine m : vieilles) { avant.addAll(m.noeuds); reseau |= !m.stations.isEmpty(); oublier(m); }
        Set<Posee> vus = Collections.newSetFromMap(new IdentityHashMap<>()); List<List<CadreBE.Noeud>> groupes = new ArrayList<>();
        for (BlockPos p : graines) {
            infos.remove(p); if (!(l.getBlockEntity(p) instanceof CadreBE b)) continue; if (infosDans(b)) infos.add(p);
            for (Posee x : b.poses()) { Role r = Univers.role(x.pose.id()); if ((r == null || !r.secteur && !r.voyant() && !r.relais() && !r.regie()) && !Nid.puce(x.pose.id()).puce() || vus.contains(x)) continue; List<CadreBE.Noeud> g = b.relies(x); for (var n : g) vus.add(n.p()); Machine m = monter(l, g); String k = Chaine.lire(l, g); if (k != null) { m.ligne = k; m.watts += Chaine.watts(l, k); } else for (var n : g) if (Univers.role(n.p().pose.id()) instanceof Role q && q.tapis != null && q.bout != null) m.watts += q.watts; groupes.add(g); retenir(m); neuves.add(m); reseau |= !m.stations.isEmpty(); }
        }
        // le courant suit : un nœud par bion qui en donne, en garde ou reçoit un câble ; ce qu'ils prennent tous est porté par le premier
        Courant c = Courant.de(l); Set<Borne> la = new HashSet<>(); for (Machine m : neuves) la.addAll(m.noeuds); for (BlockPos p : graines) for (Machine m : parBloc.getOrDefault(p, Set.of())) la.addAll(m.noeuds);
        for (BlockPos p : graines) avant.addAll(c.ici(p)); for (Borne b : avant) if (b.bion() && !la.contains(b)) oter(l, c, b);
        for (Machine m : neuves) {
            int foyers = 0, moteurs = 0; for (var n : m.bouts) { Role r = Univers.role(n.p().pose.id()); if (r.combustible > 0) foyers++; else if (r.produit > 0 && !r.soleil) moteurs += r.produit; }
            for (var x : m.bouts) {
                Role r = Univers.role(x.p().pose.id()); Borne b = Borne.de(x); if (!m.noeuds.contains(b)) continue; boolean neuf = c.noeud(b) == null; var n = c.poser(b, r.genre()); if (neuf) n.energie = x.p().pose.id().equals("face_batterie") && !x.p().reglage.contains("J") ? r.reserve[0] : Math.min(joules(x.p().reglage), r.combustible > 0 ? r.combustible : r.reserve != null ? r.reserve[0] : n.reserve()); x.p().reglage.remove("J");
                int[] pile = r.reserve == null ? null : Chaleur.accus(r.reserve, r.nature.chimie(), m.abri ? Chaleur.BON : Chaleur.lieu(l, b.pos())); int w = r.soleil ? r.produit : r.combustible > 0 ? moteurs / foyers : pile != null ? pile[0] : r.nature.chaud() != null && (r.produit == 0 || foyers == 0) ? Chaleur.watts(l, b.pos(), x.p().pose, r.nature, m.souffle) : 0, g = r.combustible > 0 ? r.combustible : r.reserve != null ? r.reserve[0] : 0, k = pile != null ? pile[1] : 0; n.condo = r.nature.condo(); double d = b.equals(m.noeuds.get(0)) ? m.watts : 0;
                if (n.produit != w || n.garde != g || n.reprend != k || n.watts != d) { c.avancer(n.circuit, l.getGameTime()); n.produit = w; n.garde = g; n.reprend = k; n.watts = d; c.toucher(n); } if (r.soleil && soleil(l, b) != n.ciel) c.ciel(n); c.isoler(n, m.coupe); c.revoir(b);
            }
            c.unir(m.noeuds); m.bouts = List.of(); Portail.monte(l, m.blocs);
        }
        // avant la 0.30, un bloc n'avait qu'une borne pour tous ses bions secteur : ses câbles vont au premier, et un bout de câble le relie aux autres
        for (BlockPos p : graines) { var v = c.noeud(Borne.de(p)); if (v == null || v.genre != Courant.Genre.CADRE) continue; Borne un = null; for (Borne b : List.copyOf(c.ici(p))) if (b.bion() && c.noeud(b).genre == Courant.Genre.CADRE) { if (un == null) { un = b; c.reprendre(v.lieu, b); } else if (!memeMachine(p, un, b)) c.relierDOffice(un, b); } if (un == null) tomber(l, p, c.enlever(v.lieu)); }
        for (BlockPos p : graines) if (l.getBlockEntity(p) instanceof CadreBE b) b.courant();
        Chaine.verifier(l, graines); Convoi.relire(l, graines, groupes); for (BlockPos p : graines) if (l.getBlockEntity(p) instanceof CadreBE b) Automate.reveiller(b); setDirty(); Nid.changer(); if (reseau || !la.isEmpty() || !avant.isEmpty()) Toile.changer();
    }
    private boolean memeMachine(BlockPos p, Borne a, Borne b) { for (Machine m : parBloc.getOrDefault(p, Set.of())) if (m.noeuds.contains(a)) return m.noeuds.contains(b); return false; }
    private void retenir(Machine m) { machines.add(m); for (BlockPos p : m.blocs) parBloc.computeIfAbsent(p, k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(m); }
    private void oublier(Machine m) { machines.remove(m); for (BlockPos p : m.blocs) { var s = parBloc.get(p); if (s != null && s.remove(m) && s.isEmpty()) parBloc.remove(p); } }
    private static Machine monter(ServerLevel l, List<CadreBE.Noeud> g) {
        Machine m = new Machine(); int douze = 0, veut = 0; for (var n : g) if (Univers.role(n.p().pose.id()) instanceof Role q) { m.abri |= q.nature.tiede(n.p()); m.souffle |= q.nature.geste().equals("souffle") && !Automate.arretee(n.p()); douze += q.nature.douze(); if (q.nature.volts() == 12 && !(q.commandee() && Automate.arretee(n.p()))) veut += q.watts; } m.douze = douze > 0 && veut <= douze; List<CadreBE.Noeud> bouts = new ArrayList<>(); double bas = Double.MAX_VALUE; for (var n : g) { BlockPos p = n.be().getBlockPos(); m.blocs.add(p.immutable()); bas = Math.min(bas, p.getY() + n.p().pose.boite().minY); }
        boolean imprime = g.stream().anyMatch(n -> n.p().reglage.contains("imp"));   // une imprimante au repos ne prend rien
        Map<BlockPos, Station> antennes = new LinkedHashMap<>(), portes = new LinkedHashMap<>();
        for (var n : g) {
            Role r = Univers.role(n.p().pose.id()); if (r == null) continue; m.watts += n.p().reglage.getInt("W"); /* une alimentation d'ordinateur allumé (Ordi) */ BlockPos p = n.be().getBlockPos().immutable(); if (r.sceau && Sceau.engage(p, n.p()) instanceof Sceau.Cible s) m.sceaux.add(s); if (r.voyant()) m.voyants.add(Borne.de(n)); m.coupe |= r.interrupteur && n.p().reglage.getBoolean("ouvert"); if (r.genre() != null || r.produit > 0) bouts.add(n); m.watts = Math.min(100_000_000, m.watts + (r.bout != null || r.tapis != null && r.tapis.four() > 0 && !Convoi.chaud(l, p, n.p().pose) || r.commandee() && Automate.arretee(n.p()) || r.imprime() && !imprime || r.fer != null && !n.p().reglage.getBoolean("chaud") || r.nature.volts() == 12 && !m.douze ? 0 : Valeurs.doser(r, n.p(), r.watts))); if (!r.relais()) continue;
            Vec3 v = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(p)); double h = v.y - bas; boolean ciel = ciel(l, p); Map<BlockPos, Station> ou = r.passerelle ? portes : antennes;
            Station s = new Station(p, v, r.passerelle ? 0 : (int) Math.min(r.max, r.portee + r.parMetre * Math.floor(h)), r.passerelle, h, r.hauteur, ciel), la = ou.get(p); if (la == null || s.portee > la.portee) ou.put(p, s);
        }
        // un pupitre par bloc : le deuxième ne commande rien
        m.bouts = bouts; for (int k = 0; k < 3; k++) for (var n : bouts) { var q = Univers.role(n.p().pose.id()).genre(); if (q != null && k == (q == Courant.Genre.CADRE ? 0 : q == Courant.Genre.PORTAIL ? 2 : 1) && (k < 2 || premier(n))) m.noeuds.add(Borne.de(n)); }
        m.stations.addAll(antennes.values()); m.stations.addAll(portes.values()); for (Station s : m.stations) s.m = m; m.appareil = Nid.monter(g); return m;
    }
    private static boolean premier(CadreBE.Noeud n) { for (Posee p : n.be().poses()) { Role r = Univers.role(p.pose.id()); if (r != null && r.portail) return p == n.p(); } return false; }

    // --- ce que le courant fait voir ------------------------------------------------------------------------------------------------------
    /** La machine de cette pièce. */
    private Machine de(Borne b) { for (Machine m : parBloc.getOrDefault(b.pos(), Set.of())) if (m.noeuds.contains(b) || m.voyants.contains(b)) return m; return null; }
    /** Les blocs à redessiner quand ce nœud change. */
    Set<BlockPos> voyants(Borne b) { Machine m = de(b); if (m == null) return Set.of(); Set<BlockPos> l = new LinkedHashSet<>(); for (Borne v : m.voyants) l.add(v.pos()); return l; }
    /** Ce bion est-il allumé par le courant ? */
    static boolean vif(CadreBE b, Posee p, Role r) {
        if (r.interrupteur) return !p.reglage.getBoolean("ouvert"); ServerLevel l = (ServerLevel) b.getLevel(); if (!suivi(l)) return p.on; Borne o = Borne.de(b.getBlockPos(), p.pose); Machine m = de(l).de(o); if (m == null || r.sceau && Sceau.engage(b.getBlockPos(), p) == null || r.projecteur != null && Automate.arretee(p)) return false; Courant c = Courant.de(l); var n = c.noeud(o);
        if (r.soleil || r.combustible > 0) return n != null && n.flux > 0; if (r.nature.volts() == 12 && !m.douze || r.seule() && !r.nature.geste().isEmpty() && Automate.arretee(p)) return false; if (r.nature.chaud() != null && n != null && n.flux > 0) return true; if (r.nature.chaud() != null && r.produit == 0) return false; if (r.produit > 0) { for (Borne q : m.noeuds) { var f = c.noeud(q); if (f != null && f.genre == Courant.Genre.GENERATEUR && f.flux > 0) return true; } return false; }
        return r.reserve != null || r.portail ? n != null && Courant.allume(n) : (r.lampe == 0 || Valeurs.part(p) > 0) && circuit(c, m) != null;
    }
    /** Le nœud à montrer quand on touche cette pièce : le sien, le foyer d'un moteur, sinon le premier de sa machine. null : pas de courant du tout. */
    static Courant.Noeud noeud(ServerLevel l, BlockPos p, Posee x) {
        Borne o = Borne.de(p, x.pose); Machine m = de(l).de(o); if (m == null) return null; Courant c = Courant.de(l); var n = c.noeud(o); Role r = Univers.role(x.pose.id()); if (n != null && (n.genre != Courant.Genre.CHALEUR || n.produit > 0)) return n;
        if (r != null && r.produit > 0) for (Borne q : m.noeuds) { var f = c.noeud(q); if (f != null && f.genre == Courant.Genre.GENERATEUR) return f; } for (Borne q : m.noeuds) if (c.noeud(q) != null) return c.noeud(q); return null;
    }
    static void basculer(CadreBE b, Posee p, boolean ouvert) {
        if (p.reglage.getBoolean("ouvert") == ouvert) return; if (ouvert) p.reglage.putBoolean("ouvert", true); else p.reglage.remove("ouvert"); b.setChanged(); change(b);
        b.getLevel().playSound(null, b.getBlockPos(), net.minecraft.sounds.SoundEvents.LEVER_CLICK, net.minecraft.sounds.SoundSource.BLOCKS, .5f, ouvert ? .5f : .7f);
    }
    /** La redstone a pu changer autour de ce bloc : l'interrupteur la suit, le pupitre ouvre ou ferme. Un autre bloc de pièces ne compte pas. */
    static void redstone(CadreBE b) {
        ServerLevel l = null; boolean s = false; for (Posee p : List.copyOf(b.poses())) {
            Role r = Univers.role(p.pose.id()); if (r == null || !r.interrupteur && !r.portail && !r.commandee()) continue; if (l == null) { l = (ServerLevel) b.getLevel(); for (Direction d : Direction.values()) { BlockPos q = b.getBlockPos().relative(d); s |= !(l.getBlockState(q).getBlock() instanceof CadreBlock) && l.getSignal(q, d) > 0; } }
            if (p.reglage.getBoolean("signal") == s) continue; if (s) p.reglage.putBoolean("signal", true); else p.reglage.remove("signal"); b.setChanged(); if (r.commandee()) Automate.regler(b, p, s); else if (r.interrupteur) basculer(b, p, !s); else if (Courant.de(l).noeud(Borne.de(b.getBlockPos(), p.pose)) != null) Portail.signal(l, b.getBlockPos(), s);
        }
    }
    /** Combien de ces objets tiennent en entier dans ce foyer. */
    static int faim(CadreBE b, Posee p, int ticks) { ServerLevel l = (ServerLevel) b.getLevel(); Courant c = Courant.de(l); var x = c.noeud(Borne.de(b.getBlockPos(), p.pose)); if (x == null) return 0; c.aJour(l); return (int) ((x.reserve() - Courant.maintenant(x, l.getGameTime())) / (ticks * Courant.PAR_TICK)); }
    /** On met ce combustible dans un foyer. Rend combien d'objets sont partis. */
    static int nourrir(CadreBE b, Posee p, int ticks, int n) {
        Role r = Univers.role(p.pose.id()); ServerLevel l = (ServerLevel) b.getLevel(); Courant c = Courant.de(l); var x = c.noeud(Borne.de(b.getBlockPos(), p.pose)); if (r == null || r.combustible == 0 || x == null) return 0;
        c.aJour(l); double un = ticks * Courant.PAR_TICK, place = x.reserve() - Courant.maintenant(x, l.getGameTime()); int k = Math.min(n, (int) (place / un)); if (k < 1) { if (place < x.reserve() / 2) return 0; k = 1; } c.remplir(l, x, k * un); return k;
    }
    /** Ce panneau voit-il le ciel ? À plat, et rien au-dessus, pas même un bout de pièce : un vrai panneau à l'ombre d'un poteau ne donne presque plus rien. */
    static boolean soleil(ServerLevel l, Borne o) {
        if (!(l.getBlockEntity(o.pos()) instanceof CadreBE b)) return false; Posee p = b.trouver(o); if (p == null) return false; if (Espace.est(l)) return !couvert(l, b, p); if ((p.pose.bion().plaque() ? p.pose.dir() : Rot.tourner(p.pose.rot(), Direction.UP)) != Direction.UP || !ciel(l, o.pos())) return false; AABB a = p.pose.boite();
        if (couvre(b, p, a, a.maxY)) return false; int haut = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, o.pos().getX(), o.pos().getZ()); for (var q = o.pos().mutable().move(Direction.UP); q.getY() < haut; q.move(Direction.UP)) if (l.getBlockState(q).getBlock() instanceof CadreBlock && l.getBlockEntity(q) instanceof CadreBE c && couvre(c, null, a, 0)) return false; return true;
    }
    /** On vient de poser ou d'ôter un bloc contre celui-ci : ses panneaux ont pu passer à l'ombre, ou en sortir. */
    static void ombre(ServerLevel l, CadreBE b) {
        for (Posee p : b.poses()) { Role r = Univers.role(p.pose.id()); if (r == null || !r.soleil) continue; Borne o = Borne.de(b.getBlockPos(), p.pose); Courant c = Courant.de(l); var n = c.noeud(o); if (n != null && soleil(l, o) != n.ciel) c.ciel(n); }
    }
    /** Dans le vide le soleil vient de partout où rien ne le cache : un bloc plein collé devant sa face, ou une pièce posée dessus. */
    private static boolean couvert(ServerLevel l, CadreBE b, Posee p) { Direction d = p.pose.bion().plaque() ? p.pose.dir() : Rot.tourner(p.pose.rot(), Direction.UP); BlockPos q = b.getBlockPos().relative(d); if (l.isLoaded(q) && l.getBlockState(q).canOcclude()) return true; for (Posee o : b.poses()) if (o != p && !o.pose.cage() && p.pose.touche(o.pose, d, 0)) return true; return false; }
    private static boolean couvre(CadreBE b, Posee sauf, AABB a, double y) { for (Posee q : b.poses()) { AABB c = q.pose.boite(); if (q != sauf && !q.pose.cage() && c.minY >= y - 1e-4 && c.minX < a.maxX - 1e-3 && c.maxX > a.minX + 1e-3 && c.minZ < a.maxZ - 1e-3 && c.maxZ > a.minZ + 1e-3) return true; } return false; }

    private Machine ligne(BlockPos p, String cle) { for (Machine m : parBloc.getOrDefault(p, Set.of())) if (m.ligne.equals(cle)) return m; return null; }
    /** Les lignes de fabrication qui passent par là. */
    List<String> lignes(BlockPos p) { List<String> r = new ArrayList<>(); for (Machine m : parBloc.getOrDefault(p, Set.of())) if (!m.ligne.isEmpty()) r.add(m.ligne); return r; }
    static boolean alimentee(ServerLevel l, BlockPos p, String ligne) { Machine m = de(l).ligne(p, ligne); return m != null && circuit(Courant.de(l), m) != null; }
    /** Cette pièce a-t-elle du courant ? Marche aussi là où rien n'est chargé. */
    static boolean sous(ServerLevel l, BlockPos p, Pose q) { Machine m = de(l).de(Borne.de(p, q)); Role r = Univers.role(q.id()); return m != null && (m.douze || r == null || r.nature.volts() < 12) && circuit(Courant.de(l), m) != null; }
    /** Les circuits sous tension qui passent dans ce bloc : ses machines montées, ses blocs électriques. */
    static Set<Courant.Circuit> circuits(ServerLevel l, BlockPos p) { Courant c = Courant.de(l); Set<Courant.Circuit> r = new LinkedHashSet<>(); for (Borne b : c.ici(p)) if (c.noeud(b) != null && c.noeud(b).circuit.courant) r.add(c.noeud(b).circuit); for (Machine m : de(l).parBloc.getOrDefault(p, Set.of())) if (circuit(c, m) instanceof Courant.Circuit x) r.add(x); return r; }
    /** Les blocs des machines qui passent par là. */
    Set<BlockPos> voisinage(BlockPos p) { Set<BlockPos> s = new LinkedHashSet<>(); for (Machine m : parBloc.getOrDefault(p, Set.of())) s.addAll(m.blocs); return s; }
    /** Une ligne se met au travail ou se repose : tant de watts en plus ou en moins. */
    static void demander(ServerLevel l, BlockPos p, String ligne, int plus) { Machines o = de(l); Machine m = o.ligne(p, ligne); if (m == null) return; m.watts += plus; Courant c = Courant.de(l); var n = m.noeuds.isEmpty() ? null : c.noeud(m.noeuds.get(0)); if (n != null) { n.watts = Math.max(0, n.watts + plus); c.toucher(n); } o.setDirty(); }
    /** Cette pièce prend tant de watts en plus ou en moins (un four qui chauffe). */
    static void prendre(ServerLevel l, BlockPos p, Pose q, int plus) { Machines o = de(l); Machine m = o.de(Borne.de(p, q)); if (m == null) return; m.watts = Math.max(0, m.watts + plus); Courant c = Courant.de(l); var n = m.noeuds.isEmpty() ? null : c.noeud(m.noeuds.get(0)); if (n != null) { n.watts = Math.max(0, n.watts + plus); c.toucher(n); } o.setDirty(); }
    /** La ligne de fabrication montée avec cette pièce, ou "". */
    static String ligne(ServerLevel l, BlockPos p, Pose q) { Machine m = de(l).de(Borne.de(p, q)); return m == null ? "" : m.ligne; }
    /** Le circuit qui la nourrit en ce moment, ou null : pas de prise, pas de courant, ou disjoncté. */
    static Courant.Circuit circuit(Courant c, Machine m) { for (Borne p : m.noeuds) { var n = c.noeud(p); if (n != null && n.circuit.courant) return n.circuit; } return null; }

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
            CompoundTag x = new CompoundTag(); x.putLongArray("blocs", longs(m.blocs)); Borne.ecrire(x, "bornes", m.noeuds); if (!m.voyants.isEmpty()) Borne.ecrire(x, "voyants", m.voyants); if (m.coupe) x.putBoolean("coupe", true); if (m.douze) x.putBoolean("douze", true); x.putInt("w", m.watts); ListTag s = new ListTag();
            for (Station a : m.stations) { CompoundTag y = new CompoundTag(); y.putLong("p", a.pos.asLong()); y.putDouble("x", a.p.x); y.putDouble("y", a.p.y); y.putDouble("z", a.p.z); y.putInt("portee", a.portee); y.putBoolean("passerelle", a.passerelle); y.putDouble("h", a.hauteur); y.putInt("besoin", a.besoin); y.putBoolean("ciel", a.ciel); s.add(y); }
            x.put("stations", s); if (!m.ligne.isEmpty()) x.putString("ligne", m.ligne); if (m.appareil != null) x.put("puce", m.appareil.ecrire()); if (!m.sceaux.isEmpty()) { ListTag z = new ListTag(); m.sceaux.forEach(q -> z.add(q.ecrire())); x.put("sceaux", z); } l.add(x);
        }
        vues.forEach((k, ok) -> { CompoundTag x = new CompoundTag(); x.putLongArray("p", new long[]{k.a.asLong(), k.b.asLong()}); x.putBoolean("ok", ok); v.add(x); });
        t.put("machines", l); t.put("vues", v); if (!attente.isEmpty()) t.putLongArray("attente", longs(attente)); return t;
    }
    static Machines lire(CompoundTag t, HolderLookup.Provider r) {
        Machines o = new Machines();
        for (Tag g : t.getList("machines", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) g; Machine m = new Machine(); for (long p : x.getLongArray("blocs")) m.blocs.add(BlockPos.of(p)); m.noeuds.addAll(Borne.lire(x, "bornes")); m.voyants.addAll(Borne.lire(x, "voyants")); m.coupe = x.getBoolean("coupe"); m.douze = x.getBoolean("douze"); m.watts = x.getInt("w"); m.ligne = x.getString("ligne");
            for (Tag h : x.getList("stations", Tag.TAG_COMPOUND)) { CompoundTag y = (CompoundTag) h; Station s = new Station(BlockPos.of(y.getLong("p")), new Vec3(y.getDouble("x"), y.getDouble("y"), y.getDouble("z")), y.getInt("portee"), y.getBoolean("passerelle"), y.getDouble("h"), y.getInt("besoin"), y.getBoolean("ciel")); s.m = m; m.stations.add(s); }
            for (Tag q : x.getList("sceaux", Tag.TAG_COMPOUND)) if (Sceau.Cible.lire((CompoundTag) q) instanceof Sceau.Cible z) m.sceaux.add(z); if (x.contains("puce")) m.appareil = Nid.Appareil.lire(x.getCompound("puce")); o.retenir(m);
        }
        for (Tag g : t.getList("vues", Tag.TAG_COMPOUND)) { long[] p = ((CompoundTag) g).getLongArray("p"); if (p.length == 2) o.vues.put(new Paire(BlockPos.of(p[0]), BlockPos.of(p[1])), ((CompoundTag) g).getBoolean("ok")); }
        for (long p : t.getLongArray("attente")) o.attente.add(BlockPos.of(p)); return o;
    }
}
