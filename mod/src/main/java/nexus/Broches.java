package nexus;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Les broches d'une face ou d'une plaque d'essai : numérotées, chacune porte une LED ou un bouton. Une seule ligne DATA les pilote toutes,
 * depuis un bion programmé du même groupe (blocs « broche »). Sans programme, un bouton donne un signal comme les autres.
 */
final class Broches {
    static final String PRISE = "broche"; private static final Map<String, String> GENRES = new ConcurrentHashMap<>();
    static void oublier() { GENRES.clear(); }
    /** « led », « bouton », ou vide. */
    static String genre(String id) { return id.indexOf(':') < 0 ? "" : GENRES.computeIfAbsent(id, k -> Univers.ici(k) ? Univers.texte(Univers.connue(k).brut(), "broche", "") : ""); }
    static void verifier(com.google.gson.JsonObject o) { if (o.has("broche") && !Set.of("led", "bouton").contains(Univers.texte(o, "broche", ""))) throw new IllegalStateException("broche : led ou bouton"); }
    /** Un signal du groupe ne l'allume pas : elle n'écoute que sa broche. */
    static boolean led(Posee p) { return genre(p.pose.id()).equals("led"); }
    /** Son numéro, dès 1 ; 0 : elle n'est pas sur une broche. */
    static int numero(CadreBE b, Posee x) {
        for (Posee t : b.poses()) { if (t == x) continue; int n = 0; for (var l : Montage.places(List.of(t), x.pose.bion())) { if (!l.accroche().type().equals(PRISE)) continue; n++; for (int k = 0; k < 4; k++) if (x.pose.equals(Montage.monter(x.pose.bion(), l, k))) return n; } } return 0;
    }
    /** On appuie : les programmes du groupe l'apprennent. Faux : aucun ne l'attend. */
    static boolean presser(CadreBE b, Posee x) {
        int n = numero(b, x); boolean fait = false; if (n > 0) for (var m : b.relies(x)) { var k = Programme.de(m.p().pose.id()); if (k == null || !k.a(Programme.Sorte.BROCHE_APPUI)) continue; Programme.evenement(m.be(), m.p(), Programme.Sorte.BROCHE_APPUI, n); fait = true; } return fait;
    }
    /** Allume, éteint, ou change (null) les LED de cette broche dans tout le groupe. */
    static void mettre(CadreBE b, Posee de, int n, Boolean v) { for (var m : b.relies(de)) if (led(m.p()) && numero(m.be(), m.p()) == n) { boolean w = v == null ? !m.p().bascule : v; if (m.p().bascule != w) { m.p().bascule = w; m.be().setChanged(); m.be().rafraichir(); } } }
    private Broches() {}
}
