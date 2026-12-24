package nexus.client;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.util.*;
import net.minecraft.world.level.LightLayer;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** L'air d'un univers : quelques lueurs qui flottent dehors la nuit, et de loin en loin un son très bas. Rien sous terre, rien sous la pluie. */
final class Ambiance {
    private static final Map<String, Integer> ATTENTE = new HashMap<>();
    static void tour(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance(); if (mc.level == null || mc.player == null || mc.isPaused()) return; Rendu.Vu u = Rendu.courant(); Voute v = u == null ? null : u.voute(); if (v == null) return; RandomSource h = mc.level.random; BlockPos ici = mc.player.blockPosition(); float nuit = v.nuit(mc.level); boolean dehors = mc.level.getBrightness(LightLayer.SKY, ici) > 8;
        if (dehors && v.lueurs.length > 0 && mc.level.getRainLevel(1) < .3f && h.nextFloat() < v.densite * nuit * .28f) {
            double x = mc.player.getX() + (h.nextDouble() - .5) * 36, z = mc.player.getZ() + (h.nextDouble() - .5) * 36; int y = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            if (java.lang.Math.abs(y - mc.player.getY()) < 14) { var p = mc.particleEngine.createParticle(ParticleTypes.END_ROD, x, y + .4 + h.nextDouble() * 3.5, z, (h.nextDouble() - .5) * .012, .004 + h.nextDouble() * .008, (h.nextDouble() - .5) * .012); if (p != null) { int k = 3 * h.nextInt(v.lueurs.length / 3); p.setColor(v.lueurs[k], v.lueurs[k + 1], v.lueurs[k + 2]); p.scale(.55f + h.nextFloat() * .35f); p.setLifetime(90 + h.nextInt(90)); } }
        }
        if (dehors) for (JsonObject s : v.sons) { String q = s.get("quand").getAsString(), id = s.get("id").getAsString(); if (q.equals("nuit") && nuit < .8f || q.equals("jour") && nuit > .2f) continue; int toutes = (int) (s.get("toutes").getAsFloat() * 20), r = ATTENTE.merge(id + q, -1, (a, b) -> a + b); if (r > 0) continue; ATTENTE.put(id + q, toutes / 2 + h.nextInt(toutes));
            ResourceLocation l = ResourceLocation.tryParse(id); if (l != null) mc.getSoundManager().play(new SimpleSoundInstance(l, SoundSource.AMBIENT, s.get("force").getAsFloat(), s.get("grave").getAsFloat() * (.94f + h.nextFloat() * .12f), RandomSource.create(h.nextLong()), false, 0, net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE, 0, 0, 0, true)); }
    }
    private Ambiance() {}
}
