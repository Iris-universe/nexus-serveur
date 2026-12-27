package nexus.client.aisance;

/** Le navigateur attend qu'on ait besoin de lui (mixin/ip/NavigateurMixin). */
public final class Paresse {
    public static volatile boolean voulu; private static boolean essaye;
    /** Une page va s'ouvrir. Une seule tentative : s'il ne démarre pas, il ne démarrera pas mieux à l'image suivante. */
    public static void reveiller(java.util.function.BooleanSupplier demarrer) { if (essaye) return; essaye = voulu = true; long t = System.nanoTime(); boolean oui = demarrer.getAsBoolean(); com.mojang.logging.LogUtils.getLogger().info("[nexus] navigateur {} en {} ms", oui ? "prêt" : "absent", (System.nanoTime() - t) / 1_000_000); }
    private Paresse() {}
}
