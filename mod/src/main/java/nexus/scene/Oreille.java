package nexus.scene;

import static org.lwjgl.openal.AL11.*;

import java.nio.*;
import java.util.*;
import org.joml.*;

/** Les sons d'une scène, posés autour de l'oreille. OpenAL seulement, à côté de ceux du jeu qui nous héberge ; au plus douze à la fois. */
public final class Oreille implements AutoCloseable {
    private static final int VOIX = 12, BREFS = 20; private final Map<Integer, float[]> brefs = new LinkedHashMap<>(); private final Map<Integer, Integer> sons = new HashMap<>(), voix = new HashMap<>();
    /** Sans carte son, le jeu n'a pas ouvert OpenAL : rien à faire non plus. */
    private static boolean possible() { try { return org.lwjgl.openal.AL.getCapabilities().OpenAL11 && org.lwjgl.openal.ALC10.alcGetCurrentContext() != 0; } catch (IllegalStateException e) { return false; } }
    /** À chaque image. vue : de la scène vers l'œil ; volume 0 : silence. */
    public void tour(Visite v, Matrix4f vue, Vector3d oeil, float volume) {
        if (v.scene == null || !v.prete() || !possible()) return; if (lieu != v.changements) { lieu = v.changements; close(); } brefs(v, vue, oeil, volume); List<double[]> l = new ArrayList<>();
        if (volume > .001f) for (int i = 0; i < v.scene.sources.length; i++) { Scene.Source s = v.scene.sources[i]; double d = oeil.distance(s.p()[0], s.p()[1], s.p()[2]); if (d < s.portee() && v.horloges.vitesse(s.h()) != 0) { double k = 1 - d / s.portee(); l.add(new double[]{i, s.volume() * k * k}); } }
        l.sort(Comparator.comparingDouble(x -> -x[1])); if (l.size() > VOIX) l = l.subList(0, VOIX); Set<Integer> la = new HashSet<>(); for (double[] x : l) la.add((int) x[0]);
        voix.entrySet().removeIf(e -> { if (la.contains(e.getKey())) return false; alSourceStop(e.getValue()); alDeleteSources(e.getValue()); return true; });
        for (double[] x : l) {
            int i = (int) x[0]; Scene.Source s = v.scene.sources[i]; Integer q = voix.get(i);
            if (q == null) { int b = son(v, s.son()); if (b == 0) continue; alGetError(); q = alGenSources(); if (alGetError() != AL_NO_ERROR || q == 0) break; alSourcei(q, AL_BUFFER, b); alSourcei(q, AL_LOOPING, AL_TRUE); alSourcei(q, AL_SOURCE_RELATIVE, AL_TRUE); alSourcef(q, AL_ROLLOFF_FACTOR, 0); alSourcef(q, AL_SEC_OFFSET, 0); alSourcef(q, AL_GAIN, 0); alSourcePlay(q); voix.put(i, q); }
            Vector3f p = vue.transformDirection(new Vector3f((float) (s.p()[0] - oeil.x), (float) (s.p()[1] - oeil.y), (float) (s.p()[2] - oeil.z))); alSource3f(q, AL_POSITION, p.x, p.y, p.z); alSourcef(q, AL_GAIN, (float) x[1] * volume);
        }
    }
    /** Un autre lieu a d'autres sons. */ private int lieu;
    /** Les bruits qui naissent et s'éteignent d'eux-mêmes, suivis des yeux tant qu'ils durent. */
    private void brefs(Visite v, Matrix4f vue, Vector3d oeil, float volume) {
        double t = v.heure() - Visite.RETARD; brefs.entrySet().removeIf(e -> { if (alGetSourcei(e.getKey(), AL_SOURCE_STATE) != AL_STOPPED) return false; alDeleteSources(e.getKey()); return true; });
        for (Iterator<Visite.Bruit> i = v.bruits.iterator(); i.hasNext(); ) { Visite.Bruit b = i.next(); if (b.t() > t) continue; i.remove(); if (t - b.t() > .5 && b.t() != 0 || volume <= .001f) continue; int n = son(v, b.son()); if (n == 0) continue; if (b.p() != null && oeil.distance(b.p()[0], b.p()[1], b.p()[2]) > b.portee()) continue; if (brefs.size() >= BREFS) { int q = brefs.keySet().iterator().next(); alSourceStop(q); alDeleteSources(q); brefs.remove(q); } alGetError(); int q = alGenSources(); if (alGetError() != AL_NO_ERROR || q == 0) break; alSourcei(q, AL_BUFFER, n); alSourcei(q, AL_SOURCE_RELATIVE, AL_TRUE); alSourcef(q, AL_ROLLOFF_FACTOR, 0); float[] p = b.p() == null ? new float[]{0, 0, 0, b.volume(), 0} : new float[]{b.p()[0], b.p()[1], b.p()[2], b.volume(), b.portee()}; placer(q, p, vue, oeil, volume); alSourcePlay(q); brefs.put(q, p); }
        brefs.forEach((q, p) -> placer(q, p, vue, oeil, volume));
    }
    private static void placer(int q, float[] p, Matrix4f vue, Vector3d oeil, float volume) { if (p[4] == 0) { alSource3f(q, AL_POSITION, 0, 0, 0); alSourcef(q, AL_GAIN, p[3] * volume); return; } double d = oeil.distance(p[0], p[1], p[2]); Vector3f w = vue.transformDirection(new Vector3f((float) (p[0] - oeil.x), (float) (p[1] - oeil.y), (float) (p[2] - oeil.z))); alSource3f(q, AL_POSITION, w.x, w.y, w.z); alSourcef(q, AL_GAIN, (float) java.lang.Math.clamp((p[4] - d) / (p[4] * .83), 0, 1) * p[3] * volume); }
    /** Un WAV déjà vérifié (Visite.son). */
    private int son(Visite v, int i) { return sons.computeIfAbsent(i, k -> { byte[] w = v.son(k); if (w == null) return 0; ByteBuffer b = ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN); ByteBuffer d = ByteBuffer.allocateDirect(w.length - 44 & ~1).order(ByteOrder.nativeOrder()); d.put(w, 44, d.capacity()).flip(); alGetError(); int n = alGenBuffers(); if (alGetError() != AL_NO_ERROR) return 0; alBufferData(n, AL_FORMAT_MONO16, d, b.getInt(24)); return n; }); }
    public void taire() { if (voix.isEmpty() && brefs.isEmpty() || !possible()) { voix.clear(); brefs.clear(); return; } for (int q : brefs.keySet()) { alSourceStop(q); alDeleteSources(q); } brefs.clear(); for (int q : voix.values()) { alSourceStop(q); alDeleteSources(q); } voix.clear(); }
    @Override public void close() { taire(); if (possible()) for (int b : sons.values()) if (b != 0) alDeleteBuffers(b); sons.clear(); }
}
