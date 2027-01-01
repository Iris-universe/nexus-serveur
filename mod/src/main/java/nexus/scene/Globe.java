package nexus.scene;

import static org.lwjgl.opengl.GL33C.*;

import com.google.gson.*;
import java.nio.*;
import java.util.*;
import org.joml.*;
import org.joml.Math;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBImage;

/**
 * Une planète vue de près, à la place du ciel (docs/SCENE.md, « Une planète ») : un rayon par point de l'image, l'ellipsoïde, le jour et la nuit, l'air au bord, les étoiles derrière.
 * L'univers dit d'où l'on regarde et où est le Soleil, par huit horloges ; il envoie en route des morceaux de photo plus fins, là où l'on passe. Rien de Minecraft ici.
 */
final class Globe {
    /** Combien de morceaux à la fois, leur côté en points, et la maille, en degrés, où ils se rangent. */ static final int MORCEAUX = 32, COTE = 1024, MAILLE = 5;
    /** Un morceau : son coin nord-ouest, son côté en degrés, son empreinte. */ record Morceau(int lon, int lat, int taille, String sha) {}
    private static final class Place { Morceau m; double depuis; }
    private final Place[] places = new Place[MORCEAUX]; private Set<Morceau> voulus = Set.of(); private final Set<Morceau> enRoute = new HashSet<>(); private int textures, maille, prog; private boolean neuf; private int cote = COTE; private final Map<String, Integer> lieux = new HashMap<>();
    private final FloatBuffer bornes = BufferUtils.createFloatBuffer(MORCEAUX * 4), fondus = BufferUtils.createFloatBuffer(MORCEAUX), neuf9 = BufferUtils.createFloatBuffer(9);

    /** Où l'on est, à cette heure : de la scène vers la planète, la place de l'œil (rayon 1, l'aplati défait), le Soleil dans les deux repères, ce qu'il en reste ici (0 : la planète le cache), et s'il fait jour dessous. */
    static final class Etat { final Matrix3f tour = new Matrix3f(); final Vector3d p = new Vector3d(); double cc, etoiles; final Vector3f soleil = new Vector3f(), ici = new Vector3f(); float clair, dessous; }
    static Etat etat(Scene.Planete g, Horloges h, double t) {
        double r = java.lang.Math.PI / 180, lon = h.a(g.h(), t) * r, lat = h.a(g.h() + 1, t) * r, haut = h.a(g.h() + 2, t), cap = h.a(g.h() + 3, t) * r, sl = h.a(g.h() + 4, t) * r, sa = h.a(g.h() + 5, t) * r; Etat e = new Etat(); e.etoiles = h.a(g.h() + 6, t) * r;
        double cl = java.lang.Math.cos(lat), s = java.lang.Math.sin(lat), co = java.lang.Math.cos(lon), so = java.lang.Math.sin(lon), cc = java.lang.Math.cos(cap), sc = java.lang.Math.sin(cap); Vector3d y = new Vector3d(cl * co, cl * so, s), n = new Vector3d(-s * co, -s * so, cl), est = new Vector3d(-so, co, 0), z = new Vector3d(n).mul(cc).fma(sc, est), x = new Vector3d(y).cross(z);
        e.tour.set((float) x.x, (float) x.y, (float) x.z, (float) y.x, (float) y.y, (float) y.z, (float) z.x, (float) z.y, (float) z.z); double k = 1 + java.lang.Math.max(haut, 1) / g.rayon(), a = 1 / (1 - g.aplati()); e.p.set(y.x * k, y.y * k, y.z * k * a); e.cc = e.p.lengthSquared() - 1;
        e.soleil.set((float) (java.lang.Math.cos(sa) * java.lang.Math.cos(sl)), (float) (java.lang.Math.cos(sa) * java.lang.Math.sin(sl)), (float) java.lang.Math.sin(sa)); e.ici.set(e.soleil.dot((float) x.x, (float) x.y, (float) x.z), e.soleil.dot((float) y.x, (float) y.y, (float) y.z), e.soleil.dot((float) z.x, (float) z.y, (float) z.z));
        // le Soleil passe derrière le bord en quelques secondes ; l'air le rougit et l'éteint avant
        double bord = -java.lang.Math.sqrt(java.lang.Math.max(0, 1 - 1 / (k * k))); e.clair = (float) Math.clamp(0, 1, (e.ici.y - bord + .004) / .02); e.dessous = (float) Math.clamp(0, 1, (e.ici.y + .1) / .35); return e;
    }

    // --- les morceaux ------------------------------------------------------------------------------------------------------------
    /** Ce que l'univers veut qu'on ait : [lon, lat, côté, empreinte] ; rend ceux qui manquent encore. Ce qui n'est plus dans la liste laisse sa place. */
    List<Morceau> vouloir(JsonArray l) {
        if (l.size() > MORCEAUX) throw new IllegalArgumentException("trop de morceaux"); Set<Morceau> v = new LinkedHashSet<>(); for (JsonElement e : l) { JsonArray a = e.getAsJsonArray(); int lon = a.get(0).getAsInt(), lat = a.get(1).getAsInt(), t = a.get(2).getAsInt(); String s = a.get(3).getAsString();
            if (t != 5 && t != 10 && t != 20 || lon < -180 || lon > 180 - t || lat > 90 || lat < t - 90 || (lon + 180) % t != 0 || (90 - lat) % t != 0 || !s.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("morceau"); v.add(new Morceau(lon, lat, t, s)); }
        voulus = v; for (Place p : places) if (p != null && p.m != null && !v.contains(p.m)) { p.m = null; neuf = true; } List<Morceau> r = new ArrayList<>(); for (Morceau m : v) if (!la(m) && enRoute.add(m)) r.add(m); return r;
    }
    private boolean la(Morceau m) { for (Place p : places) if (p != null && m.equals(p.m)) return true; return false; }
    void rate(Morceau m) { enRoute.remove(m); }
    /** Une image JPEG deux fois plus haute que large : le jour, puis les lumières de la nuit. Rend des points rouge, vert, bleu, nuit, et leurs tailles réduites. Loin du fil qui dessine. */
    static ByteBuffer[] lire(byte[] q, boolean moitie) {
        if (q.length < 64 || q.length > 4 << 20 || (q[0] & 255) != 0xFF || (q[1] & 255) != 0xD8) throw new IllegalArgumentException("morceau : JPEG seul"); ByteBuffer j = BufferUtils.createByteBuffer(q.length).put(q).flip(); int[] w = {0}, h = {0}, c = {0}; if (!STBImage.stbi_info_from_memory(j, w, h, c) || w[0] != COTE || h[0] != COTE * 2) throw new IllegalArgumentException("morceau : taille");
        ByteBuffer b = STBImage.stbi_load_from_memory(j, w, h, c, 3); if (b == null) throw new IllegalArgumentException("morceau illisible"); try {
            int n = moitie ? COTE / 2 : COTE, k = COTE / n, bas = COTE * COTE * 3; ByteBuffer r = BufferUtils.createByteBuffer(n * n * 4); for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { int i = (y * k * COTE + x * k) * 3, o = (y * n + x) * 4; r.put(o, b.get(i)).put(o + 1, b.get(i + 1)).put(o + 2, b.get(i + 2)).put(o + 3, b.get(bas + i)); } return tailles(r, n);
        } finally { STBImage.stbi_image_free(b); }
    }
    /** Sur la carte. */
    void poser(Morceau m, ByteBuffer[] b, double t) {
        enRoute.remove(m); if (!voulus.contains(m) || la(m) || textures == 0) return; int n = (int) java.lang.Math.sqrt(b[0].limit() / 4.0); if (n != cote) return; int k = -1; for (int i = 0; i < MORCEAUX && k < 0; i++) if (places[i] == null || places[i].m == null) k = i; if (k < 0) return;
        glActiveTexture(GL_TEXTURE0); int avant = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY), pbo = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING); glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0); glBindTexture(GL_TEXTURE_2D_ARRAY, textures); points(4); niveaux(k, b, n); glBindTexture(GL_TEXTURE_2D_ARRAY, avant); glBindBuffer(GL_PIXEL_UNPACK_BUFFER, pbo); Place p = new Place(); p.m = m; p.depuis = t; places[k] = p; neuf = true;
    }
    private static void points(int a) { glPixelStorei(GL_UNPACK_ROW_LENGTH, 0); glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0); glPixelStorei(GL_UNPACK_SKIP_ROWS, 0); glPixelStorei(GL_UNPACK_ALIGNMENT, a); }
    /** Ses tailles réduites, pour cette place seulement : refaire celles des trente-deux à chaque arrivée se verrait. */
    private static ByteBuffer[] tailles(ByteBuffer b, int n) { List<ByteBuffer> l = new ArrayList<>(); byte[] a = new byte[n * n * 4]; b.get(0, a); while (true) { l.add(b); if (n == 1) return l.toArray(ByteBuffer[]::new); int m = n / 2; byte[] r = new byte[m * m * 4]; for (int y = 0; y < m; y++) for (int x = 0; x < m; x++) { int i = (y * 2 * n + x * 2) * 4, o = (y * m + x) * 4, j = i + n * 4; for (int c = 0; c < 4; c++, i++, j++) r[o + c] = (byte) ((a[i] & 255) + (a[i + 4] & 255) + (a[j] & 255) + (a[j + 4] & 255) + 2 >> 2); } a = r; n = m; b = BufferUtils.createByteBuffer(r.length).put(r).flip(); } }
    private static void niveaux(int k, ByteBuffer[] b, int n) { for (int l = 0; l < b.length; l++, n /= 2) glTexSubImage3D(GL_TEXTURE_2D_ARRAY, l, 0, 0, k, n, n, 1, GL_RGBA, GL_UNSIGNED_BYTE, b[l]); }
    boolean moitie() { return cote < COTE; } boolean prete() { return textures != 0; }

    // --- dessiner ------------------------------------------------------------------------------------------------------------------
    /** Ce que ça pèse sur la carte, rendu une fois. */
    long preparer(int programme, boolean leger) {
        prog = programme; cote = leger ? COTE / 2 : COTE; int a = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY); textures = glGenTextures(); glBindTexture(GL_TEXTURE_2D_ARRAY, textures); points(4); int n = cote, l = 0; for (; ; l++) { glTexImage3D(GL_TEXTURE_2D_ARRAY, l, GL_RGBA8, n, n, MORCEAUX, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null); if (n == 1) break; n /= 2; }
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, l); glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR); glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE); glBindTexture(GL_TEXTURE_2D_ARRAY, a);
        maille = glGenTextures(); int b = glGetInteger(GL_TEXTURE_BINDING_2D); glBindTexture(GL_TEXTURE_2D, maille); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0); glBindTexture(GL_TEXTURE_2D, b); neuf = true; return cote * (long) cote * MORCEAUX * 16 / 3;
    }
    private void ranger() {
        neuf = false; int w = 360 / MAILLE, h = 180 / MAILLE; ByteBuffer b = BufferUtils.createByteBuffer(w * h * 2); for (int k = 0; k < MORCEAUX; k++) { Morceau m = places[k] == null ? null : places[k].m; if (m == null) continue; for (int y = 0; y < m.taille / MAILLE; y++) for (int x = 0; x < m.taille / MAILLE; x++) b.put(((90 - m.lat) / MAILLE + y) * w * 2 + ((m.lon + 180) / MAILLE + x) * 2 + (m.taille > 5 ? 0 : 1), (byte) (k + 1)); }
        points(1); glTexImage2D(GL_TEXTURE_2D, 0, GL_RG8, w, h, 0, GL_RG, GL_UNSIGNED_BYTE, b);
    }
    private int u(String n) { return lieux.computeIfAbsent(n, k -> glGetUniformLocation(prog, k)); }
    /** Un triangle plein écran, le programme et `uInverse` déjà en place ; pix : l'angle d'un point de l'image. */
    void dessiner(Etat e, Scene.Planete g, int jour, int nuit, int etoiles, float pix, double t) {
        int actif = glGetInteger(GL_ACTIVE_TEXTURE); int[] av = new int[6]; for (int i = 0; i < 3; i++) { glActiveTexture(GL_TEXTURE4 + i); av[i * 2] = glGetInteger(i == 0 ? GL_TEXTURE_BINDING_2D_ARRAY : GL_TEXTURE_BINDING_2D); av[i * 2 + 1] = glGetInteger(GL_SAMPLER_BINDING); glBindSampler(4 + i, 0); }
        glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_2D, maille); if (neuf) ranger(); glActiveTexture(GL_TEXTURE4); glBindTexture(GL_TEXTURE_2D_ARRAY, textures); glActiveTexture(GL_TEXTURE6); glBindTexture(GL_TEXTURE_2D, etoiles); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, jour); glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_2D, nuit);
        glUniform1i(u("sMorceaux"), 4); glUniform1i(u("sMaille"), 5); glUniform1i(u("sEtoiles"), 6); bornes.clear(); fondus.clear(); for (Place p : places) { Morceau m = p == null ? null : p.m; if (m == null) { bornes.put(0).put(0).put(0).put(0); fondus.put(0); } else { bornes.put(m.lon).put(m.lat).put(1f / m.taille).put(0); fondus.put((float) Math.clamp(0, 1, (t - p.depuis) / 1.2)); } } glUniform4fv(u("uBornes"), bornes.flip()); glUniform1fv(u("uFondus"), fondus.flip());
        e.tour.get(neuf9); glUniformMatrix3fv(u("uTour"), false, neuf9); glUniform3f(u("uP"), (float) e.p.x, (float) e.p.y, (float) e.p.z); glUniform1f(u("uCC"), (float) e.cc); glUniform1f(u("uAplati"), (float) (1 / (1 - g.aplati()))); glUniform3f(u("uSol"), e.soleil.x, e.soleil.y, e.soleil.z); glUniform2f(u("uSid"), (float) java.lang.Math.cos(e.etoiles), (float) java.lang.Math.sin(e.etoiles)); glUniform1f(u("uPix"), pix); glUniform1f(u("uCote"), cote); glUniform1f(u("uKm"), (float) (g.rayon() / 1000)); glUniform3f(u("uAir"), g.air()[0], g.air()[1], g.air()[2]);
        glDrawArrays(GL_TRIANGLES, 0, 3); for (int i = 0; i < 3; i++) { glActiveTexture(GL_TEXTURE4 + i); glBindTexture(i == 0 ? GL_TEXTURE_2D_ARRAY : GL_TEXTURE_2D, av[i * 2]); glBindSampler(4 + i, av[i * 2 + 1]); } glActiveTexture(actif);
    }
    void oublier() { Arrays.fill(places, null); voulus = Set.of(); enRoute.clear(); neuf = true; }
    void fermer() { if (textures != 0) { glDeleteTextures(textures); glDeleteTextures(maille); textures = maille = 0; } lieux.clear(); oublier(); }

    static final String F = """
        #version 150 core
        in vec3 vD; out vec4 sortieC; uniform sampler2D sImage, sDeux, sMaille, sEtoiles; uniform sampler2DArray sMorceaux; uniform vec4 uBornes[32]; uniform float uFondus[32]; uniform mat3 uTour; uniform vec3 uP, uSol, uAir; uniform vec2 uSid; uniform float uCC, uAplati, uPix, uCote, uKm;
        const float PI = 3.14159265;
        float grain(vec2 x) { return fract(52.9829189 * fract(dot(x, vec2(0.06711056, 0.00583715)))) - 0.5; }
        vec3 air(vec3 d, float b) { if (b > 0.0) return vec3(0.0); float h = (length(uP - d * b) - 1.0) * uKm; vec3 n = normalize(uP - d * b); float s = dot(n, uSol), j = smoothstep(-0.22, 0.12, s); vec3 c = mix(vec3(1.0, 0.36, 0.10), uAir, smoothstep(-0.14, 0.1, s)); return (c * j * exp(-max(h, 0.0) / 9.5) * 1.15 + vec3(0.045, 0.075, 0.04) * exp(-pow((h - 96.0) / 5.0, 2.0)) * (1.0 - j) * 0.7) * step(0.01, uAir.z); }
        vec2 octo(vec3 v) { v /= abs(v.x) + abs(v.y) + abs(v.z); return v.z >= 0.0 ? v.xy : (1.0 - abs(v.yx)) * vec2(v.x < 0.0 ? -1.0 : 1.0, v.y < 0.0 ? -1.0 : 1.0); }
        vec3 deocto(vec2 q) { vec3 v = vec3(q, 1.0 - abs(q.x) - abs(q.y)); if (v.z < 0.0) v.xy = (1.0 - abs(v.yx)) * vec2(v.x < 0.0 ? -1.0 : 1.0, v.y < 0.0 ? -1.0 : 1.0); return normalize(v); }
        // chaque case de la carte du ciel garde son étoile la plus vive : sa place dans la case, son éclat, sa teinte
        vec3 etoiles(vec3 v) { v = vec3(uSid.x * v.x - uSid.y * v.y, uSid.y * v.x + uSid.x * v.y, v.z); ivec2 n = textureSize(sEtoiles, 0); vec2 c = (octo(v) * 0.5 + 0.5) * vec2(n); vec3 r = vec3(0.0); for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) { ivec2 i = ivec2(floor(c)) + ivec2(x, y); if (any(lessThan(i, ivec2(0))) || any(greaterThanEqual(i, n))) continue; vec4 e = texelFetch(sEtoiles, i, 0); if (e.b == 0.0) continue; vec3 s = deocto((vec2(i) + e.rg) / vec2(n) * 2.0 - 1.0);
            float b = pow(10.0, -0.17 * ((1.0 - e.b) * 8.0 - 1.5 - 1.0)), t = clamp(0.9 + 1.0 * b, 1.0, 3.2) * max(uPix, 0.0006) * 0.75, q = length(v - s); if (q > t) continue; float a = e.a * 2.5 - 0.4; r += mix(mix(vec3(0.72, 0.82, 1.0), vec3(1.0), smoothstep(-0.2, 0.5, a)), vec3(1.0, 0.78, 0.55), smoothstep(0.7, 1.7, a)) * clamp(b * 0.95, 0.1, 1.0) * smoothstep(1.0, 0.2, q / t); } return r; }
        vec4 morceau(float k, vec2 ll, float deg, vec4 c) { int i = int(k * 255.0 + 0.5) - 1; if (i < 0) return c; vec4 b = uBornes[i]; vec2 u = vec2(ll.x - b.x, b.y - ll.y) * b.z; float l = log2(max(deg * b.z * uCote, 1.0)); vec4 m = textureLod(sMorceaux, vec3(u, float(i)), l); float f = uFondus[i]; return vec4(mix(c.rgb, m.rgb, f * smoothstep(0.015, 0.05, max(m.r, max(m.g, m.b)))), mix(c.a, m.a, f)); }
        void main() {
            vec3 v = uTour * normalize(vD), d = normalize(vec3(v.xy, v.z * uAplati)); float b = dot(uP, d), dl = b * b - uCC; vec3 c = vec3(0.0); float a = 0.0;
            if (b < 0.0 && dl > 0.0) {
                float t = -b - sqrt(dl); vec3 p = uP + d * t, n = normalize(vec3(p.xy, p.z * uAplati)); float g = max(dot(-d, normalize(p)), 0.02), deg = t * uPix / sqrt(g) * 57.3; vec2 ll = vec2(atan(p.y, p.x), asin(clamp(n.z, -1.0, 1.0))) * 180.0 / PI, u = vec2(ll.x / 360.0 + 0.5, 0.5 - ll.y / 180.0);
                float W = float(textureSize(sImage, 0).x), N = float(textureSize(sDeux, 0).x); vec4 q = vec4(textureLod(sImage, u, log2(max(deg * W / 360.0, 1.0))).rgb, textureLod(sDeux, u, log2(max(deg * N / 360.0, 1.0))).r); vec2 k = texelFetch(sMaille, ivec2(clamp(vec2(ll.x + 180.0, 90.0 - ll.y) / 5.0, vec2(0.0), vec2(71.0, 35.0))), 0).rg; q = morceau(k.y, ll, deg, morceau(k.x, ll, deg, q));
                vec3 jo = pow(q.rgb, vec3(1.9)) * 0.92; float s = dot(n, uSol), j = smoothstep(-0.06, 0.22, s); c = jo * mix(vec3(1.0, 0.55, 0.32), vec3(1.0), smoothstep(0.0, 0.3, s)) * j * (0.25 + 0.85 * max(s, 0.0));
                float w = smoothstep(0.03, 0.0, jo.r - jo.b * 0.6) * step(jo.r, 0.12); c += vec3(1.0, 0.9, 0.72) * w * pow(max(dot(reflect(d, n), uSol), 0.0), 45.0) * 0.16 * j;
                c += vec3(1.0, 0.72, 0.38) * pow(q.a, 1.8) * 1.5 * (1.0 - smoothstep(-0.16, 0.02, s)) + vec3(0.0025, 0.004, 0.008);
                if (uAir.z > 0.01) { float h = pow(1.0 - g, 5.0); c = mix(c, mix(vec3(0.9, 0.45, 0.2), vec3(0.36, 0.58, 1.0), smoothstep(-0.1, 0.15, s)) * 0.75, h * 0.85 * smoothstep(-0.18, 0.12, s)) + vec3(0.03, 0.06, 0.13) * (1.0 - g) * j; c = mix(c, air(d, b) + c * 0.3, smoothstep(0.13, 0.02, g) * 0.7); } a = 1.0;
            } else { c = air(d, b); a = clamp(max(c.r, max(c.g, c.b)) * 1.4, 0.0, 1.0); c += etoiles(v) * (1.0 - a); }
            float so = dot(v, uSol), vu = b < 0.0 ? smoothstep(-0.002, 0.004, -dl) : 1.0; c += vu * (vec3(1.0, 0.96, 0.88) * (smoothstep(0.99994, 0.99997, so) * 30.0 + pow(max(so, 0.0), 900.0) * 0.6 + pow(max(so, 0.0), 60.0) * 0.05));
            c *= 1.25; c = c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14); sortieC = vec4(pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2)) + grain(gl_FragCoord.xy) / 255.0, 1.0);
        }
        """;
}
