package nexus.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.lang.Math;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.Connection;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import nexus.*;
import nexus.client.aisance.Aisance;
import nexus.pions.*;
import org.joml.*;

/**
 * Le paysage au-delà des chunks (pions/Panorama) : des carrés de mailles, fines près de soi, grosses au loin, dessinés après les vrais blocs et toujours derrière eux. Quand deux mondes se rencontrent, l'autre est
 * dessiné aussi, tête en bas, dans la même image : ni pochoir ni deuxième passe, et les montagnes qui percent le plan se rejoignent d'elles-mêmes.
 */
public final class Panoramas {
    private static ShaderInstance nuanceur, /** Le même, sans rien percer : la carte écarte d'avance ce qui est caché. */ entier;
    static void nuanceurs(RegisterShadersEvent e) { try { e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("panorama"), DefaultVertexFormat.POSITION_COLOR), s -> nuanceur = s); e.registerShader(new ShaderInstance(e.getResourceProvider(), Registre.id("panorama_loin"), DefaultVertexFormat.POSITION_COLOR), s -> entier = s); Volumes.nuanceurs(e); } catch (java.io.IOException x) { throw new java.io.UncheckedIOException(x); } }

    // --- les carrés -----------------------------------------------------------------------------------------------------------
    private static final int ENVOLS = 12, MAX = 500;
    /** Un carré demandé, puis reçu, puis bâti. */
    private static final class Bout { long demande, vu; boolean pret; VertexBuffer forme; int bas, haut, points; Future<Maille> atelier; void jeter() { if (forme != null) forme.close(); forme = null; if (atelier != null) { var a = atelier; atelier = null; if (!a.cancel(false)) try { a.get().jeter(); } catch (Exception x) { /* rien de bâti */ } } } }
    private static final class Etat { final Map<Panorama.Demande, Bout> bouts = new HashMap<>(); final Map<String, Masque> masques = new HashMap<>(); float force; long dessine; void jeter() { bouts.values().forEach(Bout::jeter); masques.values().forEach(Masque::jeter); } }
    private static final Map<Connection, Etat> ETATS = new WeakHashMap<>();
    private static Etat etat() { var n = Minecraft.getInstance().getConnection(); return n == null ? null : ETATS.computeIfAbsent(n.getConnection(), k -> new Etat()); }

    public static void recevoir(Panorama.Vu m, Connection c) {
        Etat e = ETATS.get(c); Bout b = e == null ? null : e.bouts.get(m.quoi()); if (b == null || b.pret || b.atelier != null) return; // jamais demandé : on ne garde rien
        b.atelier = CompletableFuture.supplyAsync(() -> { Panorama.Carre k = Panorama.lire(m.quoi().niveau(), m.quoi().x(), m.quoi().z(), m.corps()); return k == null ? new Maille(null, null, 0, 0) : batir(k); }, net.minecraft.Util.backgroundExecutor());
    }
    private record Maille(MeshData forme, ByteBufferBuilder place, int bas, int haut) { void jeter() { if (forme != null) forme.close(); if (place != null) place.close(); } }

    // --- bâtir : hors du fil du jeu -------------------------------------------------------------------------------------------
    /** Ombre d'une face, comme le jeu : dessus, ouest, est, nord, sud. */ private static final float[] OMBRE = {1, .6f, .6f, .8f, .8f};
    private static int teinte(int c, int face) { float f = OMBRE[face]; return (c >>> 24 & 0xF8 | face) << 24 | Panorama.fois(c, f); }
    private static Maille batir(Panorama.Carre c) {
        final int B = Panorama.BORD, N = Panorama.COTE, p = Panorama.pas(c.niveau); int bas = Integer.MAX_VALUE, haut = Integer.MIN_VALUE; var place = new ByteBufferBuilder(1 << 18); var b = new BufferBuilder(place, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // les dessus : le plus grand rectangle de même hauteur et de même couleur
        boolean[] fait = new boolean[B * B];
        for (int j = 1; j <= N; j++) for (int i = 1; i <= N; i++) {
            int o = j * B + i, h = c.hauteurs[o], k = c.couleurs[o]; bas = Math.min(bas, h); haut = Math.max(haut, h); if (fait[o]) continue; int l = 1, m = 1; while (i + l <= N && !fait[o + l] && c.hauteurs[o + l] == h && c.couleurs[o + l] == k) l++;
            suite: while (j + m <= N) { for (int q = 0; q < l; q++) { int w = o + m * B + q; if (fait[w] || c.hauteurs[w] != h || c.couleurs[w] != k) break suite; } m++; } for (int q = 0; q < m; q++) Arrays.fill(fait, o + q * B, o + q * B + l, true);
            float x0 = (i - 1) * p, x1 = x0 + l * p, z0 = (j - 1) * p, z1 = z0 + m * p; int t = teinte(k, 0); point(b, x0, h, z0, t); point(b, x0, h, z1, t); point(b, x1, h, z1, t); point(b, x1, h, z0, t);
        }
        // les côtés : une bande par suite de mailles pareilles ; au bord du carré elle descend plus bas, au cas où le voisin soit plus grossier
        for (int f = 1; f <= 4; f++) { int dx = f == 1 ? -1 : f == 2 ? 1 : 0, dz = f == 3 ? -1 : f == 4 ? 1 : 0, le = dx != 0 ? B : 1;
            for (int a = 1; a <= N; a++) for (int s = 1; s <= N; s++) {
                int o = dx != 0 ? s * B + a : a * B + s, h = c.hauteurs[o], k = c.couleurs[o], v = fond(c, o, a, dx + dz, dz * B + dx, p); if (v >= h) continue; int l = 1; while (s + l <= N && c.hauteurs[o + l * le] == h && c.couleurs[o + l * le] == k && fond(c, o + l * le, a, dx + dz, dz * B + dx, p) == v) l++;
                float u0 = (s - 1) * p, u1 = u0 + l * p, w = (a - 1 + (dx + dz > 0 ? 1 : 0)) * p; int t = teinte(k, f); bas = Math.min(bas, v);
                switch (f) { case 1 -> { point(b, w, h, u0, t); point(b, w, v, u0, t); point(b, w, v, u1, t); point(b, w, h, u1, t); } case 2 -> { point(b, w, h, u1, t); point(b, w, v, u1, t); point(b, w, v, u0, t); point(b, w, h, u0, t); }
                    case 3 -> { point(b, u1, h, w, t); point(b, u1, v, w, t); point(b, u0, v, w, t); point(b, u0, h, w, t); } default -> { point(b, u0, h, w, t); point(b, u0, v, w, t); point(b, u1, v, w, t); point(b, u1, h, w, t); } } s += l - 1;
            } }
        return new Maille(b.build(), place, bas, haut);
    }
    /** Jusqu'où descend ce côté. */ private static int fond(Panorama.Carre c, int o, int a, int sens, int d, int p) { int v = c.hauteurs[o + d]; return a == (sens < 0 ? 1 : Panorama.COTE) ? Math.min(v, c.hauteurs[o]) - 2 * p : v; }
    private static void point(BufferBuilder b, float x, float y, float z, int c) { b.addVertex(x, y, z).setColor(c); }

    // --- là où les vrais blocs sont dessinés ------------------------------------------------------------------------------------
    /** 128 × 128 tronçons, qui se répètent. Rouge : le vrai monde est affiché depuis un moment, sauf sur ses bords, où le lointain passe dessous (il bouche ce que la différence de hauteur laisserait voir). Vert : le même, bords compris, pour l'eau, qui ne doit pas se voir deux fois. Bleu : le vrai terrain lointain y est. */
    private static final class Masque {
        private static final int C = 128; private DynamicTexture image; private final int[] depuis = new int[C * C]; private final boolean[] plein = new boolean[C * C], /** Vrai terrain lointain (Volumes). */ couvert = new boolean[C * C]; private long fait = -1; /** Au-delà, il n'y a plus rien de vrai. */ double portee;
        void jeter() { if (image != null) image.close(); image = null; }
        void suivre(String d, ClientLevel l, double x, double z, int vue) {
            long t = net.minecraft.Util.getMillis(); if (t - fait < 150) return; fait = t; int r = Math.min(vue + 1, 30), cx = Mth.floor(x) >> 4, cz = Mth.floor(z) >> 4, n = 2 * r + 1; boolean[] la = new boolean[n * n]; if (l != null) for (int i = 0; i < n * n; i++) la[i] = l.getChunkSource().hasChunk(cx - r + i % n, cz - r + i / n);
            Arrays.fill(plein, false); Arrays.fill(couvert, false); Volumes.couvrir(d, couvert, C, cx, cz); boolean[] sur = new boolean[C * C]; double max = (vue - 1.5) * 16; portee = vue * 16 + 16;
            for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) { boolean tout = true; for (int k = 0; k < 9 && tout; k++) tout = la[(j - 1 + k / 3) * n + i - 1 + k % 3]; if (tout) sur[ou(cx - r + i, cz - r + j)] = true; }
            for (int i = 0; i < C * C; i++) depuis[i] = sur[i] ? Math.min(depuis[i] + 1, 99) : 0;
            for (int j = 2; j < n - 2; j++) for (int i = 2; i < n - 2; i++) { int a = cx - r + i, b = cz - r + j; if (Math.hypot(a * 16 + 8 - x, b * 16 + 8 - z) > max) continue; boolean tout = true; for (int k = 0; k < 9 && tout; k++) tout = depuis[ou(a - 1 + k % 3, b - 1 + k / 3)] > 5; plein[ou(a, b)] = tout; }
            bord = max; for (int j = -r; j <= r; j++) for (int i = -r; i <= r; i++) if (!plein[ou(cx + i, cz + j)]) bord = Math.min(bord, Math.hypot(i * 16 + 8 - (x - cx * 16), j * 16 + 8 - (z - cz * 16)) - 12); bord = Math.max(0, bord);
            if (image == null) { image = new DynamicTexture(C, C, false); image.setFilter(false, false); } NativeImage p = image.getPixels(); for (int i = 0; i < C * C; i++) p.setPixelRGBA(i % C, i / C, 0xFF000000 | (plein[i] ? 0xFF : 0) | (depuis[i] > 5 ? 0xFF00 : 0) | (couvert[i] ? 0xFF0000 : 0)); image.upload();
        }
        /** Jusqu'où tout est affiché en vrai autour du joueur, en blocs ; 0 si un tronçon manque sous ses pieds. */ private double bord; double bord() { return bord; }
        private static int ou(int x, int z) { return (z & C - 1) * C + (x & C - 1); }
        /** Rien à dessiner de ce carré : tout est déjà là en vrai. */ boolean cache(int x, int z, int cote, double ox, double oz) { int k = cote >> 4; if (Math.max(Math.abs(x + cote / 2 - ox), Math.abs(z + cote / 2 - oz)) + cote / 2 > 1000) return false; for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) { int o = ou((x >> 4) + i, (z >> 4) + j); if (!plein[o] && !couvert[o]) return false; } return true; }
    }
    /** Le monde d'en face, s'il est déjà ouvert chez ce joueur. */
    private static ClientLevel monde(String d) { if (!net.neoforged.fml.ModList.get().isLoaded("immersive_portals_core")) return null; return Faces.monde(d); }
    private static final class Faces { static ClientLevel monde(String d) { if (qouteall.imm_ptl.core.ClientWorldLoader.getIsInitialized()) for (ClientLevel l : qouteall.imm_ptl.core.ClientWorldLoader.getClientWorlds()) if (l.dimension().location().toString().equals(d)) return l; return null; } }

    // --- dessiner ---------------------------------------------------------------------------------------------------------------
    static void brancher(IEventBus jeu) {
        jeu.addListener((RenderLevelStageEvent e) -> { if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) dessiner(e); }); jeu.addListener((ClientTickEvent.Post e) -> tour());
        jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> Volumes.quitter()); jeu.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ETATS.entrySet().removeIf(x -> { if (x.getKey().isConnected()) return false; x.getValue().jeter(); return true; }));
    }
    private record Vue(Bout b, float x, float y, float z, int tx, int tz, double loin, boolean perce) {}
    private static long image; static int dessines, points;
    private static int portee(ClientLevel l) { if (l == null || nuanceur == null || entier == null || Shaders.paquet() || Rendu.reglage() == Rendu.Reglage.AUCUN) return 0; Integer p = Regles.de(l).panoramas.get(l.dimension().location().toString()); return p == null ? 0 : Aisance.panorama(p); }

    private static void dessiner(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance(); ClientLevel l = mc.level; int r = portee(l); if (r == 0 || Pochoir.fondue() || !Rendu.clair(e.getCamera())) return; Etat s = etat(); if (s == null) return; Regles g = Regles.de(l); String ici = l.dimension().location().toString(), la = g.enFace(ici); Vec3 o = e.getCamera().getPosition(); image = net.minecraft.Util.getMillis(); int vue = mc.options.getEffectiveRenderDistance(); boolean porte = Pochoir.la() != null; dessines = points = Volumes.dessines = Volumes.points = 0;
        // la profondeur ne se coupe pas : on voit bien plus loin que le jeu
        Matrix4f projection = e.getProjectionMatrix(), coupe = new Matrix4f(projection); coupe.m02(coupe.m03() * .5f).m12(coupe.m13() * .5f).m22(coupe.m23() * .5f).m32(coupe.m33() * .5f);
        RenderSystem.enableDepthTest(); RenderSystem.depthFunc(515); RenderSystem.depthMask(true); RenderSystem.disableBlend(); RenderSystem.enableCull(); RenderSystem.setShaderColor(1, 1, 1, 1); Volumes.Champ a, b = null;
        a = monde(s, ici, l, o, e.getModelViewMatrix(), projection, coupe, r, porte ? Aisance.porte(vue) : vue);
        if (la != null && g.panoramas.containsKey(la)) { int plan = g.rencontre(ici).plan(); b = monde(s, la, monde(la), new Vec3(o.x, 2 * plan - o.y, -o.z), new Matrix4f(e.getModelViewMatrix()).rotateX(Mth.PI), projection, coupe, Aisance.panorama(g.panoramas.get(la)), Aisance.porte(vue)); }
        var jour = mc.gameRenderer.lightTexture(); jour.turnOnLightLayer(); Volumes.tracer(a, 2); Volumes.tracer(b, 2); jour.turnOffLightLayer(); VertexBuffer.unbind(); if (dessines + Volumes.dessines > 0) s.dessine = image;
    }
    private static Volumes.Champ monde(Etat s, String d, ClientLevel l, Vec3 o, Matrix4f vue, Matrix4f projection, Matrix4f coupe, int r, int vrais) {
        Masque m = s.masques.computeIfAbsent(d, k -> new Masque()); m.suivre(d, l, o.x, o.z, vrais); List<Vue> liste = new ArrayList<>(); int n = r > 1200 ? 4 : 3, c = Panorama.cote(n), f = Aisance.mailles(); FrustumIntersection champ = new FrustumIntersection(new Matrix4f(coupe).mul(vue));
        for (int z = Math.floorDiv(Mth.floor(o.z) - r, c); z <= Math.floorDiv(Mth.floor(o.z) + r, c); z++) for (int x = Math.floorDiv(Mth.floor(o.x) - r, c); x <= Math.floorDiv(Mth.floor(o.x) + r, c); x++) choisir(s, d, n, x, z, o, r, f, m, champ, liste);
        Volumes.Champ v = Volumes.champ(d, o, vue, projection, champ, r, m.bord(), m.image.getId()); Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer(); Volumes.tracer(v, 0); Volumes.tracer(v, 1); if (liste.isEmpty()) return v;
        liste.sort(Comparator.comparingDouble(Vue::loin)); RenderSystem.setShaderTexture(0, m.image.getId()); tracer(liste, true, nuanceur, vue, projection, r); tracer(liste, false, entier, vue, projection, r); return v;
    }
    private static void tracer(List<Vue> liste, boolean perces, ShaderInstance p, Matrix4f vue, Matrix4f projection, int r) {
        p.setDefaultUniforms(VertexFormat.Mode.QUADS, vue, projection, Minecraft.getInstance().getWindow()); p.safeGetUniform("FogStart").set(r * DEBUT); p.safeGetUniform("FogEnd").set((float) r); p.apply(); var tronc = p.getUniform("Tronc");
        for (Vue v : liste) if (v.perce == perces) { p.CHUNK_OFFSET.set(v.x, v.y, v.z); p.CHUNK_OFFSET.upload(); if (tronc != null) { tronc.set((float) (v.tx & 127), (float) (v.tz & 127)); tronc.upload(); } v.b.forme.bind(); v.b.forme.draw(); dessines++; points += v.b.points; } p.clear();
    }
    /** Ce carré, ou ses quatre quarts s'il est près et qu'ils sont tous là. Vrai : l'endroit est couvert. */
    private static boolean choisir(Etat s, String d, int n, int x, int z, Vec3 o, int r, int fin, Masque m, FrustumIntersection champ, List<Vue> l) {
        int c = Panorama.cote(n); double dx = Math.max(0, Math.max((double) x * c - o.x, o.x - (double) (x + 1) * c)), dz = Math.max(0, Math.max((double) z * c - o.z, o.z - (double) (z + 1) * c)), loin = Math.hypot(dx, dz); if (loin > r) return true; if (n < 4 && m.cache(x * c, z * c, c, o.x, o.z)) return true;
        Bout b = bout(s, d, n, x, z, loin);
        if (n > fin && loin < c * .75) { int avant = l.size(); boolean tout = true; for (int q = 0; q < 4; q++) tout &= choisir(s, d, n - 1, 2 * x + (q & 1), 2 * z + (q >> 1), o, r, fin, m, champ, l); if (tout) return true; if (b.pret) while (l.size() > avant) l.removeLast(); else return false; }
        if (!b.pret) return false; if (b.forme == null) return true; float px = (float) ((double) x * c - o.x), py = (float) -o.y, pz = (float) ((double) z * c - o.z); if (champ.testAab(px, py + b.bas, pz, px + c, py + b.haut, pz + c)) l.add(new Vue(b, px, py, pz, x * (c >> 4), z * (c >> 4), loin, loin < 1000)); return true;
    }
    private record Voeu(Panorama.Demande quoi, double loin) {}
    private static final List<Voeu> VOEUX = new ArrayList<>();
    private static Bout bout(Etat s, String d, int n, int x, int z, double loin) { var k = new Panorama.Demande(d, n, x, z); Bout b = s.bouts.computeIfAbsent(k, q -> new Bout()); b.vu = image; if (!b.pret && b.atelier == null && image - b.demande > 10_000 && VOEUX.size() < 4096) VOEUX.add(new Voeu(k, loin - n * 1e5)); return b; }

    /** Vingt fois par seconde : demander les plus utiles (les grands d'abord, puis les plus proches), ranger ceux qui sont bâtis, oublier les vieux. */
    private static void tour() {
        Volumes.tour(); Etat s = etat(); if (s == null) { VOEUX.clear(); return; } var n = Minecraft.getInstance().getConnection(); long t = net.minecraft.Util.getMillis(); s.force = Mth.clamp(s.force + (t - s.dessine < 500 ? .05f : -.1f), 0, 1); int vols = 0, poses = 0;
        for (var i = s.bouts.values().iterator(); i.hasNext(); ) {
            Bout b = i.next(); if (b.atelier != null && b.atelier.isDone() && poses++ < 4) { Maille m = null; try { m = b.atelier.get(); } catch (InterruptedException | ExecutionException x) { com.mojang.logging.LogUtils.getLogger().warn("Panorama : un carré perdu", x); } b.atelier = null; b.pret = true; if (m != null && m.forme != null) { b.forme = new VertexBuffer(VertexBuffer.Usage.STATIC); b.forme.bind(); b.points = m.forme.drawState().vertexCount(); b.forme.upload(m.forme); VertexBuffer.unbind(); b.bas = m.bas; b.haut = m.haut; m.place.close(); } else if (m != null) m.jeter(); }
            if (!b.pret && t - b.demande < 10_000) vols++; if (t - b.vu > (s.bouts.size() > MAX ? 2_000 : 60_000) && t - b.demande > 10_000) { b.jeter(); i.remove(); }
        }
        if (n.hasChannel(Panorama.Demande.T)) { VOEUX.sort(Comparator.comparingDouble(Voeu::loin)); for (Voeu v : VOEUX) { if (vols >= ENVOLS) break; Bout b = s.bouts.get(v.quoi); if (b == null || b.pret || b.atelier != null || t - b.demande < 10_000) continue; b.demande = t; vols++; net.neoforged.neoforge.network.PacketDistributor.sendToServer(v.quoi); } } VOEUX.clear();
    }

    /** Où commence la brume, en part de la portée. */ static final float DEBUT = .3f;
    /** La brume des vrais blocs devient celle du panorama : ils s'y fondent au lieu de s'effacer avant lui. */
    static boolean brume(ViewportEvent.RenderFog e) {
        Etat s = etat(); if (s == null || s.force <= 0) return false; int r = portee(Minecraft.getInstance().level); if (r == 0) return false; float f = s.force * s.force; e.setNearPlaneDistance(Mth.lerp(f, e.getNearPlaneDistance(), r * DEBUT)); e.setFarPlaneDistance(Mth.lerp(f, e.getFarPlaneDistance(), r)); e.setCanceled(true); return true;
    }
    /** Pour mesurer : carrés et sommets de la dernière image. */ public static String mesure() { Etat s = etat(); return dessines + " carrés dessinés, " + points + " sommets ; " + (s == null ? 0 : s.bouts.size()) + " en mémoire · " + Volumes.mesure(); }
    private Panoramas() {}
}
