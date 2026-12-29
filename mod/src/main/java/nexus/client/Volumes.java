package nexus.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.lang.Math;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.network.Connection;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import nexus.Registre;
import nexus.client.aisance.Aisance;
import nexus.pions.*;
import org.joml.*;

/**
 * Le vrai terrain au-delà des chunks (pions/Lointain) : les mêmes blocs, images, ombres et lumières que de près, un bloc par maille jusqu'à 300 blocs, puis 2, 4, 8. D'une finesse à l'autre, et d'un point à
 * l'autre de l'image, l'une remplace l'autre petit à petit : rien ne saute en marchant. {@link Panoramas} le dessine, et bouche avec ses mailles ce qui n'existe pas encore.
 */
public final class Volumes {
    private static ShaderInstance entier, /** Avec ce qui manque : tronçons déjà là, finesses qui se croisent, images ajourées. */ perce;
    static void nuanceurs(RegisterShadersEvent e) throws java.io.IOException { e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("volumes"), Tailleur.FORME), s -> entier = s); e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("volumes_perce"), Tailleur.FORME), s -> perce = s); vieux = true; }
    /** Les images du jeu ont été relues : tout se retaille. */ private static volatile boolean vieux;

    // --- les carrés -----------------------------------------------------------------------------------------------------------
    private static final int /** Demandes en route, et par tour : moins que ce que le serveur accepte (Lointain.DEBIT), une demande refusée se perdrait dix secondes. */ ENVOLS = 24, PAR_TOUR = 4, MAX = 900, RACINE = 3; /** Rien là-bas, ou un carré changé : redemander après. */ private static final long ABSENT = 60_000, PERDU = 10_000;
    private static final class Bout { long demande, vu, absent; boolean pret, perime; final VertexBuffer[] formes = new VertexBuffer[3]; int bas, haut, points, chunks, monde; float unite; int[][] cotes; boolean[] la; Future<Tailleur.Taille> atelier; void jeter() { lacher(); if (atelier != null) { var a = atelier; atelier = null; if (!a.cancel(false)) try { a.get().jeter(); } catch (Exception x) { /* rien de taillé */ } } } void lacher() { for (int i = 0; i < 3; i++) { if (formes[i] != null) formes[i].close(); formes[i] = null; } } }
    private static final Map<Connection, Map<Lointain.Demande, Bout>> ETATS = new WeakHashMap<>();
    private static Map<Lointain.Demande, Bout> etat() { var n = Minecraft.getInstance().getConnection(); return n == null ? null : ETATS.computeIfAbsent(n.getConnection(), k -> new HashMap<>()); }
    static void quitter() { ETATS.entrySet().removeIf(x -> { if (x.getKey().isConnected()) return false; x.getValue().values().forEach(Bout::jeter); return true; }); }

    public static void recevoir(Lointain.Vu m, Connection c) {
        var e = ETATS.get(c); Bout b = e == null ? null : e.get(m.quoi()); if (b == null || b.atelier != null || b.demande == 0) return; b.demande = 0; b.perime = false; if (m.corps().length == 0) { b.absent = net.minecraft.Util.getMillis(); if (b.pret) { b.lacher(); b.pret = false; } return; }
        ClientLevel l = Minecraft.getInstance().level; if (l == null) return; var q = m.quoi(); b.atelier = CompletableFuture.supplyAsync(() -> { var r = Volume.recevoir(q.niveau(), m.etats(), m.corps()); return r == null ? new Tailleur.Taille() : Tailleur.tailler(r, l, q.x(), q.z()); }, net.minecraft.Util.backgroundExecutor());
    }
    public static void change(Lointain.Change m, Connection c) { var e = ETATS.get(c); if (e == null) return; for (long p : m.ou()) for (int n = 0; n < Volume.NIVEAUX; n++) { Bout b = e.get(new Lointain.Demande(m.dimension(), n, ChunkPos.getX(p) >> n, ChunkPos.getZ(p) >> n)); if (b != null) { b.perime = true; b.absent = 0; } } }

    // --- choisir ----------------------------------------------------------------------------------------------------------------
    /** Jusqu'où va chaque finesse, en blocs ; la suivante prend le relais petit à petit sur {@link #FONDU} de cette distance. */
    private static float[] portees() { float f = Aisance.finesse(); return new float[]{304 * f, 480 * f, 736 * f, 1e9f, 1e9f}; }
    private static final float FONDU = .1f, /** Par finesse, de combien la plus grosse se tient derrière (part de la distance) : assez pour la précision de la profondeur, trop peu pour se voir. */ RECUL = .002f;
    /** quarts : par quart du carré, la distance d'où il se montre (0 : partout, la finesse d'en dessous n'est pas là). fin : où il s'efface. */
    private record Vue(Bout b, int n, float x, float y, float z, int tx, int tz, float cote, double loin, float[] quarts, float fin, boolean perce, /** Les côtés tournés vers nous. */ int cotes) {}
    /** Ce qu'on voit d'un monde : à dessiner en deux fois, l'eau après tous les autres. */ record Champ(List<Vue> l, Matrix4f vue, Matrix4f projection, int portee, int masque) {}
    /** Seulement les mailles du panorama (« /qualite loin mailles »). */ public static boolean simple; static int dessines, points; private static long image;

    /** Les carrés à montrer de ce monde ; demande ceux qui manquent. */
    static Champ champ(String d, Vec3 o, Matrix4f vue, Matrix4f projection, FrustumIntersection champ, int r, double vrais, int masque) {
        var e = etat(); if (simple || e == null || perce == null || entier == null || !Minecraft.getInstance().getConnection().hasChannel(Lointain.Demande.T)) return null; image = net.minecraft.Util.getMillis(); List<Vue> l = new ArrayList<>(); int c = Volume.cote(RACINE); float[] p = portees();
        for (int z = Math.floorDiv(Mth.floor(o.z) - r, c); z <= Math.floorDiv(Mth.floor(o.z) + r, c); z++) for (int x = Math.floorDiv(Mth.floor(o.x) - r, c); x <= Math.floorDiv(Mth.floor(o.x) + r, c); x++) choisir(e, d, RACINE, x, z, o, r, p, 1e9f, vrais, champ, l);
        l.sort(Comparator.comparingDouble(Vue::loin)); return new Champ(l, new Matrix4f(vue), new Matrix4f(projection), r, masque);
    }
    private static double loin(double o, double a, double c) { return Math.max(0, Math.max(a - o, o - a - c)); }
    private static void choisir(Map<Lointain.Demande, Bout> e, String d, int n, int x, int z, Vec3 o, int r, float[] p, float fin, double vrais, FrustumIntersection champ, List<Vue> l) {
        int c = Volume.cote(n); double ax = (double) x * c, az = (double) z * c, loin = Math.hypot(loin(o.x, ax, c), loin(o.z, az, c)), bout = Math.hypot(Math.max(Math.abs(o.x - ax), Math.abs(o.x - ax - c)), Math.max(Math.abs(o.z - az), Math.abs(o.z - az - c))); if (loin > r || loin > fin * (1 + FONDU) || bout < vrais - 48) return;
        Bout b = bout(e, d, n, x, z, loin); float[] q = new float[4]; float dedans = 0;
        if (n > 0 && loin < p[n - 1] * (1 + FONDU)) for (int k = 0; k < 4; k++) { int cx = 2 * x + (k & 1), cz = 2 * z + (k >> 1); choisir(e, d, n - 1, cx, cz, o, r, p, b.pret ? p[n - 1] : fin, vrais, champ, l); Bout f = e.get(new Lointain.Demande(d, n - 1, cx, cz)); q[k] = f != null && f.pret ? p[n - 1] : 0; if (q[k] == 0 && Math.hypot(Math.max(Math.abs(o.x - ax - (k & 1) * c / 2.), Math.abs(o.x - ax - ((k & 1) + 1) * c / 2.)), Math.max(Math.abs(o.z - az - (k >> 1) * c / 2.), Math.abs(o.z - az - ((k >> 1) + 1) * c / 2.))) < vrais - 48) q[k] = p[n - 1]; dedans = Math.max(dedans, q[k]); }
        else if (n > 0) Arrays.fill(q, 0); if (!b.pret || b.points == 0) return; if (dedans > 0 && bout < dedans && q[0] > 0 && q[1] > 0 && q[2] > 0 && q[3] > 0) return;
        float px = (float) (ax - o.x), py = (float) -o.y, pz = (float) (az - o.z); if (!champ.testAab(px, py + b.bas, pz, px + c, py + b.haut, pz + c)) return; boolean perce = loin < vrais + 32 || dedans > 0 && loin < dedans * (1 + FONDU) || bout > fin; int cotes = (o.y < b.haut ? 1 : 0) | (o.y > b.bas ? 2 : 0) | (o.z < az + c ? 4 : 0) | (o.z > az ? 8 : 0) | (o.x < ax + c ? 16 : 0) | (o.x > ax ? 32 : 0) | 64; l.add(new Vue(b, n, px, py, pz, (int) Math.floorDiv((long) ax, 16L), (int) Math.floorDiv((long) az, 16L), c, loin, q, fin, perce, cotes));
    }
    private record Voeu(Lointain.Demande quoi, double loin) {}
    private static final List<Voeu> VOEUX = new ArrayList<>();
    private static Bout bout(Map<Lointain.Demande, Bout> e, String d, int n, int x, int z, double loin) { var k = new Lointain.Demande(d, n, x, z); Bout b = e.computeIfAbsent(k, q -> new Bout()); b.vu = image; if ((!b.pret && image - b.absent > ABSENT || b.perime) && b.atelier == null && image - b.demande > PERDU && VOEUX.size() < 4096) VOEUX.add(new Voeu(k, loin - n * 1e4 + (b.pret ? 5e4 : 0))); return b; }

    /** Les tronçons couverts par du vrai terrain, dans un carré de C × C qui se répète autour de (cx, cz) : le panorama en mailles n'y va pas. */
    static void couvrir(String d, boolean[] ou, int C, int cx, int cz) {
        var e = etat(); if (e == null || simple) return; for (var i : e.entrySet()) { var k = i.getKey(); Bout b = i.getValue(); if (!b.pret || b.la == null || image - b.vu > 1000 || !k.dimension().equals(d)) continue; int n = b.chunks, x0 = k.x() * n, z0 = k.z() * n; for (int z = Math.max(z0, cz - C / 2 + 1); z < Math.min(z0 + n, cz + C / 2); z++) for (int x = Math.max(x0, cx - C / 2 + 1); x < Math.min(x0 + n, cx + C / 2); x++) if (b.la[(z - z0) * n + x - x0]) ou[(z & C - 1) * C + (x & C - 1)] = true; }
    }

    // --- dessiner ---------------------------------------------------------------------------------------------------------------
    /** f : 0 ce qui cache, 1 l'ajouré, 2 le transparent (de loin en près). */
    static void tracer(Champ c, int f) {
        if (c == null || c.l.isEmpty()) return; RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS); RenderSystem.setShaderTexture(1, c.masque); if (f == 2) { RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); } if (f == 1) RenderSystem.disableCull(); float[] dessus = Tailleur.listeDessus();
        for (int q = f == 0 ? 0 : 1; q < 2; q++) {
            ShaderInstance p = q == 0 ? entier : perce; p.setDefaultUniforms(VertexFormat.Mode.QUADS, c.vue, c.projection, Minecraft.getInstance().getWindow()); p.safeGetUniform("FogStart").set(c.portee * Panoramas.DEBUT); p.safeGetUniform("FogEnd").set((float) c.portee); p.safeGetUniform("Eau").set(f == 2 ? 1f : 0f); p.safeGetUniform("Fondu").set(FONDU); var haut = p.getUniform("Dessus"); if (haut != null) haut.set(dessus); p.apply(); var tronc = p.getUniform("Tronc"); var quarts = p.getUniform("Quarts"); var fin = p.getUniform("Fin"); var unite = p.getUniform("Unite"); var recul = p.getUniform("Recul"); int n = c.l.size();
            for (int i = 0; i < n; i++) { Vue v = c.l.get(f == 2 ? n - 1 - i : i); VertexBuffer b = v.b.formes[f]; if (b == null || f == 0 && v.perce != (q == 1)) continue; p.CHUNK_OFFSET.set(v.x, v.y + v.b.monde, v.z); p.CHUNK_OFFSET.upload(); if (unite != null) { unite.set(v.b.unite); unite.upload(); } if (recul != null) { recul.set(1 - RECUL * v.n); recul.upload(); } if (tronc != null) { tronc.set((float) (v.tx & 127), (float) (v.tz & 127)); tronc.upload(); } if (quarts != null) { quarts.set(v.quarts[0], v.quarts[1], v.quarts[2], v.quarts[3]); quarts.upload(); } if (fin != null) { fin.set(v.fin, v.cote / 2); fin.upload(); } b.bind(); cotes(v, f); }
            p.clear();
        } if (f == 1) RenderSystem.enableCull(); if (f == 2) RenderSystem.disableBlend();
    }

    /** Seulement les côtés qui nous regardent : ceux qui se suivent partent ensemble. */
    private static void cotes(Vue v, int f) {
        int[] c = v.b.cotes[f]; var type = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type(); for (int d = 0; d < 7; d++) { if ((v.cotes >> d & 1) == 0 || c[d + 1] == c[d]) continue; int a = c[d]; while (d < 6 && (v.cotes >> d + 1 & 1) != 0) d++; int n = c[d + 1] - a; org.lwjgl.opengl.GL11.glDrawElements(org.lwjgl.opengl.GL11.GL_TRIANGLES, n / 4 * 6, type.asGLType, (long) a / 4 * 6 * type.bytes); dessines++; points += n; }
    }

    /** Vingt fois par seconde : demander les plus utiles (les grands d'abord), ranger ceux qui sont taillés, oublier les vieux. */
    static void tour() {
        if (vieux) { vieux = false; Tailleur.oublier(); ETATS.values().forEach(e -> { e.values().forEach(Bout::jeter); e.clear(); }); } var e = etat(); if (e == null) { VOEUX.clear(); return; } long t = net.minecraft.Util.getMillis(); int vols = 0, poses = 0;
        for (var i = e.values().iterator(); i.hasNext(); ) {
            Bout b = i.next(); if (b.atelier != null && b.atelier.isDone() && poses < 4) { Tailleur.Taille m = null; try { m = b.atelier.get(); } catch (InterruptedException | ExecutionException x) { com.mojang.logging.LogUtils.getLogger().warn("Lointain : un carré perdu", x); } b.atelier = null; if (m != null && m.la != null) { poses++; b.lacher(); b.points = 0; for (int f = 0; f < 3; f++) if (m.formes[f] != null) { VertexBuffer v = b.formes[f] = new VertexBuffer(VertexBuffer.Usage.STATIC); v.bind(); b.points += m.formes[f].drawState().vertexCount(); v.upload(m.formes[f]); m.formes[f] = null; } VertexBuffer.unbind(); b.bas = m.bas; b.haut = m.haut; b.monde = m.monde; b.unite = m.unite; b.la = m.la; b.cotes = m.cotes; b.chunks = m.chunks; b.pret = true; m.jeter(); } else b.absent = t; }
            if (b.atelier != null || t - b.demande < PERDU) vols++; if (t - b.vu > (e.size() > MAX ? 3_000 : 60_000) && t - b.demande > PERDU) { b.jeter(); i.remove(); }
        }
        if (!VOEUX.isEmpty()) { VOEUX.sort(Comparator.comparingDouble(Voeu::loin)); int neufs = 0; for (Voeu v : VOEUX) { if (vols >= ENVOLS || neufs >= PAR_TOUR) break; Bout b = e.get(v.quoi); if (b == null || b.atelier != null || t - b.demande < PERDU) continue; b.demande = t; vols++; neufs++; net.neoforged.neoforge.network.PacketDistributor.sendToServer(v.quoi); } } VOEUX.clear();
    }
    static String mesure() { var e = etat(); return dessines + " formes de vrai terrain, " + points + " sommets, " + (e == null ? 0 : e.values().stream().filter(b -> b.pret).count()) + " carrés en mémoire, " + (e == null ? 0 : e.values().stream().filter(b -> !b.pret && b.absent == 0 && image - b.vu < 500).count()) + " attendus (" + (e == null ? 0 : e.values().stream().mapToLong(b -> b.points).sum() * 24 >> 20) + " Mo)"; }
    private Volumes() {}
}
