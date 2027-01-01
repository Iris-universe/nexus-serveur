package nexus.scene;

/**
 * La forme d'un trou de ver, et ce qu'elle fait à la lumière (docs/TROU-DE-VER.md). ds² = −dt² + dl² + r(l)² (dθ² + sin²θ dφ²) : l est la distance parcourue, négative de l'autre côté ; r(l) le rayon de la sphère qu'on y trouve, jamais plus petit que celui de la gorge.
 * Deux formes connues servent à vérifier : celle d'Ellis (1973), r² = ρ² + l², qui a une solution exacte ; et celle du film Interstellar (James, von Tunzelmann, Franklin, Thorne, 2015, éq. 5), avec sa longueur et la largeur où l'espace s'incurve.
 * La nôtre est bornée, comme Morris et Thorne (1988) le demandent à un trou de ver où l'on passe : la matière exotique reste près de la gorge, et au-delà l'espace est exactement plat. dr/dl = 1 − (1 − d/L)ⁿ jusqu'à L, puis 1.
 * Tout est en rayons de gorge (ρ = 1). Un rayon garde b = r sin ψ tout du long ; il ne reste à savoir que l'angle qu'il balaie autour de la bouche. Cet angle est mis en tables une fois, la carte graphique n'a plus qu'à les lire. Sans rien de Minecraft ni de la carte graphique.
 */
public final class Metrique {
    /** Moitié de la longueur de la gorge ; douceur de ses bords (0 : Ellis). */ public final double a, m; private final boolean ellis; /** Bornée : jusqu'où l'espace est courbé, et à quelle allure il s'aplatit ; 0 : sans fin. */ private final double L; private final int n;
    private Metrique(double a, double m, boolean e, double L, int n) { this.a = a; this.m = m; ellis = e; this.L = L; this.n = n; }
    public static Metrique ellis() { return new Metrique(0, 0, true, 0, 0); }
    /** longueur : 2a ; largeur : W, la distance où la pente passe de la verticale à 45° (W = 1,42953 M). */ public static Metrique interstellar(double longueur, double largeur) { return new Metrique(longueur / 2, largeur / 1.42953, false, 0, 0); }
    public static Metrique bornee(double longueur, double L, int n) { return new Metrique(longueur / 2, L / (n + 1), false, L, n); }
    /** La nôtre : assez douce pour qu'on voie le décor se courber autour, et plate à moins de trois mètres, pour que le monde soit le monde dès qu'on s'écarte. */ public static Metrique jeu() { return bornee(.01, 1.5, 6); }
    /** Le rayon de la sphère hors de laquelle l'espace est exactement plat ; infini pour les deux autres formes. */ public double bord() { return L > 0 ? 1 + L - m : Double.POSITIVE_INFINITY; }

    /** r − ρ, à d de la sortie de la gorge : sans perdre ses décimales quand d est minuscule. */
    private double enPlus(double d) { if (d <= 0) return 0; if (ellis) return d * d / (Math.sqrt(1 + d * d) + 1); if (L > 0) { double u = d / L; return u >= 1 ? d - m : u < 1e-3 ? L * n * u * u / 2 * (1 - (n - 1) * u / 3 * (1 - (n - 2) * u / 4 * (1 - (n - 3) * u / 5))) : d - m * (1 - Math.pow(1 - u, n + 1)); } double x = 2 * d / (Math.PI * m); return m * (x < 1e-3 ? x * x / 2 - x * x * x * x / 12 : x * Math.atan(x) - Math.log1p(x * x) / 2); }
    public double rayon(double l) { return 1 + enPlus(Math.abs(l) - a); }
    /** dr/dl, du côté positif. */ public double pente(double l) { double d = Math.abs(l) - a; if (d <= 0) return 0; if (L > 0) return d >= L ? 1 : -Math.expm1(n * Math.log1p(-d / L)); return ellis ? d / Math.sqrt(1 + d * d) : 2 / Math.PI * Math.atan(2 * d / (Math.PI * m)); }
    /** d²r/dl² : ce que la matière exotique doit creuser, et ce qui écarte les deux bouts d'un corps qui passe. */ public double courbure(double l) { double d = Math.abs(l) - a; if (d < 0) return 0; if (ellis) return Math.pow(1 + d * d, -1.5); if (L > 0) return d >= L ? 0 : n / L * Math.pow(1 - d / L, n - 1); double x = 2 * d / (Math.PI * m); return 4 / (Math.PI * Math.PI * m) / (1 + x * x); }
    /** La distance à la gorge de la sphère de rayon r. */
    public double distance(double r) { if (r <= 1) return a; if (ellis) return Math.sqrt((r - 1) * (r + 1)); double h = r - 1, d = h < m * 1e-4 ? Math.sqrt(2 * h / courbure(a)) : h + m; if (L > 0 && h + m >= L) return a + h + m; for (int i = 0; i < 60; i++) { double e = (enPlus(d) - h) / Math.max(pente(a + d), 1e-9); d = Math.max(d - e, d / 4); if (Math.abs(e) < 1e-14 * d) break; } return a + d; }

    // --- l'angle balayé ------------------------------------------------------------------------------------------------------------
    private static final int N = 48; private static final double[] DX = new double[2 * N + 1], DP = new double[2 * N + 1];
    static { double h = 3.3 / N; for (int i = -N; i <= N; i++) { double t = i * h, s = Math.PI / 2 * Math.sinh(t), c = Math.cosh(s); /* distance au bord gauche, de 0 à 1 */ DX[i + N] = s < 0 ? 1 / (1 + Math.exp(-2 * s)) : 1 - 1 / (1 + Math.exp(2 * s)); DP[i + N] = h * Math.PI / 4 * Math.cosh(t) / (c * c); } }
    /** De l0 ≥ 0 jusqu'à l'infini, pour un rayon d'impact b ≤ r(l0) : ∫ b dl / (r √(r² − b²)). */
    public double balaye(double l0, double b) {
        if (b <= 0) return 0; if (L > 0 && l0 - a >= L) return Math.asin(Math.min(1, b / rayon(l0))); /* tout droit */ double q = 0, d0 = l0 - a; if (d0 < 0) { q = -d0 * b / Math.sqrt(Math.max(1e-300, (1 - b) * (1 + b))); d0 = 0; }
        double r0 = 1 + enPlus(d0), coupe = Math.max(2, 1.5 * r0), d1 = this.L > 0 ? this.L : distance(coupe) - a, dt = b > 1 ? distance(b) - a : 0, p = b > 1 ? pente(a + dt) : 0, c = b > 1 ? courbure(a + dt) : 0, L = d1 - d0; /* près de la gorge, puis au loin */
        for (int i = 0; i <= 2 * N; i++) { double e = L * DX[i], d = d0 + e, r = 1 + enPlus(d), f; if (b <= 1) f = (1 - b) + enPlus(d); else { double g = (d0 - dt) + e; if (d0 - dt < 1e-9) g = e; f = g < 1e-4 * Math.max(dt, 1e-6) ? p * g + c * g * g / 2 : r - b; } q += DP[i] * L * b / (r * Math.sqrt(Math.max(1e-300, f * (r + b)))); }
        double t1 = Math.asin(b / (1 + enPlus(d1))); if (this.L > 0) return q + t1; /* plat : un rayon droit */ for (int i = 0; i <= 2 * N; i++) { double t = t1 * DX[i]; if (t < 1e-12) { q += DP[i] * t1; continue; } q += DP[i] * t1 / pente(distance(b / Math.sin(t))); } return q;
    }
    /** D'un bord de l'univers au plus près de la bouche (b > 1), ou jusqu'au milieu de la gorge (b < 1). */ public double moitie(double b) { return balaye(b < 1 ? 0 : distance(b), b); }
    /** De combien un rayon venu de loin est dévié, sans entrer. */ public double deviation(double b) { return 2 * moitie(b) - Math.PI; }
    /** L'angle total autour de la bouche, depuis l'œil : l'œil est à l ≥ 0, psi est l'angle avec la direction de la bouche. Passe de l'autre côté si psi < asin(1/r). */
    public double total(double l, double psi) { double r = rayon(l), b = r * Math.sin(psi); return psi > Math.PI / 2 ? balaye(l, b) : 2 * moitie(b) - balaye(l, b); }
    public boolean passe(double l, double psi) { return psi < Math.PI / 2 && rayon(l) * Math.sin(psi) < 1; }

    // --- les tables de la carte graphique ----------------------------------------------------------------------------------------
    /** Points de chaque côté de l'anneau ; et ceux de l'œil. */ public static final int B = 256, X = 128, Y = 96; /** L'anneau est un logarithme : on s'en approche jusqu'à e^−FIN. */ public static final double FIN = 9;
    /** Ligne 0 : dedans, b = 1 − e^(−FIN·u) ; ligne 1 : dehors, 1/b = 1 − e^(−FIN·u). `moitie` − sa valeur dans un espace plat (dehors) ; telle quelle dedans. */
    public float[] anneau() { float[] t = new float[2 * B]; for (int i = 0; i < B; i++) { double u = i / (B - 1.), k = Math.exp(-FIN * u), b = 1 - k; t[i] = (float) (b <= 0 ? 0 : moitie(b)); double d = b <= 1e-9 ? 1e9 : 1 / b; t[B + i] = (float) (d > 1e3 ? 0 : moitie(d) - Math.PI / 2); } return t; }
    /** Ce que balaie le rayon de l'œil à l'infini, moins sa valeur dans un espace plat (l'angle y) : x = l/(1 + l), y = asin(b/r)·2/π, resserré vers 1. */
    public float[] oeil() { float[] t = new float[X * Y]; for (int j = 0; j < Y; j++) { double v = j / (Y - 1.), l = v >= 1 ? 1e6 : a + v / (1 - v), r = rayon(l); for (int i = 0; i < X; i++) { double w = i / (X - 1.), y = (1 - (1 - w) * (1 - w)) * Math.PI / 2, b = Math.min(r * Math.sin(y), r * (1 - 1e-7)); t[j * X + i] = (float) (v >= 1 || i == 0 ? 0 : balaye(l, b) - Math.asin(b / r)); } } return t; }
}
