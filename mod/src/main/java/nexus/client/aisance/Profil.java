package nexus.client.aisance;

import java.util.Locale;

/**
 * Ce qu'un PC accepte de dessiner. Le premier lancement en choisit un d'après la machine ; ce sont aussi les bornes que le jeu impose à tout serveur, qui n'y peut rien.
 * Rien du jeu ici : la règle s'essaie seule.
 */
public enum Profil {
    //    vue porte étages creatures simples loin(blocs) particules/tour image pixels(M) Mo/s décors portes voix
    LEGER(8, 4, 2, 60, 120, 40, 40, 512, 24, 4, 48, 3, 12), NORMAL(12, 8, 2, 200, 300, 64, 200, 1024, 64, 12, 64, 6, 20), BEAU(16, 32, 3, 1000, 1000, 128, 1000, 4096, 256, 64, 128, 16, 32);
    /** Distance de vue, en tronçons. */ public final int vue;
    /** Au plus loin qu'on voit par une porte, en tronçons. */ public final int porte;
    /** Une porte vue dans une porte : combien de fois. */ public final int etages;
    /** Créatures dessinées en entier, les plus proches ; puis en silhouettes ; au-delà, rien. */ public final int creatures, simples;
    /** Où s'arrêtent les créatures, en blocs. */ public final int loin;
    /** Nouvelles particules par tour. */ public final int particules;
    /** Côté le plus grand d'une image reçue ; et tout ce qu'un serveur peut envoyer d'images, en millions de points. */ public final int image, pixels;
    /** Données lues par seconde. */ public final int debit;
    /** Blocs animés (coffres, machines) : jusqu'où, en blocs. */ public final int machines;
    /** Portes qui montrent l'autre monde en direct, dans une image : les plus proches. */ public final int portes;
    /** Sons d'autres mondes en même temps. */ public final int voix;
    Profil(int v, int p, int e, int c, int s, int l, int pa, int i, int px, int d, int m, int po, int vo) { portes = po; voix = vo; vue = v; porte = p; etages = e; creatures = c; simples = s; loin = l; particules = pa; image = i; pixels = px; debit = d; machines = m; }

    /** La puce graphique est dans le processeur : elle partage sa mémoire et sa chaleur avec le reste. */
    public static boolean integree(String puce) {
        String p = puce.toLowerCase(Locale.ROOT); if (p.contains("llvmpipe") || p.contains("softpipe") || p.contains("swiftshader") || p.contains("microsoft basic") || p.contains("gdi generic")) return true;
        if (p.contains("nvidia") || p.contains("geforce") || p.contains("quadro") || p.contains("apple")) return false; if (p.contains("intel")) return !p.matches(".*\\barc\\b.*\\b[ab]\\d{3}\\b.*");
        // AMD nomme ses cartes « RX 6600 », « Pro W… », et ses puces intégrées « Radeon Graphics », « Vega 8 Graphics », « 780M », « R5 Graphics »
        if (p.contains("radeon") || p.contains("amd")) return !p.matches(".*\\b(rx ?(vega ?)?\\d{2,4}|pro w?\\d{4}|vii|hd [4-7][5-9]\\d{2}|r[79] (2|3)\\d{2}|r9 .*)\\b.*"); return true;
    }
    /** @param ram celle de la machine, en Mo ; 0 : inconnue. @param tas ce que le jeu peut prendre, en Mo */
    public static Profil deviner(String puce, int fils, long ram, long tas) {
        boolean i = integree(puce); if (i || fils <= 4 || ram > 0 && ram < 10_000 || tas < 2600) return LEGER;
        String p = puce.toLowerCase(Locale.ROOT); boolean forte = p.matches(".*\\brtx\\b.*|.*\\brx ?[6-9]\\d{3}\\b.*"); return forte && fils >= 12 && (ram == 0 || ram > 15_000) ? BEAU : NORMAL;
    }
}
