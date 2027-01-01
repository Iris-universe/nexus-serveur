#!/usr/bin/env python3
"""Ce qu'un trou de ver implique, en chiffres (docs/TROU-DE-VER.md). Rien n'est recopié : tout se recalcule ici, à partir de la forme du jeu et des constantes.
chiffres.py            les chiffres
chiffres.py --essais   face à des valeurs connues"""
import math, sys
G, c, hbar, g = 6.67430e-11, 299792458.0, 1.054571817e-34, 9.80665
JUPITER, TERRE, SOLEIL = 1.89813e27, 5.9722e24, 1.98841e30

# --- la forme du jeu : dr/dl = 1 − (1 − d/L)^n, en rayons de gorge (scene/Metrique.java, « bornee(.01, 1, 6) ») ---
RHO, A, L, N = 1.2, .005, 1.0, 6
def pente(d): return 1 - (1 - d / L) ** N if d < L else 1.0
def courbure(d): return N / L * (1 - d / L) ** (N - 1) if 0 <= d < L else 0.0
def rayon(d): return 1 + (d - L / (N + 1) * (1 - (1 - d / L) ** (N + 1))) if d < L else 1 + d - L / (N + 1)
def somme(f, a, b, n=20000): h = (b - a) / n; return h / 3 * sum(f(a + i * h) * (1 if i in (0, n) else 4 if i % 2 else 2) for i in range(n + 1))

# --- énergie. Sans gravité apparente (g_tt = −1), le tenseur d'Einstein donne ρc² = c⁴/8πG · [ (1 − r'²)/r² − 2r''/r ] pour qui est au repos.
def masse(r, p, q, a, b): return 2 * c ** 2 / (8 * math.pi * G) * somme(lambda d: 4 * math.pi * ((1 - p(d) ** 2) - 2 * r(d) * q(d)), a, b)  # les deux côtés ; en rayons, à multiplier par ρ
def ellis(rho): return -math.pi * c ** 2 * rho / (2 * G)
def mince(rho): return -2 * c ** 2 * rho / G  # coquille : σ = −c²/(2πGρ) sur 4πρ² (Visser 1989)
def notre(rho):
    longueur = 2 * A * c ** 2 / (2 * G) # le tube : ρc² = c⁴/8πG/r², positif
    return rho * (masse(rayon, pente, courbure, 0, L) + longueur)

# --- ce qu'on sent : au repos rien ; en marchant à v, l'écart de gravité entre deux points d'un corps large de ξ vaut (v/c)²c² · r''/r · ξ (Morris et Thorne 1988, éq. 49, avec Φ = 0)
def maree(v, rho, xi, rr): return v * v * rr / rho ** 2 * xi
def vitesse_1g(rho, xi, rr): return math.sqrt(g * rho ** 2 / (xi * rr))

# --- l'air : sortie étranglée d'un gaz parfait vers un vide (ou presque)
def debit(p, T, M=.0289647, k=1.4): R = 8.314462618 / M; return p * math.sqrt(k / (R * T)) * (2 / (k + 1)) ** ((k + 1) / (2 * (k - 1)))
def col(T, M=.0289647, k=1.4): return math.sqrt(k * 8.314462618 / M * T * 2 / (k + 1))

# --- les horloges, en microsecondes par jour par rapport au sol de la Terre
def iss(h=420e3, R=6378137.0, GM=3.986004418e14): W0 = 6.26368560e7; r = R + h; return ((W0 - GM / r) - GM / r / 2) / c ** 2 * 86400 * 1e6  # W0 : la pesanteur du niveau de la mer, rotation comprise

def chiffres():
    p = lambda *a: print(*a)
    S = 4 * math.pi * RHO ** 2; rr0 = courbure(0) / 1
    p(f"Bouche de {RHO} m : on entre par {S:.1f} m² de sphère ; l'espace est plat au-delà de {rayon(L) * RHO:.2f} m du milieu (en rayon)")
    for n, m in (("Ellis", ellis(RHO)), ("infiniment mince", mince(RHO)), ("la nôtre", notre(RHO))): p(f"  matière exotique, {n:17} {m:.2e} kg = {m / JUPITER:.2f} Jupiter")
    p(f"  tension à la gorge : {c ** 4 / (8 * math.pi * G * RHO ** 2):.2e} Pa")
    for v, n in ((1.4, "marche"), (4.317, "pas de Minecraft"), (5.612, "course de Minecraft")): p(f"  {n:20} {v:5.2f} m/s : Ellis {maree(v, RHO, .5, 1) / g:6.2f} g, la nôtre {maree(v, RHO, .5, rr0) / g:6.2f} g, entre les deux épaules (0,5 m)")
    p(f"  sous 1 g d'écart : Ellis à moins de {vitesse_1g(RHO, .5, 1):.2f} m/s, la nôtre {vitesse_1g(RHO, .5, rr0):.2f} m/s ; en marchant, il faudrait une gorge de {1.4 * math.sqrt(.5 * rr0 / g):.2f} m (la nôtre), {1.4 * math.sqrt(.5 / g):.2f} m (Ellis)")
    q = debit(101325, 288.15); p(f"Terre → vide ou Mars : {q:.0f} kg/s par m², {q * S:.0f} kg/s par toute la sphère, à {col(288.15):.0f} m/s au col ; une pièce de 30 m³ : vidée aux deux tiers en {30 * 1.225 / (q * S):.3f} s ; la poussée sur 0,7 m² : {101325 * (1 + 1.4) * (2 / 2.4) ** 3.5 * .7 / 1e3:.0f} kN")
    p(f"  Mars : {610 / 101325 * 100:.1f} % de notre pression ; sous la moitié (52,8 %), le vent ne va pas plus vite. ISS : 101,3 kPa, pas de vent")
    vo = math.sqrt(3.986004418e14 / (6378137 + 420e3)); p(f"ISS : {vo:.0f} m/s ; pour 75 kg {75 * vo:.2e} N·s et {.5 * 75 * vo ** 2:.2e} J ({.5 * 75 * vo ** 2 / 4.184e9:.2f} t de TNT) ; la bouche de là-bas donne, celle d'ici reçoit")
    E = 9.80665 * 420e3 * 6378137 / (6378137 + 420e3); p(f"  monter de 420 km : {75 * E:.2e} J")
    d = iss(); p(f"Horloges, ISS : {d:.1f} µs par jour. Trajet de la lumière, 420 km : {420e3 / c * 1e3:.2f} ms : il faudrait {420e3 / c / abs(d * 1e-6):.0f} jours d'écart accumulé pour que le trou devienne une machine à remonter le temps")
    au = 149597870700.0; d = 477.0; p(f"  Mars : +{d:.0f} µs par jour ; au plus près {.3727 * au / c:.0f} s de lumière : {.3727 * au / c / (d * 1e-6) / 365.25:.0f} ans")
    p(f"  une bouche qui file à 0,99 c pendant un an de la Terre : {(1 - 1 / 7.0888) * 365.25:.0f} jours d'écart")
def essais():
    rate = 0
    def ok(n, a, b, tol):
        nonlocal rate; e = abs(a - b) / max(1e-300, abs(b)); rate += e > tol; print(f"{'ok  ' if e <= tol else 'RATÉ'} {n:78} {a:.6g}  attendu {b:.6g}")
    R = 400.0; f = lambda x: math.sinh(x)  # Ellis par la même intégrale que la nôtre : −c²/8πG · 4π · 2 ∫ 1/(1+l²) dl
    m = 2 * c ** 2 / (8 * math.pi * G) * somme(lambda t: 4 * math.pi * ((1 - (math.sin(t)) ** 2) - 2 * (1 / math.cos(t)) * math.cos(t) ** 3) / math.cos(t) ** 2 if t < math.pi / 2 - 1e-9 else 4 * math.pi * (-1), 0, math.pi / 2)
    ok("Ellis : l'intégrale de la densité = −πc²ρ/2G", m, ellis(1), 1e-6)
    ok("Morris et Thorne, éq. 51 : 5×10⁴¹ dyn/cm² pour une gorge de 10 m (tension, à un chiffre)", c ** 4 / (8 * math.pi * G * 100) * 10, 5e41, .05)
    ok("pente et rayon : r' = dr/dl", (rayon(.3 + 1e-6) - rayon(.3 - 1e-6)) / 2e-6, pente(.3), 1e-8)
    ok("courbure = d²r/dl²", (pente(.3 + 1e-6) - pente(.3 - 1e-6)) / 2e-6, courbure(.3), 1e-7)
    ok("de plus en plus mince, le nôtre tend vers la coquille de Visser", limite(), mince(1), .02)
    ok("horloge de l'ISS : −25 µs/jour environ (sol : potentiel de la Terre, rotation comprise)", iss(), -24.5, .03)
    ok("horloge GPS par la même formule : +38,5 µs/jour", iss(26561.75e3 - 6378137), 38.5, .02)
    ok("la vitesse du son au col, 15 °C : 340,3 × √(2/2,4)", col(288.15), 340.3 * math.sqrt(2 / 2.4), 2e-3)
    sys.exit(rate)
def limite():
    global L, A; l, a = L, A; L, A = .004, 0; m = masse(rayon, pente, courbure, 0, L); L, A = l, a; return m
essais() if "--essais" in sys.argv else chiffres()
