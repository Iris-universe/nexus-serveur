package nexus.client.aisance;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.internal.MCEFDownloadListener;

/** Chromium (cinq programmes, 0,3 Go) ne démarre que quand une page s'ouvre, une seule fois, et sans jamais faire attendre le jeu (mixin/Greffe). Cette classe n'est chargée que si MCEF est là. */
public final class Paresse {
    private static int images; private static boolean essaye; private static String panne;
    /** Prêt à ouvrir une page ? À demander à chaque image : la première laisse le temps d'afficher « démarre ». */
    public static boolean pret() {
        if (MCEF.isInitialized()) return true; var t = MCEFDownloadListener.INSTANCE; if (essaye || t.isFailed() || !t.isDone() || ++images < 3) return false; essaye = true; long d = System.nanoTime(); boolean oui = false; var j = com.mojang.logging.LogUtils.getLogger();
        try { oui = !Boolean.getBoolean("nexus.essai.sans-navigateur") && MCEF.initialize(); } catch (Throwable e) { j.error("[nexus] navigateur", e); }
        if (!oui) panne = "Le navigateur n'a pas démarré. Relance le jeu pour réessayer."; j.info("[nexus] navigateur {} en {} ms", oui ? "prêt" : "en panne", (System.nanoTime() - d) / 1_000_000); return oui;
    }
    /** Pourquoi il ne viendra pas ; null : il vient. */
    public static String panne() { return panne != null ? panne : !MCEF.isInitialized() && MCEFDownloadListener.INSTANCE.isFailed() ? "Le navigateur n'a pas pu se télécharger. Relance le jeu pour réessayer." : null; }
    public static String attente() { var t = MCEFDownloadListener.INSTANCE; return t.isDone() ? "Le navigateur démarre…" : "Le navigateur se télécharge… " + Math.round(t.getProgress() * 100) + " %"; }
    private Paresse() {}
}
