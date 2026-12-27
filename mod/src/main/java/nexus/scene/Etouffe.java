package nexus.scene;

import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.EXTEfx.*;

import org.lwjgl.openal.*;

/** Étouffer un son : on lui retire ses aigus, avec les filtres d'OpenAL (EFX). Sans eux, il est seulement plus bas. */
public final class Etouffe {
    private static final int PAS = 24; private static final int[] FILTRES = new int[PAS]; private static long contexte; private static boolean la;
    /** clair : de 0 (sourd) à 1 (tel quel). */
    public static synchronized void poser(int source, float clair) {
        long c = ALC10.alcGetCurrentContext(); if (c == 0) return;
        if (c != contexte) { contexte = c; java.util.Arrays.fill(FILTRES, 0); la = ALC10.alcIsExtensionPresent(ALC10.alcGetContextsDevice(c), "ALC_EXT_EFX") && AL.getCapabilities().alGenFilters != 0; }
        if (!la) return; int k = Math.clamp(Math.round(clair * PAS), 1, PAS); if (k == PAS) { alSourcei(source, AL_DIRECT_FILTER, AL_FILTER_NULL); return; }
        if (FILTRES[k] == 0) { alGetError(); int f = alGenFilters(); alFilteri(f, AL_FILTER_TYPE, AL_FILTER_LOWPASS); alFilterf(f, AL_LOWPASS_GAIN, 1); alFilterf(f, AL_LOWPASS_GAINHF, (float) Math.pow(k / (double) PAS, 1.3)); if (alGetError() != AL_NO_ERROR) { la = false; return; } FILTRES[k] = f; }
        alSourcei(source, AL_DIRECT_FILTER, FILTRES[k]);
    }
    private Etouffe() {}
}
