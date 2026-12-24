package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Le nid-jeu : un écran et trois boutons. Balle, caresse, cookie. Tic n'est pas piloté et rien n'est changé chez lui : c'est son nid qui sent qu'on joue (le sens `jeu`, 0 à 100,
 * oublié en cinq minutes), et lui qui apprend quoi en faire. Comme le vrai nid-jeu.
 */
public final class NidJeu {
    /** L'écran, en mm depuis le milieu de la face, y vers le bas : là où va son milieu à lui. */ public static final float LARGE = 47, GRAND = 31, HAUT = -14;
    private static final String BALLE = "balle", COOKIE = "cookie"; private static final int POSE = 12, FIN = 60, REPAS = 12_000; private static final float G = 4, PRES = 170; private static final long OUBLI = 300_000;
    /** Une balle en l'air, en ‰ par tour ; touche : quand elle l'atteint (0 : jamais). Le jeu et le serveur calculent la même chose. */
    public record Lancer(float vx, float vy, int touche, boolean cookie, long t) {
        /** Où elle est : un arc, et elle rebondit sur les côtés. */
        public float[] place(float d) { float x = Math.floorMod((long) ((500 + vx * d) * 1000), 2_000_000L) / 1000f; return new float[]{x > 1000 ? 2000 - x : x, 950 - vy * d + G * d * d / 2}; }
        public boolean vole(long m) { long d = m - t; return d >= 0 && d < FIN && (touche == 0 || d < touche) && (d < 3 || place(d)[1] < 1000); }
    }
    public static Lancer lire(CompoundTag r) { int[] b = r.getIntArray(BALLE); return b.length != 6 ? null : new Lancer(b[0] / 100f, b[1] / 100f, b[2], b[3] == 1, (long) b[4] << 32 | b[5] & 0xFFFFFFFFL); }
    /** Elle se balance : un seul bouton suffit pour viser. */
    public static float[] fleche(float t) { return new float[]{500 + 420 * (float) Math.sin(t % 100_000 / 14), 320}; }
    /** Vers ce point, elle y passe en douze tours. */
    static Lancer vers(float x, float y, int[] tic, boolean cookie, long t) {
        float vx = (x - 500) / POSE, vy = (950 - y + G * POSE * POSE / 2) / POSE; Lancer k = new Lancer(Math.round(vx * 100) / 100f, Math.round(vy * 100) / 100f, 0, cookie, t); if (tic == null) return k;
        for (int d = 2; d < FIN; d++) { float[] p = k.place(d); if (p[1] > 1000) break; if (Math.hypot(p[0] - tic[0], p[1] - tic[1]) < PRES) return new Lancer(k.vx, k.vy, d, cookie, t); } return k;
    }

    // --- ce que son nid en retient : combien on a joué ici, pour de vrai --------------------------------------------------------------------
    private record Joie(double n, long quand) { double la() { return Math.max(0, n - 100. * (System.currentTimeMillis() - quand) / OUBLI); } }
    private static final Map<String, Joie> JOIES = new HashMap<>(); private record Coup(ServerLevel l, BlockPos p, Pose q, String nom, int joie, long t) {} private static final List<Coup> COUPS = new ArrayList<>();
    static int joie(String nom) { return JOIES.get(nom) instanceof Joie j ? (int) j.la() : 0; }
    static boolean joue(String nom) { return JOIES.get(nom) instanceof Joie j && System.currentTimeMillis() - j.quand < 60_000; }
    static void jouer(String nom, int n) { if (nom.isEmpty()) return; JOIES.values().removeIf(j -> j.la() <= 0); JOIES.put(nom, new Joie(Math.min(100, joie(nom) + n), System.currentTimeMillis())); }
    static void vider() { JOIES.clear(); COUPS.clear(); }
    static void tour(MinecraftServer s) { if (COUPS.isEmpty()) return; for (var i = COUPS.iterator(); i.hasNext(); ) { Coup c = i.next(); if (c.l.getGameTime() < c.t) continue; i.remove(); jouer(c.nom, c.joie); plaisir(c.l, c.p, c.q); } }

    // --- la main ------------------------------------------------------------------------------------------------------------------------------
    /** Où l'on clique, en mm depuis le milieu de la face : à droite, en bas. */
    static float[] point(Pose q, Vec3 dans) { Vec3 d = dans.subtract(q.boite().getCenter()); Vector3f v = Rot.q(q.rot()).conjugate().transform(new Vector3f((float) d.x, (float) d.y, (float) d.z)); return new float[]{-v.x * 1024, -v.y * 1024}; }
    static void clic(ServerPlayer j, CadreBE b, Posee p, Vec3 dans) {
        if (j.isSpectator()) return; ServerLevel l = j.serverLevel(); BlockPos o = b.getBlockPos(); long t = l.getGameTime(); float[] m = point(p.pose, dans); int[] tic = Nid.ici(l, o, p.pose); String nom = Nid.nom(l, o, p.pose);
        if (m[1] < HAUT + 45) { lancer(l, b, p, vers(Math.clamp(500 + m[0] / LARGE * 500, 0, 1000), Math.clamp(500 + (m[1] - HAUT) / GRAND * 500, 0, 900), tic, false, t), nom, 25); return; }
        if (m[0] < -18) { float[] f = fleche(t); lancer(l, b, p, vers(f[0], f[1], tic, false, t), nom, 25); return; }
        if (tic == null) { Nid.dire(j, o); return; }
        if (m[0] < 18) { jouer(nom, 15); plaisir(l, o, p.pose); return; }
        long mange = p.reglage.getLong(COOKIE); if (mange > 0 && t >= mange && t - mange < REPAS) { j.displayClientMessage(Component.literal("Il a déjà mangé : dans " + ((REPAS - (t - mange)) / 1200 + 1) + " min"), true); return; }
        p.reglage.putLong(COOKIE, t); lancer(l, b, p, vers(tic[0], tic[1], tic, true, t), nom, 40);
    }
    static void lancer(ServerLevel l, CadreBE b, Posee p, Lancer k, String nom, int joie) {
        if (lire(p.reglage) instanceof Lancer a && a.vole(k.t)) return; p.reglage.putIntArray(BALLE, new int[]{Math.round(k.vx * 100), Math.round(k.vy * 100), k.touche, k.cookie ? 1 : 0, (int) (k.t >> 32), (int) k.t}); b.rafraichir(); b.setChanged(); BlockPos o = b.getBlockPos();
        l.playSound(null, o, SoundEvents.SNOWBALL_THROW, SoundSource.BLOCKS, .4f, 1.5f); jouer(nom, 3); if (k.touche > 0) COUPS.add(new Coup(l, o, p.pose, nom, joie, k.t + k.touche));
    }
    private static void plaisir(ServerLevel l, BlockPos o, Pose q) { int[] tic = Nid.ici(l, o, q); if (tic == null) return; Vector3f v = Rot.q(q.rot()).transform(new Vector3f(-(tic[0] - 500) / 500f * LARGE / 1024, -(HAUT + (tic[1] - 500) / 500f * GRAND) / 1024, -.05f)); Vec3 c = q.boite().getCenter().add(Vec3.atLowerCornerOf(o)).add(v.x, v.y, v.z); l.sendParticles(ParticleTypes.HEART, c.x, c.y, c.z, 1, 0, 0, 0, 0); l.playSound(null, o, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, .5f, 1.6f); }
    private NidJeu() {}
}
