package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Un baby-foot : deux moitiés bout à bout, huit barres qui coulissent et qui tournent, une balle. Le serveur joue la partie, le jeu de chacun la dessine (client/Baby).
 * On joue seul contre un robot, ou à deux, chacun de son côté. Un but tiré des cinq du milieu ne compte pas. Après chaque but, le même en quatre fois plus lent.
 * Chaque moitié garde les buts de son camp, et envoie un signal à chacun : un compteur, une matrice ou une lampe branchés dessus les suivent.
 */
final class BabyFoot {
    /** Le geste de la pièce (Catalogue.Bion.accueil). */ static final int TABLE = 14; static final String BUTS = "buts";
    /** En mm : le terrain, le but, la balle. Le long (u) va du but rouge au but bleu, le travers (v) est autour du milieu. */ static final double LONG = 1200, LARGE = 340, BUT = 105, BALLE = 17;
    static final int GAGNE = 10, REPOS = 0, JEU = 1, RALENTI = 2, FIN = 3;

    /** La partie, sans rien du monde : elle s'essaie toute seule. */
    static final class Partie {
        /** Les barres, du but rouge au but bleu : à qui, combien de joueurs. */ static final int[] CAMP = {0, 0, 1, 0, 1, 0, 1, 1}, NOMBRE = {1, 2, 3, 5, 5, 3, 2, 1};
        static double barre(int i) { return 75 + 150 * i; } static double ecart(int n) { return n == 1 ? 0 : n == 2 ? 240 : n == 3 ? 190 : 120; } /** De combien elle coulisse de chaque côté. */ static double course(int n) { return n == 1 ? 130 : n == 2 ? 190 : n == 3 ? 125 : 75; }
        static double pied(int i, int k, double g) { int n = NOMBRE[i]; return (k - (n - 1) / 2.) * ecart(n) + g * course(n); }
        /** L'angle d'un tir, tour par tour : il arme, frappe, revient. */ private static final float[] GESTE = {-35, -45, 15, 80, 62, 40, 20, 8};
        final Random h; double u, v, vu, vv; final double[] g = new double[2], veut = new double[2], avant = new double[2]; final int[] tir = {-1, -1}, buts = new int[2], calme = new int[2]; final boolean[] frappe = new boolean[2], robot = {true, true}; int phase = JEU, dernier = -1, lente, attend, marque = -1; private int pair; boolean refus; double film;
        private final ArrayDeque<float[]> derniers = new ArrayDeque<>(); private List<float[]> rejoue = List.of(); private final double[] flou = new double[2];
        Partie(long graine) { h = new Random(graine); engager(); }
        void engager() { u = LONG / 2; v = h.nextDouble() * 60 - 30; vu = h.nextBoolean() ? 14 : -14; vv = h.nextDouble() * 20 - 10; dernier = -1; lente = 0; }
        float angle(int c) { return tir[c] < 0 ? 0 : GESTE[Math.min(tir[c], GESTE.length - 1)]; }
        void tirer(int c) { if (phase == JEU && tir[c] < 0 && calme[c] <= 0) { tir[c] = 0; frappe[c] = false; } }
        float[] vue() { return phase == RALENTI && !rejoue.isEmpty() ? melange() : new float[]{(float) u, (float) v, (float) g[0], (float) g[1], angle(0), angle(1)}; }
        private float[] melange() { int i = Math.min((int) film, rejoue.size() - 1), j = Math.min(i + 1, rejoue.size() - 1); float k = (float) (film - (int) film); float[] a = rejoue.get(i), b = rejoue.get(j), r = new float[6]; for (int n = 0; n < 6; n++) r[n] = a[n] + (b[n] - a[n]) * k; return r; }

        /** Un tour de jeu. Rend 1 : la balle a été frappée ; 2 : un but ; 4 : un but refusé ; 8 : la partie est finie. */
        int tour() {
            if (phase == RALENTI) { film += .25; if (film >= rejoue.size()) { rejoue = List.of(); if (marque >= 0 && buts[marque] >= GAGNE) { phase = FIN; attend = 80; return 8; } phase = JEU; engager(); } return 0; }
            if (phase == FIN) { if (--attend <= 0) { buts[0] = buts[1] = 0; phase = JEU; engager(); } return 0; } int r = 0;
            pair ^= 1; for (int k = 0; k < 2; k++) { int c = k ^ pair; if (robot[c]) penser(c); double x = Math.clamp(veut[c] - g[c], robot[c] ? -.055 : -.2, robot[c] ? .09 : .2); avant[c] = g[c]; g[c] = Math.clamp(g[c] + x, -1, 1); if (calme[c] > 0) calme[c]--; if (tir[c] >= 0 && ++tir[c] >= GESTE.length) { tir[c] = -1; calme[c] = 4; } if ((tir[c] == 2 || tir[c] == 3) && !frappe[c] && frapper(c)) { frappe[c] = true; r |= 1; } }
            for (int k = 0; k < 10; k++) { u += vu / 10; v += vv / 10; if (Math.abs(v) > LARGE - BALLE) { v = Math.copySign(LARGE - BALLE, v); vv = -vv * .72; } if ((u < BALLE || u > LONG - BALLE) && Math.abs(v) > BUT - BALLE) { u = u < BALLE ? BALLE : LONG - BALLE; vu = -vu * .65; } pieds(); if (u < -BALLE || u > LONG + BALLE) { derniers.addLast(vue()); return r | but(u > LONG ? 0 : 1); } }
            vu *= .985; vv *= .985; if (vu * vu + vv * vv < 9) { if (++lente > 50) { lente = 0; vu = (h.nextBoolean() ? 1 : -1) * (15 + h.nextInt(15)); vv = h.nextInt(41) - 20; } } else lente = 0; derniers.addLast(vue()); if (derniers.size() > 24) derniers.pollFirst(); return r;
        }
        private int but(int c) { boolean milieu = dernier >= 0 && NOMBRE[dernier] == 5 && CAMP[dernier] == c; if (milieu) { engager(); derniers.clear(); return 4; } buts[c]++; marque = c; rejoue = List.copyOf(derniers); derniers.clear(); film = 0; phase = RALENTI; tir[0] = tir[1] = -1; return 2; }
        /** Au repos, un pied arrête la balle ; levé, il la laisse passer. */
        private void pieds() {
            for (int i = 0; i < 8; i++) { double du = u - barre(i); if (Math.abs(du) > 31 || Math.abs(angle(CAMP[i])) > 30) continue; for (int k = 0; k < NOMBRE[i]; k++) { double dv = v - pied(i, k, g[CAMP[i]]), d = Math.sqrt(du * du + dv * dv); if (d >= 31 || d < 1e-6) continue; double nu = du / d, nv = dv / d, w = vu * nu + vv * nv; u = barre(i) + nu * 31; v = Math.clamp(v + nv * (31 - d), -LARGE + BALLE, LARGE - BALLE); if (w < 0) { vu -= 1.4 * w * nu; vv -= 1.4 * w * nv; if (vu * vu + vv * vv > 100) dernier = i; } vv += (g[CAMP[i]] - avant[CAMP[i]]) * course(NOMBRE[i]) * .05; } }
        }
        private boolean frapper(int c) {
            int s = c == 0 ? 1 : -1; for (int i = 0; i < 8; i++) { if (CAMP[i] != c) continue; double du = (u - barre(i)) * s; if (du < -82 || du > 82) continue; for (int k = 0; k < NOMBRE[i]; k++) { double dv = v - pied(i, k, g[c]); if (Math.abs(dv) > 29) continue; boolean devant = du > -26; vu = s * (devant ? 170 + h.nextInt(60) : -45); vv = dv * 1.6 + (g[c] - avant[c]) * course(NOMBRE[i]) * .5; dernier = i; return true; } } return false;
        }
        /** Le robot : la barre qui peut quelque chose suit la balle, avec un peu de retard et d'erreur ; il tire quand elle est devant un pied. */
        private void penser(int c) {
            int s = c == 0 ? 1 : -1, b = -1; double pres = 1e9; for (int i = 0; i < 8; i++) if (CAMP[i] == c) { double du = (u - barre(i)) * s; if (du > -40 && du < pres) { pres = du; b = i; } } if (b < 0) b = c == 0 ? 0 : 7;
            if (h.nextInt(12) == 0) flou[c] = h.nextGaussian() * 34; double vient = -vu * s > 5 ? Math.min(6, Math.max(0, pres) / (-vu * s)) : 0, but = Math.clamp(v + vv * vient + flou[c], -LARGE, LARGE), m = 1e9, w = veut[c]; for (int k = 0; k < NOMBRE[b]; k++) { double x = Math.clamp((but - pied(b, k, 0)) / course(NOMBRE[b]), -1, 1), e = Math.abs(pied(b, k, x) - but) + Math.abs(x - g[c]) * 20; if (e < m) { m = e; w = x; } } veut[c] = w;
            if (pres > -20 && pres < 80 && Math.abs(vu) < 70 && h.nextInt(3) == 0) for (int k = 0; k < NOMBRE[b]; k++) if (Math.abs(v - pied(b, k, g[c])) < 24) tirer(c); if (pres > 1e8 && h.nextInt(25) == 0) tirer(c);
        }
    }

    // --- dans le monde ----------------------------------------------------------------------------------------------------------------------
    /** Les deux moitiés : la rouge regarde le nord ou l'ouest, l'autre lui fait face. */ private record Deux(CadreBE a, Posee p, CadreBE b, Posee q) {}
    private static final class Table { final ServerLevel l; final BlockPos pos; final Partie partie; final UUID[] joueurs = new UUID[2]; Table(ServerLevel l, BlockPos p) { this.l = l; pos = p; partie = new Partie(l.random.nextLong()); } }
    private static final Map<ServerLevel, Map<BlockPos, Table>> TOUTES = new WeakHashMap<>(); static void vider() { TOUTES.clear(); }
    static boolean est(Pose p) { return p.bion() != null && p.bion().accueil() == TABLE; }
    static boolean rouge(Pose p) { return p.dir().getAxisDirection() == Direction.AxisDirection.NEGATIVE; }
    private static Deux deux(CadreBE b, Posee p) {
        Direction d = p.pose.dir().getOpposite(); if (!d.getAxis().isHorizontal() || Rot.tourner(p.pose.rot(), Direction.UP) != Direction.UP) return null; BlockPos o = b.getBlockPos().relative(d); if (!b.getLevel().isLoaded(o) || !(b.getLevel().getBlockEntity(o) instanceof CadreBE c)) return null; var t = d.getClockWise().getAxis();
        for (Posee q : c.poses()) if (est(q.pose) && q.pose.dir() == d && p.pose.touche(q.pose, d, Pose.N) && q.pose.min(t) == p.pose.min(t) && q.pose.min(Direction.Axis.Y) == p.pose.min(Direction.Axis.Y)) return rouge(p.pose) ? new Deux(b, p, c, q) : new Deux(c, q, b, p); return null;
    }
    private static Deux deux(ServerLevel l, BlockPos o) { if (!l.isLoaded(o) || !(l.getBlockEntity(o) instanceof CadreBE b)) return null; for (Posee p : b.poses()) if (est(p.pose) && rouge(p.pose) && deux(b, p) instanceof Deux d) return d; return null; }
    static Partie partie(ServerLevel l, BlockPos p) { Table t = TOUTES.getOrDefault(l, Map.of()).get(p); return t == null ? null : t.partie; } static boolean joue(ServerLevel l, BlockPos p) { return partie(l, p) != null; }
    /** De quel côté il est : les rouges tiennent leurs barres du côté droit de leur moitié. */
    private static int cote(Deux d, Vec3 j) { Vec3 m = d.p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(d.a.getBlockPos())), v = Vec3.atLowerCornerOf(Rot.tourner(d.p.pose.rot(), Direction.EAST).getNormal()); return j.subtract(m).dot(v) >= 0 ? 0 : 1; }
    static void clic(ServerPlayer j, CadreBE b, Posee p) {
        Deux d = deux(b, p); if (d == null) { Serrure.dire(j, "Pose l'autre moitié en face"); return; } BlockPos o = d.a.getBlockPos().immutable(); ServerLevel l = j.serverLevel(); Table t = TOUTES.computeIfAbsent(l, k -> new HashMap<>()).computeIfAbsent(o, k -> new Table(l, o)); for (int c = 0; c < 2; c++) if (j.getUUID().equals(t.joueurs[c])) t.joueurs[c] = null;
        int c = cote(d, j.position()); if (t.joueurs[c] != null) c = 1 - c; if (t.joueurs[c] != null) { Serrure.dire(j, "Déjà deux joueurs"); return; } boolean neuve = t.joueurs[1 - c] == null; t.joueurs[c] = j.getUUID(); t.partie.robot[c] = false; if (neuve) { t.partie.buts[0] = t.partie.buts[1] = 0; noter(d, t.partie); } if (j.connection.hasChannel(Reseau.BabyVu.T)) PacketDistributor.sendToPlayer(j, vue(t, c));
    }
    private static void montrer(ServerLevel l, Vec3 o, Reseau.BabyVu v) { for (ServerPlayer j : l.players()) if (j.distanceToSqr(o) < 32 * 32 && j.connection.hasChannel(Reseau.BabyVu.T)) PacketDistributor.sendToPlayer(j, v); }
    private static Reseau.BabyVu vue(Table t, int ouvre) { float[] f = t.partie.vue(); return new Reseau.BabyVu(t.pos, ouvre, t.partie.phase, f[0], f[1], f[2], f[3], f[4], f[5]); }
    static void geste(ServerPlayer j, Reseau.BabyGeste g) { Table t = TOUTES.getOrDefault(j.serverLevel(), Map.of()).get(g.pos()); if (t == null) return; for (int c = 0; c < 2; c++) if (j.getUUID().equals(t.joueurs[c])) { if (g.fin()) { partir(t, c); continue; } if (Float.isFinite(g.glisse())) t.partie.veut[c] = Math.clamp(g.glisse(), -1, 1); if (g.tir()) t.partie.tirer(c); } }
    private static void partir(Table t, int c) { t.joueurs[c] = null; t.partie.robot[c] = true; }
    private static void noter(Deux d, Partie p) { d.p.reglage.putInt(BUTS, p.buts[0]); d.q.reglage.putInt(BUTS, p.buts[1]); for (CadreBE b : List.of(d.a, d.b)) { b.setChanged(); b.rafraichir(); } }
    static void tour(ServerLevel l) {
        var m = TOUTES.get(l); if (m == null || m.isEmpty()) return; for (Table t : List.copyOf(m.values())) {
            Deux d = deux(l, t.pos); for (int c = 0; c < 2; c++) if (t.joueurs[c] != null && !(l.getServer().getPlayerList().getPlayer(t.joueurs[c]) instanceof ServerPlayer j && j.level() == l && j.isAlive() && !j.isSpectator() && j.distanceToSqr(Vec3.atCenterOf(t.pos)) < 49)) partir(t, c); boolean vide = t.joueurs[0] == null && t.joueurs[1] == null; Vec3 o = Vec3.atCenterOf(t.pos);
            if (d == null || vide) { m.remove(t.pos); t.partie.phase = REPOS; montrer(l, o, vue(t, -1)); continue; }
            int r = t.partie.tour(), s = t.partie.marque; if ((r & 1) != 0) l.playSound(null, o.x, o.y, o.z, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, .35f, 1.5f + l.random.nextFloat() * .3f); if ((r & 4) != 0) l.playSound(null, o.x, o.y, o.z, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, .5f, .6f);
            if ((r & 2) != 0) { noter(d, t.partie); l.playSound(null, o.x, o.y, o.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, .6f, s == 0 ? 1 : 1.2f); if (s == 0) d.a.impulsion(d.p, 20); else d.b.impulsion(d.q, 20); } if ((r & 8) != 0) l.playSound(null, o.x, o.y, o.z, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, .5f, 1); if (t.partie.phase == JEU && t.partie.buts[0] + t.partie.buts[1] == 0 && (d.p.reglage.getInt(BUTS) != 0 || d.q.reglage.getInt(BUTS) != 0)) noter(d, t.partie);
            montrer(l, o, vue(t, -1));
        }
    }
    private BabyFoot() {}
}
