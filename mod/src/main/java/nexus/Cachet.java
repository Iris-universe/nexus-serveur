package nexus;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.*;

/** « ✦ De New World » : l'univers d'où cet objet était venu, avant la 0.73 (o : sa clé, u : son nom). Une ligne à lire, rien d'autre : plus rien ne passe d'un univers à l'autre, donc plus rien n'en reçoit. */
public record Cachet(String o, String u, boolean copie) {
    private static Cachet lire(CompoundTag t) { return t.getString("o").length() > 64 || t.getString("u").length() > 40 ? new Cachet("", "", false) : new Cachet(t.getString("o"), t.getString("u"), (t.getInt("x") & 4) != 0); }
    private CompoundTag ecrire() { CompoundTag t = new CompoundTag(); t.putString("o", o); t.putString("u", u); if (copie) t.putInt("x", 4); return t; }
    static final Codec<Cachet> CODEC = CompoundTag.CODEC.xmap(Cachet::lire, Cachet::ecrire);
    static final StreamCodec<ByteBuf, Cachet> RESEAU = ByteBufCodecs.TRUSTED_COMPOUND_TAG.map(Cachet::lire, Cachet::ecrire);
}
