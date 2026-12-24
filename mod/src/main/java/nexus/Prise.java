package nexus;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Ce qui relie le Linux d'un ordinateur au jeu, et rien d'autre : une prise de texte (/dev/hvc0, commande `bion` et bureau) et, avec une carte Wi-Fi, un réseau entre ordinateurs proches.
 * La prise sait lire et changer le programme d'un bion branché en USB, dire qui est sur le réseau, et proposer une page au joueur assis devant : elle s'ouvre dans son jeu, jamais ici. Tout ce que Linux dit est vérifié comme venant d'un inconnu.
 */
public final class Prise {
    private static final int LIGNE = 400, LIGNES = 300;
    // --- la prise de texte -------------------------------------------------------------------------------------------------------
    /** Une demande tient en une ligne ; après « ecrire », le programme suit, jusqu'à une ligne « . ». La réponse : « ok » ou « non … », puis ses lignes, puis « . ». */
    private final StringBuilder ligne = new StringBuilder(); private List<String> corps; private String demande; private final ArrayDeque<Byte> sortie = new ArrayDeque<>(); final Queue<List<String>> venues = new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** Sur le fil des machines, après chaque tranche. */
    void lire(Unite u) {
        if (u.usb == null) return; for (int n = 0, v; n < 4096 && (v = u.usb.read()) != -1; n++) { if (v == '\r') continue; if (v != '\n') { if (octets.size() < LIGNE) octets.write(v); continue; } String l = octets.toString(StandardCharsets.UTF_8); octets.reset(); recu(l); }
        while (!sortie.isEmpty() && u.usb.canPutByte()) u.usb.putByte(sortie.poll()); u.usb.flush();
    }
    private final java.io.ByteArrayOutputStream octets = new java.io.ByteArrayOutputStream();
    private void recu(String l) {
        if (corps != null) { if (l.equals(".")) { corps.addFirst(demande); venir(corps); corps = null; } else if (corps.size() < LIGNES) corps.add(l); return; }
        l = l.strip(); if (l.isEmpty()) return; if (l.startsWith("ecrire")) { demande = l; corps = new ArrayList<>(); } else venir(List.of(l));
    }
    private void venir(List<String> l) { if (venues.size() < 4) venues.add(l); }
    private void dire(Unite u, List<String> l) { byte[] b = (String.join("\n", l) + "\n.\n").getBytes(StandardCharsets.UTF_8); u.demandes.add(() -> { if (sortie.size() < 65536) for (byte x : b) sortie.add(x); }); }

    private long derniere = -100, page = -100;
    /** Sur le fil du jeu : une demande tous les deux tours au plus. */
    void tour(Ordi.Marche m) {
        if (venues.isEmpty() || m.unite == null) return; ServerLevel l = m.cle.l(); long t = l.getGameTime(); if (t - derniere < 2) return; derniere = t; List<String> d = venues.poll(); String[] q = d.getFirst().strip().split("\\s+", 2); String a = q.length > 1 ? q[1] : ""; List<String> r = new ArrayList<>();
        try { switch (q[0]) { case "web" -> { web(m, a, t); r.add("ok"); } case "bions" -> { r.add("ok"); for (var b : bions(m)) r.add(nom(b)); } case "lire" -> { r.add("ok"); r.addAll(ecrit(plan(bion(m, a)))); } case "ecrire" -> { ecrire(m, a, d.subList(1, d.size())); r.add("ok"); } case "aide" -> { r.add("ok"); r.addAll(aide(a.isEmpty() && bions(m).isEmpty() ? null : plan(bion(m, a)))); }
            case "reseau" -> { r.add("ok"); for (Ordi.Marche o : voisins(m)) r.add(ip(o.plan.mac()) + " " + o.plan.nom() + " " + (int) Math.sqrt(o.cle.pos().distSqr(m.cle.pos())) + " m"); } default -> r.add("non demande inconnue"); }
        } catch (IllegalStateException | NumberFormatException e) { r.clear(); r.add("non " + ("" + e.getMessage()).replace('\n', ' ')); } dire(m.unite, r);
    }

    // --- le navigateur : chez le joueur --------------------------------------------------------------------------------------------
    private void web(Ordi.Marche m, String u, long t) {
        if (u.length() > 300 || !Page.sure(u)) throw new IllegalStateException("adresse refusée : il faut https et un vrai nom de site"); if (m.plan.mac() == null) throw new IllegalStateException("il faut une carte Wi-Fi");
        if (!Internet.regle.partout() && !Toile.chemin(m.cle.l(), Vec3.atCenterOf(m.cle.pos())).internet()) throw new IllegalStateException("pas d'Internet ici : il faut une grande antenne sur ce réseau"); if (t - page < 40) throw new IllegalStateException("attends deux secondes"); page = t;
        for (UUID j : m.mains.keySet()) if (m.cle.l().getServer().getPlayerList().getPlayer(j) instanceof ServerPlayer p && p.connection.hasChannel(Page.T)) PacketDistributor.sendToPlayer(p, new Page(u));
    }
    /** Une page proposée à qui est devant l'ordinateur : son jeu lui demande avant de l'ouvrir. */
    public record Page(String adresse) implements CustomPacketPayload {
        static final Type<Page> T = new Type<>(Registre.id("ordi_page")); static final StreamCodec<RegistryFriendlyByteBuf, Page> C = StreamCodec.of((b, v) -> b.writeUtf(v.adresse, 400), b -> new Page(b.readUtf(400))); @Override public Type<Page> type() { return T; }
        /** https et un nom de site public : jamais une machine du réseau du joueur. */
        public static boolean sure(String u) { try { var i = java.net.URI.create(u); String h = i.getHost(); return "https".equals(i.getScheme()) && h != null && i.getUserInfo() == null && i.getPort() == -1 && h.matches("(?i)([a-z0-9-]+\\.)+[a-z][a-z0-9-]+") && !h.matches("(?i).*\\.(local|lan|home|internal|localhost|intranet|corp|box|arpa)"); } catch (IllegalArgumentException e) { return false; } }
    }

    // --- le bion au bout du câble ---------------------------------------------------------------------------------------------------
    private static Plan plan(CadreBE.Noeud n) { return Plan.lire(Univers.connue(n.p().pose.id()).brut().getAsJsonObject("plan")); }
    private static String nom(CadreBE.Noeud n) { return plan(n).nom; }
    /** Les bions programmables qu'un câble USB-C relie à cette machine, dans l'ordre où on les trouve. */
    private static List<CadreBE.Noeud> bions(Ordi.Marche m) {
        List<CadreBE.Noeud> r = new ArrayList<>(); for (Ordi.Bout o : Ordi.bouts(m)) for (var n : o.b().relies(o.p())) if (r.size() < 32 && r.stream().noneMatch(x -> x.p() == n.p()) && Univers.connue(n.p().pose.id()) instanceof Univers.Def d && Plans.est(d) && !Etabli.prototype(n.p().pose.id())) { Plan p = Plan.lire(d.brut().getAsJsonObject("plan")); if (!p.libre() || p.puce()) r.add(n); } return r;
    }
    private static CadreBE.Noeud bion(Ordi.Marche m, String q) {
        var l = bions(m); if (l.isEmpty()) throw new IllegalStateException("aucun bion branché : relie sa prise USB-C à l'ordinateur"); if (q.isEmpty()) return l.getFirst(); if (q.matches("\\d{1,3}")) { int i = Integer.parseInt(q); if (i >= 1 && i <= l.size()) return l.get(i - 1); } for (var n : l) if (nom(n).equalsIgnoreCase(q)) return n; throw new IllegalStateException("pas de bion « " + q + " » branché");
    }
    private static void ecrire(Ordi.Marche m, String q, List<String> t) {
        var n = bion(m, q); Plan p = plan(n).copie(); List<Plan.Bloc> neufs = lit(t); if (neufs.equals(p.blocs)) return; ServerPlayer j = null; for (UUID u : m.mains.keySet()) if (m.cle.l().getServer().getPlayerList().getPlayer(u) instanceof ServerPlayer x) j = x; if (j == null && !Ordi.eveil) throw new IllegalStateException("il faut quelqu'un au clavier");
        BlockPos ou = n.be().getBlockPos(); if (j != null && !(j.mayBuild() && j.serverLevel().mayInteract(j, ou))) throw new IllegalStateException("tu ne peux rien changer ici"); String regle = Plans.regle.fabriquer(); if (j != null && (regle.equals("personne") || regle.equals("admins") && !j.hasPermissions(2))) throw new IllegalStateException("cet univers ne laisse pas programmer");
        p.blocs.clear(); p.blocs.addAll(neufs); p.version = Math.min(9999, p.version + 1); if (j != null) { String moi = Plan.propre(j.getScoreboardName(), 32); if (p.auteurs.isEmpty() || !p.auteurs.getLast().equals(moi)) { if (p.auteurs.size() >= 8) p.auteurs.remove(1); p.auteurs.add(moi); } }
        String non = Plan.refus(p); if (non == null && j != null) non = Plans.plein(j, p); if (non != null) throw new IllegalStateException(non); if (n.p().pose.montee()) throw new IllegalStateException("démonte-le d'abord : il est vissé sur un autre"); n.p().reglage.remove("m"); if (!n.be().transformer(n.p(), Plans.inscrire(p, false))) throw new IllegalStateException("il n'a pas la place"); n.be().rafraichir();
    }

    // --- un programme en texte : une étape par ligne, chacune mène à la suivante ------------------------------------------------------
    static List<String> ecrit(Plan p) {
        List<String> r = new ArrayList<>(); r.add("# " + p.nom); int n = p.blocs.size(); boolean[] cite = new boolean[n]; List<Integer> ordre = new ArrayList<>(); boolean[] vu = new boolean[n];
        // chaque départ, puis tout ce qui en découle
        for (int i = 0; i < n; i++) if (p.blocs.get(i).sorte().quand) suivre(p, i, ordre, vu); for (int i = 0; i < n; i++) suivre(p, i, ordre, vu);
        for (int k = 0; k < n; k++) if (!simple(p, ordre, k)) for (int v : p.blocs.get(ordre.get(k)).vers()) cite[v] = true;
        for (int k = 0; k < n; k++) {
            int i = ordre.get(k); var b = p.blocs.get(i); if (b.sorte().quand && k > 0) r.add(""); StringBuilder s = new StringBuilder(cite[i] ? "e" + (i + 1) + ": " : b.sorte().quand ? "" : "  "); s.append(b.sorte().id()); if (b.sorte().min != b.sorte().max) s.append(' ').append(b.sorte().duree() && b.p() % 10 != 0 ? b.p() / 10 + "." + b.p() % 10 : b.sorte().duree() ? "" + b.p() / 10 : "" + b.p());
            if (!simple(p, ordre, k)) { s.append(" -> "); s.append(b.vers().isEmpty() ? "rien" : String.join(", ", b.vers().stream().map(v -> "e" + (v + 1)).toList())); } r.add(s.toString());
        } return r;
    }
    private static void suivre(Plan p, int i, List<Integer> ordre, boolean[] vu) { while (!vu[i]) { vu[i] = true; ordre.add(i); int s = -1; for (int v : p.blocs.get(i).vers()) if (!vu[v]) { s = v; break; } if (s < 0) return; i = s; } }
    /** Mène-t-elle juste à la ligne d'après (ou à rien, quand la suivante est un départ ou la fin) ? */
    private static boolean simple(Plan p, List<Integer> ordre, int k) { var v = p.blocs.get(ordre.get(k)).vers(); boolean fin = k + 1 >= ordre.size() || p.blocs.get(ordre.get(k + 1)).sorte().quand; return fin ? v.isEmpty() : v.size() == 1 && v.getFirst().equals(ordre.get(k + 1)); }
    static List<Plan.Bloc> lit(List<String> t) {
        record L(int n, Programme.Sorte s, int p, String vers) {} List<L> l = new ArrayList<>(); Map<String, Integer> noms = new HashMap<>(); int n = 0;
        for (String x : t) {
            n++; int d = x.indexOf('#'); String s = (d >= 0 ? x.substring(0, d) : x).strip(); if (s.isEmpty()) continue; d = s.indexOf(':'); if (d > 0) { String e = s.substring(0, d).strip(); if (!e.matches("\\w{1,20}") || noms.put(e, l.size()) != null) throw faute(n, "étiquette « " + e + " »"); s = s.substring(d + 1).strip(); }
            String vers = null; d = s.indexOf("->"); if (d >= 0) { vers = s.substring(d + 2).strip(); s = s.substring(0, d).strip(); } String[] m = s.split("\\s+"); var q = Programme.Sorte.de(m[0].toLowerCase(Locale.ROOT)); if (q == null) throw faute(n, "« " + m[0] + " » inconnu (bion aide)"); int p = q.defaut;
            if (m.length > 1) try { double v = Double.parseDouble(m[1].replace(',', '.')); p = (int) Math.round(q.duree() ? v * 10 : v); } catch (NumberFormatException e) { throw faute(n, "« " + m[1] + " » n'est pas un nombre"); } if (p < q.min || p > q.max) throw faute(n, q.id() + " : de " + borne(q, q.min) + " à " + borne(q, q.max)); l.add(new L(n, q, p, vers)); if (l.size() > Plan.BLOCS_MAX) throw faute(n, Plan.BLOCS_MAX + " étapes au plus");
        }
        List<Plan.Bloc> r = new ArrayList<>(); int x = 20, y = 0; for (int i = 0; i < l.size(); i++) {
            L e = l.get(i); TreeSet<Integer> v = new TreeSet<>(); if (e.vers == null) { if (i + 1 < l.size() && !l.get(i + 1).s.quand) v.add(i + 1); } else if (!e.vers.equals("rien")) for (String w : e.vers.split("[,\\s]+")) { Integer k = noms.get(w); if (k == null) throw faute(e.n, "« " + w + " » n'existe pas"); if (l.get(k).s.quand) throw faute(e.n, "un départ n'a pas d'entrée"); v.add(k); } if (v.size() > Plan.LIENS_MAX) throw faute(e.n, Plan.LIENS_MAX + " suites au plus");
            if (e.s.quand && i > 0) { x += 170; y = 0; } r.add(new Plan.Bloc(e.s, e.p, Math.min(x, 2000), Math.min(20 + 40 * y++, 2000), List.copyOf(v))); } return r;
    }
    private static String borne(Programme.Sorte q, int v) { return q.duree() ? v / 10. + " s" : "" + v; }
    private static IllegalStateException faute(int n, String t) { return new IllegalStateException("ligne " + n + " : " + t); }
    /** Ce que ce bion sait faire, avec ses composants ; sans bion, tout. */
    private static List<String> aide(Plan p) { List<String> r = new ArrayList<>(); for (var s : Programme.Sorte.values()) if (p == null || s.besoin.isEmpty() || s.besoin.equals("contact") || p.fait(s.besoin) || p.sens(s.besoin)) r.add(String.format("%-16s %s%s", s.id(), s.nom, s.min == s.max ? "" : " (" + borne(s, s.min) + " à " + borne(s, s.max) + ")")); return r; }

    // --- le Wi-Fi : des trames d'un ordinateur à l'autre, dans le jeu seulement --------------------------------------------------------
    private static final int PORTEE = 64; private volatile List<Ordi.Marche> pres = List.of(); private long credit = System.nanoTime();
    static String ip(byte[] mac) { return "10.77." + (mac[4] & 255) + "." + Math.clamp(mac[5] & 255, 1, 254); }
    private static List<Ordi.Marche> voisins(Ordi.Marche m) { List<Ordi.Marche> r = new ArrayList<>(); if (m.plan.mac() != null) for (Ordi.Marche o : Ordi.MARCHES) if (o != m && o.plan.mac() != null && o.cle.l() == m.cle.l() && o.cle.pos().closerThan(m.cle.pos(), PORTEE)) r.add(o); return r; }
    /** Sur le fil du jeu : qui l'entend maintenant. */ void regarder(Ordi.Marche m) { pres = voisins(m); }
    /** Sur le fil des machines : ses trames partent aux autres. 1 Mo par seconde au plus ; au-delà elles se perdent, comme en vrai. */
    void trames(Unite u) {
        if (u.reseau == null) return; for (int i = 0; i < 32; i++) { byte[] t = u.reseau.readEthernetFrame(); if (t == null) return; if (t.length < 14 || t.length > 1600) continue; long n = System.nanoTime(); credit = Math.max(credit, n - 50_000_000L); if (credit > n) continue; credit += t.length * 1000L;
            for (Ordi.Marche o : pres) { Unite v = o.unite; if (v == null || v == u || v.reseau == null || o.dort) continue; if ((t[0] & 1) == 0 && !Arrays.equals(t, 0, 6, o.plan.mac(), 0, 6)) continue; if (v.demandes.size() < 256) v.demandes.add(() -> v.reseau.writeEthernetFrame(t)); } }
    }
}
