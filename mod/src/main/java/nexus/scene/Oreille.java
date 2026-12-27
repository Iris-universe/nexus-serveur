package nexus.scene;

import static org.lwjgl.openal.AL11.*;

import java.nio.*;
import java.util.*;
import org.joml.*;

/** Les sons d'une scène, posés autour de l'oreille. OpenAL seulement, à côté de ceux du jeu qui nous héberge ; au plus douze à la fois. */
public final class Oreille implements AutoCloseable {
    private static final int VOIX = 12; private final Map<Integer, Integer> sons = new HashMap<>(), voix = new HashMap<>();
    /** Sans carte son, le jeu n'a pas ouvert OpenAL : rien à faire non plus. */
    private static boolean possible() { try { return org.lwjgl.openal.AL.getCapabilities().OpenAL11 && org.lwjgl.openal.ALC10.alcGetCurrentContext() != 0; } catch (IllegalStateException e) { return false; } }
    /** La porte par où on l'entend, dans la scène ; null : on y est. */ public Ouie.Trou trou;
    /** À chaque image. vue : de la scène vers l'œil ; volume 0 : silence. */
    public void tour(Visite v, Matrix4f vue, Vector3d oeil, float volume) {
        if (v.scene == null || !v.prete() || !possible()) return; List<double[]> l = new ArrayList<>();
        if (volume > .001f) for (int i = 0; i < v.scene.sources.length; i++) { Scene.Source s = v.scene.sources[i]; Ouie.Entendu e = trou == null ? null : Ouie.entendre(oeil, new Vector3d(s.p()[0], s.p()[1], s.p()[2]), trou); double d = e == null ? oeil.distance(s.p()[0], s.p()[1], s.p()[2]) : e.chemin(); if (d < s.portee() && v.horloges.vitesse(s.h()) != 0) { double k = 1 - d / s.portee(); l.add(e == null ? new double[]{i, s.volume() * k * k, s.p()[0] - oeil.x, s.p()[1] - oeil.y, s.p()[2] - oeil.z, 1} : new double[]{i, s.volume() * k * k * e.force(), e.x(), e.y(), e.z(), e.clair()}); } }
        l.sort(Comparator.comparingDouble(x -> -x[1])); if (l.size() > VOIX) l = l.subList(0, VOIX); Set<Integer> la = new HashSet<>(); for (double[] x : l) la.add((int) x[0]);
        voix.entrySet().removeIf(e -> { if (la.contains(e.getKey())) return false; alSourceStop(e.getValue()); alDeleteSources(e.getValue()); return true; });
        for (double[] x : l) {
            int i = (int) x[0]; Scene.Source s = v.scene.sources[i]; Integer q = voix.get(i);
            if (q == null) { int b = son(v, s.son()); if (b == 0) continue; alGetError(); q = alGenSources(); if (alGetError() != AL_NO_ERROR || q == 0) break; alSourcei(q, AL_BUFFER, b); alSourcei(q, AL_LOOPING, AL_TRUE); alSourcei(q, AL_SOURCE_RELATIVE, AL_TRUE); alSourcef(q, AL_ROLLOFF_FACTOR, 0); alSourcef(q, AL_SEC_OFFSET, 0); alSourcef(q, AL_GAIN, 0); alSourcePlay(q); voix.put(i, q); }
            Vector3f p = vue.transformDirection(new Vector3f((float) x[2], (float) x[3], (float) x[4])); alSource3f(q, AL_POSITION, p.x, p.y, p.z); alSourcef(q, AL_GAIN, (float) x[1] * volume); Etouffe.poser(q, (float) x[5]);
        }
    }
    /** Un WAV déjà vérifié (Visite.son). */
    private int son(Visite v, int i) { return sons.computeIfAbsent(i, k -> { byte[] w = v.son(k); if (w == null) return 0; ByteBuffer b = ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN); ByteBuffer d = ByteBuffer.allocateDirect(w.length - 44 & ~1).order(ByteOrder.nativeOrder()); d.put(w, 44, d.capacity()).flip(); alGetError(); int n = alGenBuffers(); if (alGetError() != AL_NO_ERROR) return 0; alBufferData(n, AL_FORMAT_MONO16, d, b.getInt(24)); return n; }); }
    public void taire() { if (voix.isEmpty() || !possible()) { voix.clear(); return; } for (int q : voix.values()) { alSourceStop(q); alDeleteSources(q); } voix.clear(); }
    @Override public void close() { taire(); if (possible()) for (int b : sons.values()) if (b != 0) alDeleteBuffers(b); sons.clear(); }
}
