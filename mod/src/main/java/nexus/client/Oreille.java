package nexus.client;

import java.io.IOException;
import java.nio.*;
import java.util.*;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.*;
import net.minecraft.util.Mth;
import org.lwjgl.openal.*;

/**
 * Le traitement du son d'un ressenti : le vrai son du jeu, passé dans les filtres d'OpenAL (EFX) : aigus étouffés, écho, salle, hauteur. Rien n'est rejoué ni remplacé.
 * Le volume ne monte jamais : ce qu'on ajoute en écho est d'abord retiré du son direct, donc la somme reste sous le réglage du joueur, même si tout tombe en même temps.
 * Et ce que joue la musique est mesuré au passage (graves, médiums, aigus) pour que l'image puisse la suivre.
 */
public final class Oreille {
    /** Une source d'OpenAL (mixin/VoieMixin). */ public interface Voie { int nexus$source(); float nexus$hauteur(); boolean nexus$flux(); }
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** Lus par le fil du son. */ private static volatile float aigus, echo, salle, hauteur = 1, retard = .18f, duree = 3; private static volatile boolean marche, seule; private static boolean avant;
    // --- sur le fil du son seulement
    private static boolean pret, sans; private static int filtre, envoi, casierEcho, casierSalle, effetEcho, effetSalle, sorties;
    /** Le moteur du son redémarre (autre casque, paquet de ressources) : rien de ce qu'on y avait fait n'existe plus. */ static void neuf() { pret = sans = false; }

    static void tour() {
        float[] s = Ressentis.son; boolean m = Ressentis.actif() && (s[0] > 1e-3 || s[1] > 1e-3 || s[2] > 1e-3 || Math.abs(s[3] - 1) > 1e-3); if (!m && !avant) return; avant = m; aigus = s[0]; echo = s[1]; salle = s[2]; hauteur = m ? s[3] : 1; retard = (float) (Ressentis.echoMs / 1000); duree = (float) Ressentis.salleS; seule = Ressentis.musique; marche = m;
        Minecraft.getInstance().getSoundManager().soundEngine.channelAccess.executeOnChannels(l -> { if (marche) regler(); l.forEach(c -> appliquer((Voie) c)); });
    }
    private static boolean preparer() {
        if (pret || sans) return pret; try {
            long c = ALC10.alcGetCurrentContext(), d = ALC10.alcGetContextsDevice(c); if (!ALC10.alcIsExtensionPresent(d, "ALC_EXT_EFX")) { sans = true; LOG.warn("Ce système n'a pas les filtres d'OpenAL : seule la hauteur du son change"); return false; }
            sorties = ALC10.alcGetInteger(d, EXTEfx.ALC_MAX_AUXILIARY_SENDS); AL10.alGetError(); filtre = EXTEfx.alGenFilters(); envoi = EXTEfx.alGenFilters(); for (int f : new int[]{filtre, envoi}) EXTEfx.alFilteri(f, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            effetEcho = EXTEfx.alGenEffects(); EXTEfx.alEffecti(effetEcho, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_ECHO); effetSalle = EXTEfx.alGenEffects(); EXTEfx.alEffecti(effetSalle, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB); casierEcho = EXTEfx.alGenAuxiliaryEffectSlots(); casierSalle = EXTEfx.alGenAuxiliaryEffectSlots();
            EXTEfx.alEffectf(effetEcho, EXTEfx.AL_ECHO_DELAY, retard); EXTEfx.alEffectf(effetEcho, EXTEfx.AL_ECHO_LRDELAY, retard); EXTEfx.alEffectf(effetEcho, EXTEfx.AL_ECHO_FEEDBACK, .4f); EXTEfx.alEffectf(effetEcho, EXTEfx.AL_ECHO_DAMPING, .6f); EXTEfx.alEffectf(effetEcho, EXTEfx.AL_ECHO_SPREAD, .5f); EXTEfx.alAuxiliaryEffectSloti(casierEcho, EXTEfx.AL_EFFECTSLOT_EFFECT, effetEcho);
            EXTEfx.alEffectf(effetSalle, EXTEfx.AL_REVERB_DECAY_TIME, duree); EXTEfx.alEffectf(effetSalle, EXTEfx.AL_REVERB_GAIN, .32f); EXTEfx.alEffectf(effetSalle, EXTEfx.AL_REVERB_GAINHF, .6f); EXTEfx.alEffectf(effetSalle, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, 1.1f); EXTEfx.alAuxiliaryEffectSloti(casierSalle, EXTEfx.AL_EFFECTSLOT_EFFECT, effetSalle);
            int e = AL10.alGetError(); if (e != 0) { sans = true; LOG.warn("Filtres du son refusés ({}) : seule la hauteur change", e); return false; } LOG.info("Filtres du son prêts, {} envois", sorties); return pret = true;
        } catch (RuntimeException | LinkageError e) { sans = true; LOG.warn("Pas de filtres du son", e); return false; }
    }
    /** Ce qui reste du son direct une fois retiré ce que l'écho et la salle rendent, avec de la marge : mesuré, la pointe ne monte pas (jeu réel, sortie écrite dans un fichier). */
    private static float direct() { return Math.max(.3f, 1 - .5f * (sorties > 0 ? echo : 0) - .5f * (sorties > 1 ? salle : 0)); }
    private static float vieuxRetard, vieuxDuree;
    private static void regler() {
        if (!preparer()) return; EXTEfx.alFilterf(filtre, EXTEfx.AL_LOWPASS_GAIN, direct()); EXTEfx.alFilterf(filtre, EXTEfx.AL_LOWPASS_GAINHF, (float) Math.pow(.02, aigus)); EXTEfx.alFilterf(envoi, EXTEfx.AL_LOWPASS_GAIN, 1); EXTEfx.alFilterf(envoi, EXTEfx.AL_LOWPASS_GAINHF, (float) Math.pow(.02, Math.min(1, aigus + .3f)));
        EXTEfx.alAuxiliaryEffectSlotf(casierEcho, EXTEfx.AL_EFFECTSLOT_GAIN, .18f * echo); EXTEfx.alAuxiliaryEffectSlotf(casierSalle, EXTEfx.AL_EFFECTSLOT_GAIN, .3f * salle);
        if (vieuxRetard != retard && echo < .05f) { vieuxRetard = retard; EXTEfx.alEffectf(effetEcho, EXTEfx.AL_ECHO_DELAY, retard); EXTEfx.alEffectf(effetEcho, EXTEfx.AL_ECHO_LRDELAY, retard); EXTEfx.alAuxiliaryEffectSloti(casierEcho, EXTEfx.AL_EFFECTSLOT_EFFECT, effetEcho); }
        if (vieuxDuree != duree && salle < .05f) { vieuxDuree = duree; EXTEfx.alEffectf(effetSalle, EXTEfx.AL_REVERB_DECAY_TIME, duree); EXTEfx.alAuxiliaryEffectSloti(casierSalle, EXTEfx.AL_EFFECTSLOT_EFFECT, effetSalle); }
    }
    /** Une voie qui joue, ou qui va commencer (mixin/VoieMixin) : elle prend l'état du moment. */
    public static void appliquer(Voie v) {
        int s = v.nexus$source(); boolean oui = marche && (!seule || v.nexus$flux()); AL10.alSourcef(s, AL10.AL_PITCH, v.nexus$hauteur() * (oui ? hauteur : 1)); if (!pret) return;
        AL10.alSourcei(s, EXTEfx.AL_DIRECT_FILTER, oui ? filtre : EXTEfx.AL_FILTER_NULL); if (sorties > 0) AL11.alSource3i(s, EXTEfx.AL_AUXILIARY_SEND_FILTER, oui && echo > .001f ? casierEcho : EXTEfx.AL_EFFECTSLOT_NULL, 0, oui ? envoi : EXTEfx.AL_FILTER_NULL); if (sorties > 1) AL11.alSource3i(s, EXTEfx.AL_AUXILIARY_SEND_FILTER, oui && salle > .001f ? casierSalle : EXTEfx.AL_EFFECTSLOT_NULL, 1, oui ? envoi : EXTEfx.AL_FILTER_NULL);
        AL10.alGetError();
    }
    /** Une voie qui commence ; rien à faire presque toujours. */ public static void commencer(Voie v) { if (marche) { regler(); appliquer(v); } }
    public static float hauteur(boolean flux) { return marche && (!seule || flux) ? hauteur : 1; }

    // --- écouter ----------------------------------------------------------------------------------------------------------------------------
    private static final Set<Ecoute> ECOUTES = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    /** mixin/MorceauxMixin : un son long (disque, musique) est mesuré pendant qu'il se lit. */
    public static AudioStream suivre(AudioStream a) { if (!Ressentis.possible() || a instanceof Ecoute) return a; Ecoute e = new Ecoute(a); ECOUTES.add(e); return e; }
    /** Ce qui s'entend maintenant : musique, graves, médiums, aigus, de 0 à 1, adoucis. */
    static void ecouter(float[] o) {
        float[] m = new float[4]; long t = System.nanoTime(); synchronized (ECOUTES) { for (Ecoute e : ECOUTES) if (t - e.lecture < 3_500_000_000L) { e.ici += .05 * hauteur(true); float[] v = e.a(); if (v != null) for (int i = 0; i < 4; i++) m[i] = Math.max(m[i], v[i]); } } for (int i = 0; i < 4; i++) o[i] += (m[i] - o[i]) * (m[i] > o[i] ? .4f : .12f);
    }
    private static final class Ecoute implements AudioStream {
        private static final int PAS = 20, GARDE = 512; private final AudioStream de; private final AudioFormat f; private final int voies, pas; private final float[][] mesures = new float[GARDE][]; private volatile int fait; private int n; private double g, a, sg, sm, sa; private final double kg, ka; private final float[] haut = {.02f, .02f, .01f}; private final ArrayDeque<Integer> morceaux = new ArrayDeque<>();
        /** Où en est l'oreille, en secondes depuis le début de la lecture. */ volatile double ici; volatile long lecture = System.nanoTime();
        Ecoute(AudioStream de) { this.de = de; f = de.getFormat(); voies = f.getChannels(); pas = Math.max(1, (int) f.getSampleRate() / PAS); kg = 1 - Math.exp(-2 * Math.PI * 180 / f.getSampleRate()); ka = 1 - Math.exp(-2 * Math.PI * 2500 / f.getSampleRate()); }
        @Override public AudioFormat getFormat() { return f; } @Override public void close() throws IOException { ECOUTES.remove(this); de.close(); }
        /** Le jeu garde quatre morceaux d'avance : quand il en demande un, le premier vient de finir. On sait donc où en est l'oreille. */
        @Override public ByteBuffer read(int taille) throws IOException {
            lecture = System.nanoTime(); if (morceaux.size() == 4) { morceaux.poll(); int s = 0; for (int i : morceaux) s += i; ici = fait / (double) PAS - s / (double) f.getSampleRate(); }
            ByteBuffer b = de.read(taille); if (b == null || f.getSampleSizeInBits() != 16) return b; ShortBuffer s = b.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer(); int k = s.remaining() / voies; morceaux.add(k);
            for (int i = 0; i < k; i++) { double v = 0; for (int c = 0; c < voies; c++) v += s.get(i * voies + c); v /= 32768. * voies; g += (v - g) * kg; a += (v - a) * ka; double m = a - g, h = v - a; sg += g * g; sm += m * m; sa += h * h; if (++n == pas) { mesures[fait % GARDE] = new float[]{niveau(sg, 0), niveau(sm, 1), niveau(sa, 2)}; fait++; n = 0; sg = sm = sa = 0; } } return b;
        }
        /** Rapporté au plus fort des dernières secondes : un morceau doux fait vivre l'image autant qu'un morceau fort. */
        private float niveau(double s, int i) { float r = (float) Math.sqrt(s / pas); haut[i] = Math.max(Math.max(r, .008f), haut[i] * .997f); return r < .002f ? 0 : Mth.clamp(r / haut[i], 0, 1); }
        float[] a() { int i = (int) (ici * PAS); if (i < 0 || i >= fait || fait - i >= GARDE) return null; float[] m = mesures[i % GARDE]; return m == null ? null : new float[]{Math.max(m[0], Math.max(m[1], m[2])) > .05f ? 1 : 0, m[0], m[1], m[2]}; }
    }
    private Oreille() {}
}
