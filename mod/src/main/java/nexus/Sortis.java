package nexus;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;

/**
 * Le registre de l'origine : où est chaque exemplaire sorti d'ici. Hors du monde (nexus/registre/UNIVERS/sortis.nbt) : un numéro déjà donné ne se redonne jamais, même si le monde revient en arrière.
 * Un exemplaire est à un seul endroit. Un univers dit « je l'ai, de tel univers » : c'est vrai si celui-là l'avait et ne l'a plus. Premier servi ; l'autre est en trop.
 * On ne tranche contre personne sans avoir pu demander : celui qui l'avait ou celui qui l'a donné ne répond pas → en attente.
 */
final class Sortis {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final int MAX = 200_000, AVANCE = 65536, PATIENCE = 60_000;
    /** h : l'univers qui l'a ; p : le joueur ; g : ce que c'est, tant qu'il est réservé au sac d'un joueur d'ici ; libre : rendu, au premier qui le montre. */
    private record Place(String h, UUID p, String g, boolean libre) {}
    record Avis(long[] trop, long[] attente) {}
    private static Plages.Carte<Place> dehors = new Plages.Carte<>(); private static final Map<String, long[]> RESERVES = new HashMap<>();
    /** Numéros donnés : de `depart` à `suivant`. En dessous, oubliés ; `flou` : donnés peut-être juste avant une panne. On ne refuse jamais ce qu'on a oublié. */
    private static long depart, suivant, haut; private static long[] flou = Plages.VIDE; private static Path fichier; private static MinecraftServer serveur; private static boolean sale;
    private record Vu(long quand, Boolean la) {} private static final Map<String, Vu> PRESENCES = new ConcurrentHashMap<>(); private static final Map<String, Long> CONFLITS = new HashMap<>();

    static synchronized void demarrer(MinecraftServer s) {
        serveur = s; dehors = new Plages.Carte<>(); RESERVES.clear(); PRESENCES.clear(); CONFLITS.clear(); flou = Plages.VIDE; sale = false; fichier = Path.of("nexus", "registre", Univers.id(), "sortis.nbt").toAbsolutePath();
        // sans registre (perdu, ou monde ouvert sur une autre machine) on repart d'un endroit au hasard : jamais deux fois le même numéro
        depart = suivant = haut = (1L << 40) + (new java.security.SecureRandom().nextLong() >>> 6);
        try { Files.createDirectories(fichier.getParent()); if (Files.exists(fichier)) lire(NbtIo.readCompressed(fichier, NbtAccounter.unlimitedHeap())); } catch (IOException | RuntimeException e) { JOURNAL.error("Le registre des objets sortis ne se lit pas : on repart d'un neuf, sans refuser les anciens", e); try { Files.move(fichier, fichier.resolveSibling("sortis." + System.currentTimeMillis() + ".illisible")); } catch (IOException x) { /* tant pis */ } }
        if (haut > suivant) { flou = Plages.plus(flou, Plages.de(suivant, haut - 1)); suivant = haut; } if (flou.length > 512) flou = Arrays.copyOfRange(flou, flou.length - 512, flou.length);
    }
    static synchronized void arreter() { if (fichier == null) return; haut = suivant; sauver(); fichier = null; serveur = null; }
    static void tour() { boolean s; synchronized (Sortis.class) { s = sale && fichier != null; } if (s) Thread.ofVirtual().start(() -> { synchronized (Sortis.class) { if (sale && fichier != null) sauver(); } }); }
    private static void lire(CompoundTag t) { depart = t.getLong("depart"); suivant = t.getLong("suivant"); haut = t.getLong("haut"); flou = t.getLongArray("flou"); for (Tag x : t.getList("l", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; poser(c.getLongArray("r"), new Place(c.getString("h"), c.hasUUID("p") ? c.getUUID("p") : null, c.getString("g"), c.getBoolean("libre"))); } }
    private static byte[] octets() throws IOException {
        CompoundTag t = new CompoundTag(); t.putLong("depart", depart); t.putLong("suivant", suivant); t.putLong("haut", haut); t.putLongArray("flou", flou); Map<Place, List<long[]>> m = new LinkedHashMap<>(); for (var b : dehors.m.values()) m.computeIfAbsent(b.v(), k -> new ArrayList<>()).add(b.plage()); ListTag l = new ListTag();
        m.forEach((p, r) -> { CompoundTag c = new CompoundTag(); c.putString("h", p.h); if (p.p != null) c.putUUID("p", p.p); if (!p.g.isEmpty()) c.putString("g", p.g); if (p.libre) c.putBoolean("libre", true); c.putLongArray("r", r.stream().flatMapToLong(Arrays::stream).toArray()); l.add(c); }); t.put("l", l); return Voisins.octets(t);
    }
    private static void sauver() { try { Voyage.ecrire(fichier, octets()); sale = false; } catch (IOException e) { JOURNAL.error("Le registre des objets sortis ne s'écrit pas", e); } }

    // --- donner des numéros ---------------------------------------------------------------------------------------------
    private static String reserve(Place x) { return x.g + "|" + x.p; }
    private static boolean reserve(Place x, boolean ici) { return ici && x.p != null && !x.g.isEmpty(); }
    private static void oter(long[] r) { String moi = Origine.publique(); for (var b : dehors.dans(r)) if (b.v() != null && reserve(b.v(), b.v().h.equals(moi))) { long[] n = Plages.moins(RESERVES.getOrDefault(reserve(b.v()), Plages.VIDE), b.plage()); if (n.length == 0) RESERVES.remove(reserve(b.v())); else RESERVES.put(reserve(b.v()), n); } dehors.oter(r); sale = true; }
    private static void poser(long[] r, Place p) { oter(r); dehors.mettre(r, p); if (reserve(p, p.h.equals(Origine.publique()))) RESERVES.merge(reserve(p), r, Plages::plus); }
    private static long[] neufs(int n, Place p) {
        long[] r = Plages.de(suivant, suivant + n - 1); suivant += n; poser(r, p); if (suivant > haut) { haut = suivant + AVANCE; if (fichier != null) sauver(); } // noté avant d'être écrit : après une panne, « donné » et « à qui » vont ensemble
        if (dehors.m.size() > MAX) { while (dehors.m.size() > MAX * 9 / 10) oter(dehors.m.firstEntry().getValue().plage()); depart = dehors.m.firstKey(); } return r;
    }
    /** `n` exemplaires de `genre` partent dans le sac de ce joueur : toujours les mêmes numéros tant qu'ils ne sont pas partis pour de bon. Sans joueur : des neufs. */
    static synchronized long[] prendre(String genre, UUID p, int n) {
        String moi = Origine.publique(); if (p == null) return neufs(n, new Place(moi, null, "", false)); Place x = new Place(moi, p, genre, false); long[] r = Plages.premiers(RESERVES.getOrDefault(reserve(x), Plages.VIDE), n); int reste = n - (int) Plages.n(r); return reste == 0 ? r : Plages.plus(r, neufs(reste, x));
    }

    // --- juger ----------------------------------------------------------------------------------------------------------
    private static final int OUI = 0, TROP = 1, ATTENTE = 2;
    private static int juger(String qui, Plages.Carte.Bout<Place> b, String de, UUID par) {
        Place x = b.v(); String moi = Origine.publique(); if (x == null) return b.a() < depart || b.b() >= suivant || Plages.commun(flou, b.plage()).length > 0 ? OUI : TROP;
        if (x.libre || x.h.equals(qui) || par != null && par.equals(x.p) || x.h.equals(moi) && de.equals(moi) && x.p == null) return OUI; String cle = b.a() + "|" + qui;
        if (!x.h.equals(moi)) { Boolean la = present(x.h, b.plage()); if (la == null) return ATTENTE; if (la) return TROP; if (x.h.equals(de)) return OUI; }
        // un passage que quelqu'un ne nous a pas encore dit, ou une copie : on laisse à ceux qui savent le temps de parler
        long t = System.currentTimeMillis(); if (CONFLITS.size() > 10_000) CONFLITS.clear(); long depuis = CONFLITS.computeIfAbsent(cle, k -> t); return t - depuis >= PATIENCE && joignable(x.h, PATIENCE) && joignable(de, PATIENCE) ? TROP : ATTENTE;
    }
    private static boolean joignable(String cle, long depuis) { if (cle.equals(Origine.publique())) return true; Voisins.Voisin v = Voisins.parSignature(cle); return v != null && v.dims != null && System.currentTimeMillis() - v.depuis >= depuis; }
    /** Cet univers a-t-il encore l'un de ces numéros chez lui ? null : on vient de lui demander. Injoignable : non, on ne peut pas savoir. */
    private static Boolean present(String h, long[] r) {
        if (!joignable(h, 0)) return false; String k = h + "|" + r[0] + "-" + r[1]; long t = System.currentTimeMillis(); Vu v = PRESENCES.get(k); if (v != null && t - v.quand < 15_000) return v.la; Voisins.Voisin u = Voisins.parSignature(h); if (PRESENCES.size() > 10_000) PRESENCES.clear(); PRESENCES.put(k, new Vu(t, null)); CompoundTag q = new CompoundTag(); q.putLongArray("ou", r);
        Thread.ofVirtual().start(() -> { boolean la = false; try { var x = Voisins.demander(u, "/numeros", Voisins.octets(q)); if (x.code() == 200) la = Voisins.lire(Base64.getDecoder().decode(x.texte())).getLongArray("ici").length > 0; } catch (Exception e) { JOURNAL.debug("{} ne dit pas s'il les a : {}", u.id, e.toString()); } PRESENCES.put(k, new Vu(System.currentTimeMillis(), la)); }); return null;
    }
    /** Ce qu'un univers nous dit de nos exemplaires. La réponse part quand le registre est écrit. */
    static synchronized CompoundTag dire(String qui, CompoundTag q) {
        long[] trop = Plages.VIDE, attente = Plages.VIDE; ListTag l = q.getList("l", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(l.size(), 500); i++) {
            CompoundTag d = l.getCompound(i); long[] r = d.getLongArray("r"); if (!Plages.bonnes(r) || r.length != 2) continue; String de = d.getString("de"); UUID p = d.hasUUID("p") ? d.getUUID("p") : null, par = d.hasUUID("par") ? d.getUUID("par") : null;
            for (var b : dehors.dans(r)) switch (juger(qui, b, de, par)) { case TROP -> trop = Plages.plus(trop, b.plage()); case ATTENTE -> attente = Plages.plus(attente, b.plage());
                default -> { Place x = b.v(); if (x != null && d.getBoolean("passe") && !x.libre && !x.h.equals(de) && !x.h.equals(qui)) continue; Place n = new Place(qui, p, "", false); if (!n.equals(x)) poser(b.plage(), n); } }
        }
        for (String k : List.of("libre", "clos")) { long[] r = q.getLongArray(k); if (Plages.bonnes(r)) for (var b : dehors.dans(r)) if (b.v() != null && b.v().h.equals(qui)) { if (k.equals("clos")) oter(b.plage()); else poser(b.plage(), new Place(qui, null, "", true)); } }
        if (sale && fichier != null) sauver(); CompoundTag o = new CompoundTag(); o.putLongArray("trop", trop); o.putLongArray("attente", attente); return o;
    }
    /** Remis à cet univers par une porte : c'est lui qui les a, qu'il le dise ou non. */
    static synchronized void livre(CompoundTag t, String a) {
        String moi = Origine.publique(); if (a == null || moi.isEmpty() || !Numeros.contient(t)) return;
        Numeros.partout(t.copy(), (c, k) -> { if (k.numerote() && k.o.equals(moi)) for (var b : dehors.dans(k.n())) if (b.v() != null && b.v().h.equals(moi) && b.v().p == null) poser(b.plage(), new Place(a, null, "", false)); return k; });
    }
    /** Ils rentrent. Dans le sac d'un joueur, ils lui restent réservés : son sac d'avant et celui d'après disent la même chose. Sinon, ils sont clos. */
    static synchronized Avis rentrer(long[] r, UUID p, String de, String genre) {
        String moi = Origine.publique(); long[] trop = Plages.VIDE, attente = Plages.VIDE, oui = Plages.VIDE;
        // celui qui l'avait nous le rend lui-même : rien à demander
        for (var b : dehors.dans(r)) switch (b.v() != null && !de.equals(moi) && b.v().h.equals(de) ? OUI : juger(moi, b, de, p)) { case TROP -> trop = Plages.plus(trop, b.plage()); case ATTENTE -> attente = Plages.plus(attente, b.plage()); default -> oui = Plages.plus(oui, b.plage()); }
        if (attente.length == 0 && oui.length > 0) { if (p == null) oter(oui); else poser(oui, new Place(moi, p, genre, false)); } return new Avis(trop, attente);
    }
    static Voisins.Reponse repondre(Voisins.Voisin v, byte[] b) throws Exception {
        String qui = v.signe(); if (qui == null || Origine.publique().isEmpty() || serveur == null) return new Voisins.Reponse(409, "pas encore"); CompoundTag q = Voisins.lire(b), r; long[] ou = q.getLongArray("ou");
        if (ou.length > 0) { r = new CompoundTag(); r.putLongArray("ici", Plages.bonnes(ou) ? serveur.submit(() -> Sejour.ici(serveur, qui, ou)).get(10, java.util.concurrent.TimeUnit.SECONDS) : Plages.VIDE); } else r = dire(qui, q); return new Voisins.Reponse(200, Base64.getEncoder().encodeToString(Voisins.octets(r)));
    }
    /** Pour les essais : combien dehors, en combien de morceaux, et la taille du fichier. */
    static synchronized String etat() { long n = 0; Map<String, Long> m = new TreeMap<>(); String moi = Origine.publique(); for (var b : dehors.m.values()) { long k = b.b() - b.a() + 1; n += k; m.merge(b.v().h.equals(moi) ? "ici" : b.v().h.substring(0, Math.min(8, b.v().h.length())), k, Long::sum); } int t = 0; try { t = octets().length; } catch (IOException e) { /* zéro */ } return n + " sortis en " + dehors.m.size() + " morceaux, " + t + " octets " + m; }
    private Sortis() {}
}
