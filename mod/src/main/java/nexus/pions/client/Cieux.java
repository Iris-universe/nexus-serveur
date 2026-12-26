package nexus.pions.client;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import nexus.pions.Regles;

/** Le ciel d'un monde, comme son univers le décrit : ce que NeoForge demande d'habitude au code d'un mod. */
public final class Cieux {
    public static DimensionSpecialEffects de(Connection c, ResourceLocation type) {
        Regles.Fond f = Arrivee.de(c).ciels.get(type); if (f == null) return null; double[] t = f.teinte() != null ? f.teinte() : new double[]{.94, .06, .94, .06, .91, .09};
        return new DimensionSpecialEffects(f.nuages(), f.sol(), switch (f.genre()) { case "fin" -> DimensionSpecialEffects.SkyType.END; case "aucun" -> DimensionSpecialEffects.SkyType.NONE; default -> DimensionSpecialEffects.SkyType.NORMAL; }, f.eclaire(), f.ambiante()) {
            @Override public Vec3 getBrightnessDependentFogColor(Vec3 v, float jour) { return v.multiply(jour * t[0] + t[1], jour * t[2] + t[3], jour * t[4] + t[5]); } @Override public boolean isFoggyAt(int x, int z) { return f.brume(); }
        };
    }
    private Cieux() {}
}
