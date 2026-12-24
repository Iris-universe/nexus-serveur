package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.Direction;

/**
 * Ce qu'une pièce de machine a de physique : la tension qu'elle demande ou qu'elle donne, la chaleur dont elle vit, la chimie de ses accus, le geste qu'elle fait.
 * Tout vient de `machine`, dans son fichier ; rien n'est propre à une pièce (docs/ARCHITECTURE.md, « Tension, chaleur et gestes »).
 */
record Nature(/** 12 : elle ne marche qu'avec du 12 V, et ne prend rien sans lui. */ int volts, /** Watts de 12 V qu'elle donne au plus à sa machine. */ int douze,
              /** Elle fait du courant avec un écart de température : watts au plus, degrés qu'il faut pour ça. null : non. */ int[] chaud, /** Le côté qu'elle chauffe, sur sa forme au repos ; l'autre est le froid. */ Direction cote,
              /** "li", "fer" ou "condo". */ String chimie, /** Elle garde sa machine à bonne température, et arrête les explosions. */ boolean abri, /** Un geste (Actionneur), ou "". */ String geste, /** Un signal, une radio ou un infrarouge la commande. */ boolean telecommande, /** Une roue, une patte, un propulseur (Robot). null : non. */ Robot.Appui appui, /** Une face d'amarrage (Amarrage). */ boolean amarrage, /** Repliée, elle s'ouvre sous tension : "ailes" ou "tiges" (client/Ailes) ; "" : non. */ String deplie, /** Un jeu à deux moitiés : "baby-foot" (BabyFoot) ; "" : non. */ String jeu) {
    static final Nature RIEN = new Nature(5, 0, null, Direction.NORTH, "li", false, "", false, null, false, "", "");
    static Nature lire(JsonObject o) {
        int v = n(o, "volts", 5, 5, 12); if (v != 5 && v != 12) throw new IllegalStateException("machine : volts 5 ou 12"); JsonObject c = o.has("chaud") ? o.getAsJsonObject("chaud") : null;
        Direction d = c == null ? Direction.NORTH : Connecteur.cote(Univers.texte(c, "cote", "nord")); if (d == null) throw new IllegalStateException("chaud : cote = nord, sud, est, ouest, haut ou bas");
        String deplie = Univers.texte(o, "deplie", ""); if (!Set.of("", "ailes", "tiges").contains(deplie)) throw new IllegalStateException("machine : deplie = ailes ou tiges");
        String jeu = Univers.texte(o, "jeu", ""); if (!Set.of("", "baby-foot").contains(jeu)) throw new IllegalStateException("machine : jeu = baby-foot");
        String chimie = o.has("reserve") ? Univers.texte(o.getAsJsonObject("reserve"), "chimie", "li") : "li", g = Univers.texte(o, "geste", "");
        if (!Set.of("li", "fer", "condo").contains(chimie)) throw new IllegalStateException("reserve : chimie = li, fer ou condo"); if (!g.isEmpty() && !Actionneur.GESTES.contains(g)) throw new IllegalStateException("machine : geste parmi " + String.join(", ", new TreeSet<>(Actionneur.GESTES)));
        return new Nature(v, n(o, "douze", 0, 0, 1000), c == null ? null : new int[]{n(c, "watts", 1, 1, 1_000_000), n(c, "pour", 250, 1, 2000)}, d, chimie, o.has("abri") && o.get("abri").getAsBoolean(), g, o.has("telecommande") && o.get("telecommande").getAsBoolean(), o.has("appui") ? Robot.Appui.lire(o.getAsJsonObject("appui")) : null, o.has("amarrage") && o.get("amarrage").getAsBoolean(), deplie, jeu);
    }
    private static int n(JsonObject o, String k, int d, int min, int max) { int v = o.has(k) ? o.get(k).getAsInt() : d; if (v < min || v > max) throw new IllegalStateException("machine : " + k + " de " + min + " à " + max); return v; }
    boolean condo() { return chimie.equals("condo"); }
    /** Une pièce qui chauffe ou refroidit exprès tient aussi ses voisines à bonne température. */
    boolean tiede(Posee p) { return abri || (geste.equals("froid") || geste.equals("chaud")) && !Automate.arretee(p); }

    /** Pourquoi cette pièce n'a pas son 12 V ; null : elle l'a, ou n'en veut pas. */
    static String manque(CadreBE b, Posee p) {
        var r = Univers.role(p.pose.id()); if (r == null || r.nature().volts < 12) return null; int a = 0, veut = 0;
        for (var n : b.relies(p)) { var q = Univers.role(n.p().pose.id()); if (q == null) continue; a += q.nature().douze; if (q.nature().volts == 12 && (n.p() == p || !Automate.arretee(n.p()))) veut += q.watts(); }
        return a == 0 ? "Il demande du 12 V : clipse un bion 12 V, un USB-C PD ou un dock 5 + 12 V" : veut > a ? "Pas assez de 12 V : " + veut + " W demandés, " + a + " W au plus" : null;
    }
}
