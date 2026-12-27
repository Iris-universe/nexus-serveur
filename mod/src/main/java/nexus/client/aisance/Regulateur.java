package nexus.client.aisance;

/** La qualité baisse d'un cran quand le jeu rame, et remonte prudemment. Un tour par seconde, avec les images de la seconde. Rien du jeu ici : il s'essaie seul. */
public final class Regulateur {
    /** Du moins visible au plus visible : ce qui se remarque le plus part en dernier. */ public static final int CRANS = 5;
    private int cran, lent, vite, patience = 20, depuis = 99;
    public int cran() { return cran; }
    public void remettre() { cran = lent = vite = 0; patience = 20; depuis = 99; }
    /**
     * @param ips images de cette seconde @param pire la plus longue, en ms @param plafond ce que le joueur ou son écran permet (260 : rien) @return vrai si le cran a changé
     */
    public boolean seconde(int ips, float pire, int plafond) {
        depuis++; int but = Math.min(60, plafond); boolean rame = ips < but * .8, aise = plafond <= 120 ? ips >= plafond * .95 : ips > but * 1.35;
        lent = rame ? lent + (ips < but * .5 ? 2 : 1) : Math.max(0, lent - 1); vite = aise && pire < 60 ? vite + 1 : 0;
        if (lent >= 4 && cran < CRANS && depuis >= 4) { if (depuis < 25) patience = Math.min(600, patience * 2); /* remonté trop tôt */ cran++; lent = vite = 0; depuis = 0; return true; }
        if (vite >= patience && cran > 0) { cran--; vite = lent = 0; depuis = 0; return true; } return false;
    }
}
