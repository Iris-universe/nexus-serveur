package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** L'électricité d'un monde : des machines, des câbles, et le calcul de chaque réseau.
 *  Un nœud est un bloc électrique, ou un bion monté qui produit, garde ou prend du courant : ce qui est monté ensemble est relié sans câble (Machines).
 *  Rien n'est calculé par bloc ni par tick : un réseau se recalcule quand on le change, ou à l'instant (connu d'avance) où une réserve se vide ou se remplit.
 *  Tout est dans la sauvegarde du monde : un réseau marche aussi là où personne n'est. */
public class Courant extends SavedData {
    public static final int LONG = 32, HISTOIRE = 60;
    /** Un tick de combustible du jeu = 25 J : un charbon tient 80 s à pleine puissance, bien plus si le réseau demande peu. */
    public static final double PAR_TICK = 25, PEU = 1;

    /** cables = places ; watts produits au plus ; watts demandés ; réserve en joules ; watts que la réserve peut reprendre. */
    public enum Genre {
        POTEAU(6, 0, 0, 0, 0, 1.84), GENERATEUR(2, 500, 0, 2_560_000, 0, 1.0), PANNEAU(2, 100, 0, 0, 0, .5), BATTERIE(2, 500, 0, 60_000, 200, 1.0),
        INTERRUPTEUR(2, 0, 0, 0, 0, .94), LAMPE(2, 0, 10, 0, 0, .72), PRISE(2, 0, 50, 0, 0, .82),
        /** Le pupitre d'un portail : sa réserve et ce qu'il prend viennent de l'univers (Portail.Regle). */ PORTAIL(2, 0, 0, 0, 0, 1.0),
        /** Un bion secteur dans une machine montée : là où va le câble. Pas un bloc à part. */ CADRE(2, 0, 0, 0, 0, .5);
        public final int cables, produit, demande, reserve, charge; public final double haut;
        Genre(int c, int p, int d, int r, int k, double h) { cables = c; produit = p; demande = d; reserve = r; charge = k; haut = h; }
        public static Genre de(int i) { return values()[Math.floorMod(i, values().length)]; }
        public Vec3 attache(BlockPos p) { return new Vec3(p.getX() + .5, p.getY() + haut, p.getZ() + .5); }
    }
    static final class Noeud {
        final Borne lieu; final BlockPos pos; final Genre genre; final Set<Borne> cables = new LinkedHashSet<>(); /** Les autres bions de sa machine, reliés sans câble. */ final Set<Borne> dedans = new LinkedHashSet<>();
        /** Joules en réserve. */ double energie;
        /** Watts : ce que la machine donne (plus) ou prend (moins) en ce moment. */ double flux;
        /** Interrupteur ouvert, ou machine éteinte à la main. */ boolean coupe;
        /** Bion : l'interrupteur monté avec lui est ouvert, donc rien ne passe. */ boolean isole;
        /** Watts demandés par une machine montée, portés par un seul de ses nœuds. */ double watts;
        /** Watts donnés au plus, joules gardés au plus, watts repris au plus : ceux du bloc, ou ceux de la pièce. */ int produit, garde, reprend;
        boolean ciel, signal; Circuit circuit; /** Pour un pupitre seulement. */ Portail portail;
        Noeud(Borne p, Genre g) { lieu = p; pos = p.pos(); genre = g; produit = g.produit; garde = g.reserve; reprend = g.charge; if (g == Genre.PORTAIL) portail = new Portail(); }
        double reserve() { return portail != null ? Portail.regle.reserve() : garde; }
        double charge() { return portail != null ? portail.ouvert() ? 0 : Portail.regle.charge() : reprend; }
        double demande() { return (portail != null ? portail.demande() : genre.demande) + watts; }
        /** Un portail ouvert consomme le courant du réseau, pas sa réserve. */ boolean tient() { return portail != null && portail.ouvert(); }
        boolean conduit() { return !isole && (genre != Genre.INTERRUPTEUR || !coupe); }
        /** Monté, pas posé en bloc. */ boolean monte() { return lieu.bion() || genre == Genre.CADRE; }
        boolean relieA(BlockPos p) { for (Borne b : cables) if (b.pos().equals(p)) return true; return false; }
    }
    /** Un point de la courbe : la valeur tient jusqu'au point suivant. */
    public record Point(long t, int produit, int demande, int capacite) {}
    static final class Circuit {
        final List<Noeud> noeuds = new ArrayList<>(); final ArrayDeque<Point> histoire = new ArrayDeque<>();
        boolean saute, courant; double produit, demande, capacite; long t0, prochain = Long.MAX_VALUE; int calculs;
    }

    private final Map<Borne, Noeud> noeuds = new HashMap<>(); private final Map<BlockPos, Set<Borne>> parBloc = new HashMap<>();
    private final Set<Circuit> circuits = new LinkedHashSet<>();
    /** Ce qui a changé depuis le dernier tour : refait en une fois, jamais pendant qu'un bloc change (une prise peut commander son propre interrupteur). */
    private final Set<Circuit> aRefaire = new LinkedHashSet<>();
    private final Set<Borne> aMontrer = new LinkedHashSet<>();
    /** Les pupitres de ce monde : peu nombreux, donc tenus à part. */
    final Map<Borne, Noeud> portails = new LinkedHashMap<>();
    private long prochain = Long.MAX_VALUE; private boolean jour;

    public static Courant de(ServerLevel l) { return l.getDataStorage().computeIfAbsent(new Factory<>(Courant::new, Courant::lire), "nexus_courant"); }
    Noeud noeud(Borne b) { return noeuds.get(b); }
    Set<Borne> ici(BlockPos p) { return parBloc.getOrDefault(p, Set.of()); }
    /** Le nœud de ce bloc ; dans un bloc de pièces, le premier bion secteur, sinon le premier nœud. */
    Noeud noeud(BlockPos p) { Noeud m = null; for (Borne b : ici(p)) { Noeud n = noeuds.get(b); if (!b.bion() || n.genre == Genre.CADRE) return n; if (m == null) m = n; } return m; }
    /** Le pupitre de portail de ce bloc, posé ou monté. */
    Noeud pupitre(BlockPos p) { for (Borne b : ici(p)) if (portails.containsKey(b)) return portails.get(b); return null; }
    private Borne ou(BlockPos p) { Noeud n = noeud(p); return n == null ? Borne.de(p) : n.lieu; }

    // --- changer -------------------------------------------------------------------------------------------------------
    Noeud poser(BlockPos p, Genre g) { return poser(Borne.de(p), g); }
    Noeud poser(Borne p, Genre g) {
        Noeud n = noeuds.get(p); if (n != null && n.genre == g) return n;
        if (n != null) enlever(p);
        n = new Noeud(p, g); ranger(n); seul(n); aMontrer.add(p); setDirty(); return n;
    }
    private void ranger(Noeud n) { noeuds.put(n.lieu, n); parBloc.computeIfAbsent(n.pos, k -> new LinkedHashSet<>()).add(n.lieu); if (n.portail != null) portails.put(n.lieu, n); }
    private void seul(Noeud n) { Circuit c = new Circuit(); c.noeuds.add(n); c.t0 = -1; n.circuit = c; circuits.add(c); aRefaire.add(c); }
    /** Le nombre de câbles qui tombent. */
    int enlever(BlockPos p) { int k = 0; for (Borne b : List.copyOf(ici(p))) k += enlever(b); return k; }
    int enlever(Borne p) {
        Noeud n = noeuds.remove(p); if (n == null) return 0; portails.remove(p); var l = parBloc.get(n.pos); l.remove(p); if (l.isEmpty()) parBloc.remove(n.pos);
        for (Borne q : n.cables) { Noeud m = noeuds.get(q); if (m != null) { m.cables.remove(p); aMontrer.add(q); } }
        for (Borne q : n.dedans) { Noeud m = noeuds.get(q); if (m != null) m.dedans.remove(p); }
        aRefaire.add(n.circuit); setDirty(); return n.cables.size();
    }
    /** Ce qui est monté ensemble : tous reliés au premier, sans câble. */
    void unir(List<Borne> l) {
        for (int i = 0; i < l.size(); i++) { Noeud n = noeuds.get(l.get(i)); Set<Borne> v = i == 0 ? new LinkedHashSet<>(l.subList(1, l.size())) : Set.of(l.get(0)); if (n.dedans.equals(v)) continue; for (Borne q : n.dedans) { Noeud m = noeuds.get(q); if (m != null && !v.contains(q)) { m.dedans.remove(n.lieu); aRefaire.add(m.circuit); } } n.dedans.clear(); n.dedans.addAll(v); toucher(n); }
    }
    /** Un ancien bion secteur était connu par son bloc : ses câbles passent au bion lui-même. */
    void reprendre(Borne vieux, Borne neuf) {
        Noeud a = noeuds.get(vieux), b = noeuds.get(neuf); if (a == null || b == null || a == b) return; b.circuit.saute |= a.circuit.saute;
        for (Borne q : a.cables) { Noeud m = noeuds.get(q); if (m == null) continue; m.cables.remove(vieux); m.cables.add(neuf); b.cables.add(q); toucher(m); } a.cables.clear(); enlever(vieux); toucher(b);
    }
    /** Un câble de plus, sans compter les places. */
    void relierDOffice(Borne a, Borne b) { Noeud x = noeuds.get(a), y = noeuds.get(b); if (x == null || y == null || x == y) return; x.cables.add(b); y.cables.add(a); toucher(x); toucher(y); }
    /** null = relié ; sinon pourquoi non. */
    String relier(BlockPos a, BlockPos b) { return relier(ou(a), ou(b)); }
    String relier(Borne a, Borne b) {
        Noeud x = noeuds.get(a), y = noeuds.get(b);
        if (x == null || y == null) return "Il n'y a plus rien au bout du câble";
        if (x == y || x.cables.contains(b)) return "Déjà relié";
        for (Noeud n : List.of(x, y)) if (n.lieu.bion() && n.genre != Genre.CADRE) return "Il lui faut un bion secteur";
        if (x.genre.attache(x.pos).distanceTo(y.genre.attache(y.pos)) > LONG) return "Trop loin : " + LONG + " blocs au plus";
        for (Noeud n : List.of(x, y)) if (n.cables.size() >= n.genre.cables) return n.genre == Genre.POTEAU ? "Ce poteau est plein" : "Plus de place : passe par un poteau";
        x.cables.add(b); y.cables.add(a); toucher(x); toucher(y); return null;
    }
    boolean couper(BlockPos a, BlockPos b) { return couper(ou(a), ou(b)); }
    boolean couper(Borne a, Borne b) {
        Noeud x = noeuds.get(a), y = noeuds.get(b); if (x == null || y == null || !x.cables.remove(b)) return false;
        y.cables.remove(a); toucher(x); toucher(y); return true;
    }
    void toucher(Noeud n) { aRefaire.add(n.circuit); aMontrer.add(n.lieu); setDirty(); }
    void basculer(BlockPos p, boolean coupe) { basculer(noeud(p), coupe); }
    void basculer(Noeud n, boolean coupe) { if (n == null || n.coupe == coupe) return; n.coupe = coupe; toucher(n); voisins(n); }
    private void voisins(Noeud n) { for (var l : List.of(n.cables, n.dedans)) for (Borne q : l) if (noeuds.get(q) != null) aRefaire.add(noeuds.get(q).circuit); }
    void isoler(Noeud n, boolean oui) { if (n.isole == oui) return; n.isole = oui; toucher(n); voisins(n); }
    /** Vrai si le signal de redstone vient de changer. */
    boolean signal(BlockPos p, boolean s) { Noeud n = noeud(p); if (n == null || n.signal == s) return false; n.signal = s; setDirty(); return true; }
    /** Ajoute des joules ; rend ce qui est vraiment entré. */
    double remplir(ServerLevel l, BlockPos p, double joules) { return remplir(l, noeud(p), joules); }
    double remplir(ServerLevel l, Noeud n, double joules) {
        if (n == null) return 0;
        aJour(l); avancer(n.circuit, l.getGameTime()); double k = Math.min(joules, n.reserve() - n.energie); n.energie += k; toucher(n); return k;
    }
    /** Un panneau qu'on regarde revérifie son ciel. */
    void ciel(Noeud n) { if (n.circuit.noeuds.stream().anyMatch(x -> x.genre == Genre.PANNEAU)) aRefaire.add(n.circuit); }
    void rearmer(Noeud n) { if (n.circuit.saute) { n.circuit.saute = false; toucher(n); } }

    // --- calculer --------------------------------------------------------------------------------------------------------
    /** À chaque tick, presque toujours trois comparaisons. */
    static void tour(ServerLevel l) {
        Courant c = de(l); if (c.noeuds.isEmpty() && c.aRefaire.isEmpty()) return;
        boolean j = l.dimensionType().hasSkyLight() && l.isDay();
        if (j != c.jour) { c.jour = j; for (Circuit x : c.circuits) if (x.noeuds.stream().anyMatch(n -> n.genre == Genre.PANNEAU)) c.aRefaire.add(x); }
        if (l.getGameTime() >= c.prochain) for (Circuit x : c.circuits) if (x.prochain <= l.getGameTime()) c.aRefaire.add(x);
        c.aJour(l); Portail.tour(l, c);
        if (!c.aMontrer.isEmpty()) {
            List<Borne> v = List.copyOf(c.aMontrer); c.aMontrer.clear(); Set<BlockPos> cadres = new LinkedHashSet<>(); for (Borne p : v) c.montrer(l, p, cadres);
            for (BlockPos p : cadres) if (l.isLoaded(p) && l.getBlockEntity(p) instanceof CadreBE b) b.courant();
        }
    }
    void aJour(ServerLevel l) {
        if (aRefaire.isEmpty()) return;
        long t = l.getGameTime(); List<Circuit> vieux = new ArrayList<>(aRefaire); aRefaire.clear(); if (vieux.stream().anyMatch(x -> x.noeuds.stream().anyMatch(n -> n.monte()))) Toile.changer();   // un câble de plus ou de moins relie autrement, même sans changer le courant
       
        vieux.sort(Comparator.comparingInt(c -> -c.noeuds.size()));
        for (Circuit c : vieux) { avancer(c, t); circuits.remove(c); }
        Set<Noeud> vus = new HashSet<>();
        for (Circuit c : vieux) for (Noeud n : c.noeuds) if (noeuds.get(n.lieu) == n && !vus.contains(n)) {
            Circuit k = new Circuit(); k.histoire.addAll(c.histoire); k.calculs = c.calculs; k.t0 = t;
            ArrayDeque<Noeud> file = new ArrayDeque<>(List.of(n)); vus.add(n);
            while (!file.isEmpty()) {
                Noeud x = file.poll(); k.saute |= x.circuit.saute; k.noeuds.add(x); if (!x.conduit()) continue;
                for (var v : List.of(x.cables, x.dedans)) for (Borne q : v) { Noeud y = noeuds.get(q); if (y != null && y.conduit() && vus.add(y)) file.add(y); }
            }
            for (Noeud x : k.noeuds) x.circuit = k;
            circuits.add(k); calculer(l, k, t);
        }
        prochain = Long.MAX_VALUE; for (Circuit c : circuits) prochain = Math.min(prochain, c.prochain);
    }
    /** Ce que les réserves sont devenues depuis le dernier calcul : une droite, donc une multiplication. */
    void avancer(Circuit c, long t) {
        if (c.t0 >= 0 && t > c.t0) for (Noeud n : c.noeuds) if (n.reserve() > 0 && n.flux != 0 && !n.tient()) { n.energie = Math.clamp(n.energie - n.flux * (t - c.t0) / 20, 0, n.reserve()); setDirty(); }
        c.t0 = t;
    }
    private void calculer(ServerLevel l, Circuit c, long t) {
        c.calculs++; double soleil = 0, feu = 0, piles = 0, demande = 0, place = 0;
        for (Noeud n : c.noeuds) {
            n.flux = 0; if (n.isole) continue;   // son interrupteur est ouvert : seul dans son circuit, et rien n'y passe
            switch (n.genre) {
                case PANNEAU -> { if (l.isLoaded(n.pos)) n.ciel = n.lieu.bion() ? Machines.soleil(l, n.lieu) : l.canSeeSky(n.pos.above()); if (jour && n.ciel) soleil += n.produit; }
                case GENERATEUR -> { if (!n.coupe && n.energie >= PEU) feu += n.produit; }
                case BATTERIE -> { if (n.energie >= PEU) piles += n.produit; if (n.energie <= n.garde - PEU) place += n.reprend; }
                case PORTAIL -> { if (!n.tient() && n.energie <= n.reserve() - PEU) place += n.charge(); }
                default -> { }
            }
            demande += n.demande();
        }
        c.demande = demande; c.capacite = soleil + feu + piles; c.produit = 0; c.prochain = Long.MAX_VALUE;
        if (c.capacite > 0 && demande > c.capacite) c.saute = true; // le disjoncteur : tout le réseau s'arrête, on le remet à la main
        c.courant = !c.saute && c.capacite > 0;
        if (c.courant) {
            // d'abord le soleil, puis le combustible, enfin les batteries ; ce qui reste les recharge
            double charge = Math.min(place, Math.max(0, soleil + feu - demande)), besoin = demande + charge;
            double pris = Math.min(besoin, soleil), brule = Math.min(besoin - pris, feu), vide = Math.max(0, demande - soleil - feu); c.produit = pris + brule + vide;
            for (Noeud n : c.noeuds) {
                if (n.isole) continue;
                double w = switch (n.genre) {
                    case PANNEAU -> jour && n.ciel && soleil > 0 ? pris * n.produit / soleil : 0;
                    case GENERATEUR -> !n.coupe && n.energie >= PEU && feu > 0 ? brule * n.produit / feu : 0;
                    case BATTERIE -> vide > 0 ? n.energie >= PEU ? vide * n.produit / piles : 0 : charge > 0 && n.energie <= n.garde - PEU ? -charge * n.reprend / place : 0;
                    case PORTAIL -> n.tient() ? -n.demande() : charge > 0 && n.energie <= n.reserve() - PEU ? -charge * n.charge() / place : 0;
                    default -> -n.demande();
                };
                n.flux = w; if (n.reserve() == 0 || w == 0 || n.tient()) continue;
                // un anneau qui se charge : au prochain segment à allumer
                double plein = n.portail == null ? n.reserve() : Math.min(n.reserve(), (Math.floor(n.energie / n.reserve() * 12 + 1e-6) + 1) * n.reserve() / 12), secondes = (w > 0 ? n.energie : n.energie - plein) / w;
                c.prochain = Math.min(c.prochain, t + Math.max(1, (long) Math.ceil(secondes * 20)));
            }
        }
        Point p = new Point(t, (int) Math.round(c.produit), (int) Math.round(demande), (int) Math.round(c.capacite)), d = c.histoire.peekLast();
        if (d == null || d.produit != p.produit || d.demande != p.demande || d.capacite != p.capacite) { if (d != null && d.t == t) c.histoire.pollLast(); c.histoire.addLast(p); while (c.histoire.size() > HISTOIRE) c.histoire.pollFirst(); }
        for (Noeud n : c.noeuds) aMontrer.add(n.lieu);
    }

    // --- montrer ---------------------------------------------------------------------------------------------------------
    static boolean allume(Noeud n) {
        return switch (n.genre) { case INTERRUPTEUR -> !n.coupe; case GENERATEUR, PANNEAU -> n.flux > 0; case BATTERIE -> !n.circuit.saute && n.energie >= PEU; case PORTAIL -> n.circuit.courant && (n.portail.ouvert() || n.energie >= n.reserve() - PEU); default -> n.circuit.courant; };
    }
    private void montrer(ServerLevel l, Borne q, Set<BlockPos> cadres) {
        Noeud n = noeuds.get(q); if (n == null) return; BlockPos p = q.pos(); if (n.monte() || n.portail != null) Toile.changer(); if (n.monte()) Chaine.courant(l, p);   // une antenne a du courant ou n'en a plus, un portail s'ouvre ou se ferme
        if (n.monte()) { cadres.add(p); cadres.addAll(Machines.de(l).voyants(q)); }
        if (!l.isLoaded(p)) return; if (n.monte()) { if (!(l.getBlockState(p).getBlock() instanceof CadreBlock)) enlever(q); else if (n.portail != null) n.portail.montrer(l, n); return; }
        BlockState s = l.getBlockState(p); if (!(s.getBlock() instanceof ElecBlock b) || b.genre != n.genre) { enlever(q); return; }
        if (n.portail != null) n.portail.montrer(l, n);
        boolean a = allume(n); if (s.getValue(ElecBlock.ALLUME) != a) { s = s.setValue(ElecBlock.ALLUME, a); l.setBlock(p, s, 3); }
        if (l.getBlockEntity(p) instanceof ElecBE e && !e.liens.equals(liens(n))) { e.liens = liens(n); l.sendBlockUpdated(p, s, s, 2); }
    }
    /** Où le câble s'accroche, vu d'ici ; null si on ne peut rien y brancher. */
    public static Vec3 attache(net.minecraft.world.level.BlockGetter l, BlockPos p, int n) { return l.getBlockState(p).getBlock() instanceof ElecBlock e ? e.genre.attache(p) : l.getBlockEntity(p) instanceof CadreBE b ? b.borne(n) : null; }
    void revoir(BlockPos p) { aMontrer.addAll(ici(p)); }
    void revoir(Borne p) { aMontrer.add(p); }
    List<ElecBE.Lien> liens(Noeud n) { List<ElecBE.Lien> r = new ArrayList<>(); for (Borne q : n.cables) { Noeud m = noeuds.get(q); if (m != null) r.add(new ElecBE.Lien(q.pos(), q.n(), m.genre)); } return r; }

    /** etat : 0 sous tension, 1 disjoncté, 2 rien ne produit, 3 son interrupteur est ouvert. */
    Reseau.CourantVu vue(ServerLevel l, Noeud n) {
        aJour(l); Circuit c = n.circuit; long t = l.getGameTime(); double e = 0, max = 0, f = 0; int machines = 0;
        for (Noeud x : c.noeuds) { if (x.demande() > 0 && !x.isole) machines++; if (x.genre == Genre.BATTERIE) { e += maintenant(x, t); max += x.garde; f -= x.flux; } }
        return new Reseau.CourantVu(n.pos, n.lieu.n(), n.genre.ordinal(), (int) Math.round(c.produit), (int) Math.round(c.demande), (int) Math.round(c.capacite), n.isole ? 3 : c.saute ? 1 : c.courant ? 0 : 2, machines, (int) e, (int) max, (int) Math.round(f),
            n.coupe, (int) maintenant(n, t), (int) Math.round(n.flux), t, List.copyOf(c.histoire));
    }
    Reseau.CourantVu vue(ServerLevel l, BlockPos p) { Noeud n = noeud(p); return n == null ? null : vue(l, n); }
    static double maintenant(Noeud n, long t) { return n.reserve() == 0 ? 0 : n.tient() ? n.energie : Math.clamp(n.energie - n.flux * Math.max(0, t - n.circuit.t0) / 20, 0, n.reserve()); }

    // --- garder ----------------------------------------------------------------------------------------------------------
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag();
        for (Noeud n : noeuds.values()) {
            CompoundTag x = new CompoundTag(); x.putLong("p", n.pos.asLong()); x.putString("g", n.genre.name()); Borne.ecrire(x, "c", n.cables); if (n.lieu.bion()) { x.putInt("n", n.lieu.n()); Borne.ecrire(x, "d", n.dedans); x.putIntArray("k", new int[]{n.produit, n.garde, n.reprend}); }
            // l'énergie au dernier calcul, son débit et sa date : l'état exact se retrouve par la même droite
            if (n.portail != null) x.put("portail", n.portail.ecrire());
            if (n.reserve() > 0) { x.putDouble("e", n.energie); x.putDouble("f", n.flux); x.putLong("t", n.circuit.t0); }
            if (n.watts > 0) x.putDouble("w", n.watts); if (n.coupe) x.putBoolean("o", true); if (n.isole) x.putBoolean("i", true); if (n.ciel) x.putBoolean("s", true); if (n.signal) x.putBoolean("r", true); if (n.circuit.saute) x.putBoolean("x", true); l.add(x);
        }
        t.put("noeuds", l); return t;
    }
    static Courant lire(CompoundTag t, HolderLookup.Provider r) {
        Courant c = new Courant();
        for (Tag g : t.getList("noeuds", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) g; Genre k; try { k = Genre.valueOf(x.getString("g")); } catch (IllegalArgumentException e) { continue; }
            Noeud n = new Noeud(new Borne(BlockPos.of(x.getLong("p")), x.getInt("n")), k); n.cables.addAll(Borne.lire(x, "c")); n.dedans.addAll(Borne.lire(x, "d")); int[] w = x.getIntArray("k"); if (w.length == 3) { n.produit = w[0]; n.garde = w[1]; n.reprend = w[2]; }
            n.energie = x.getDouble("e"); n.flux = x.getDouble("f"); n.watts = x.getDouble("w"); n.coupe = x.getBoolean("o"); n.isole = x.getBoolean("i"); n.ciel = x.getBoolean("s"); n.signal = x.getBoolean("r");
            if (n.portail != null) n.portail.lire(x.getCompound("portail"));
            c.ranger(n); c.seul(n); n.circuit.saute = x.getBoolean("x"); n.circuit.t0 = x.contains("t") ? x.getLong("t") : -1;
        }
        for (Noeud n : c.noeuds.values()) { n.cables.removeIf(q -> { Noeud m = c.noeuds.get(q); return m == null || !m.cables.contains(n.lieu); }); n.dedans.removeIf(q -> !c.noeuds.containsKey(q)); }
        return c;
    }
}
