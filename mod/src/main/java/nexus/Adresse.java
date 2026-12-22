package nexus;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Un endroit, n'importe où : univers (vide = celui-ci), dimension, position. `moment` est réservé au contrat : une version passée d'un univers. */
public record Adresse(String univers, String dimension, double x, double y, double z, String moment) {
    /** y « inconnu » : on arrive à la surface. */
    public static final double SURFACE = -9999;
    public static final Codec<Adresse> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.string(0, 32).fieldOf("univers").forGetter(Adresse::univers), Codec.string(1, 128).fieldOf("dimension").forGetter(Adresse::dimension),
        Codec.DOUBLE.fieldOf("x").forGetter(Adresse::x), Codec.DOUBLE.fieldOf("y").forGetter(Adresse::y), Codec.DOUBLE.fieldOf("z").forGetter(Adresse::z), Codec.string(0, 64).optionalFieldOf("moment", "").forGetter(Adresse::moment)).apply(i, Adresse::new));
    public static Adresse ici(Level l, Vec3 v) { return new Adresse(Univers.id(), l.dimension().location().toString(), v.x, v.y, v.z, ""); }
    public boolean ici() { return univers.isEmpty() || univers.equals(Univers.id()); }
    public ResourceKey<Level> cle() { ResourceLocation r = ResourceLocation.tryParse(dimension); return r == null ? null : ResourceKey.create(Registries.DIMENSION, r); }
    public boolean bonne() { return cle() != null && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Math.abs(x) < 2.9e7 && Math.abs(z) < 2.9e7 && moment.isEmpty(); }
    void ecrire(FriendlyByteBuf b) { b.writeUtf(univers, 32); b.writeUtf(dimension, 128); b.writeDouble(x); b.writeDouble(y); b.writeDouble(z); }
    static Adresse lire(FriendlyByteBuf b) { return new Adresse(b.readUtf(32), b.readUtf(128), b.readDouble(), b.readDouble(), b.readDouble(), ""); }
}
