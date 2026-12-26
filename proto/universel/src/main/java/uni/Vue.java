package uni;

import net.minecraft.network.*;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Niveau B : ce que le jumeau dessine (données), ce que le joueur touche (gestes). */
public class Vue {
    public static final int MAX = 900_000;
    public record Donnees(byte quoi, int cle, byte[] octets) implements CustomPacketPayload {
        public static final Type<Donnees> TYPE = Universel.type("vue");
        static final StreamCodec<FriendlyByteBuf, Donnees> C = StreamCodec.of((b, a) -> { b.writeByte(a.quoi); b.writeVarInt(a.cle); b.writeByteArray(a.octets); }, b -> new Donnees(b.readByte(), b.readVarInt(), b.readByteArray(MAX)));
        public Type<Donnees> type() { return TYPE; }
    }
    public record Geste(byte quoi, float x, float y, int a, int b, int c, long t) implements CustomPacketPayload {
        public static final Type<Geste> TYPE = Universel.type("geste");
        static final StreamCodec<FriendlyByteBuf, Geste> C = StreamCodec.of((o, g) -> { o.writeByte(g.quoi); o.writeFloat(g.x); o.writeFloat(g.y); o.writeInt(g.a); o.writeInt(g.b); o.writeInt(g.c); o.writeLong(g.t); },
            o -> new Geste(o.readByte(), o.readFloat(), o.readFloat(), o.readInt(), o.readInt(), o.readInt(), o.readLong()));
        public Type<Geste> type() { return TYPE; }
    }
    /** Posé par le jumeau quand il tourne dans ce programme. */
    public static java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, Geste> jumeau;
    static void geste(Geste g, IPayloadContext c) { if (jumeau != null) jumeau.accept((net.minecraft.server.level.ServerPlayer) c.player(), g); }
}
