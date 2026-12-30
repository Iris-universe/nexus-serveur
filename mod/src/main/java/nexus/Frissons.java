package nexus;

import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * De quoi mettre en scène une peur, chez un seul joueur (docs/FRISSONS.md) : la brume qui se referme, les sons du monde qui s'éteignent un par un, des pas derrière lui, ses paupières, des blocs qu'il est seul à voir autrement.
 * Le mod n'en déclenche aucune et n'en raconte aucune : c'est au code d'un univers. Rien n'est changé dans le monde. Se taire deux secondes suffit à tout rendre comme avant.
 * Les limites sont dans le jeu du joueur (client/Frissons) : rien ne clignote, rien ne passe son réglage de volume, et son réglage à lui l'emporte toujours.
 */
public final class Frissons {
    /** Ce que le joueur accepte, dans les options du mod : tout ; rien de près ni de brusque ; rien du tout. */ public enum Reglage { COMPLET, DOUX, COUPE }
    /**
     * Ce qu'il doit sentir, là, maintenant. force : de 0 à 1, lue par les ressentis (`frisson`). brume : à combien de blocs on ne voit plus rien, 0 pour aucune ; couleur : la sienne en plein jour. ferme : ses paupières. coeur : 0 aucun, 1 affolé.
     * pas : quelqu'un marche derrière lui, à ecart blocs, à son rythme (0 : personne). regards : les bêtes tournent la tête vers lui. nappe : un fond sonore qui tourne (vide : aucun), nappeV : sa force. sons : ce qui reste de chaque sorte de son du jeu, dans l'ordre de SoundSource.
     */
    public record Etat(float force, float brume, int couleur, float ferme, float coeur, float pas, float ecart, float regards, String nappe, float nappeV, float[] sons) implements CustomPacketPayload {
        static final Type<Etat> T = Reseau.type("frisson");
        static final StreamCodec<ByteBuf, Etat> C = StreamCodec.of((b, e) -> { b.writeFloat(e.force); b.writeFloat(e.brume); b.writeInt(e.couleur); b.writeFloat(e.ferme); b.writeFloat(e.coeur); b.writeFloat(e.pas); b.writeFloat(e.ecart); b.writeFloat(e.regards); ByteBufCodecs.stringUtf8(200).encode(b, e.nappe); b.writeFloat(e.nappeV); b.writeByte(e.sons.length); for (float f : e.sons) b.writeFloat(f); },
            b -> { float a = b.readFloat(), r = b.readFloat(); int c = b.readInt(); float f = b.readFloat(), k = b.readFloat(), p = b.readFloat(), d = b.readFloat(), g = b.readFloat(); String n = ByteBufCodecs.stringUtf8(200).decode(b); float v = b.readFloat(); float[] s = new float[b.readUnsignedByte()]; for (int i = 0; i < s.length; i++) s[i] = b.readFloat(); return new Etat(a, r, c, f, k, p, d, g, n, v, s); });
        @Override public Type<Etat> type() { return T; }
    }
    /** Un son pour lui seul, que le silence n'éteint pas. ou : 0 à cet endroit du monde, 1 derrière lui (x : de côté, y : plus haut, z : à combien), 2 dans sa tête. */
    public record Bruit(String son, byte ou, Vec3 p, float volume, float hauteur) implements CustomPacketPayload {
        static final Type<Bruit> T = Reseau.type("frisson_bruit");
        static final StreamCodec<ByteBuf, Bruit> C = StreamCodec.of((b, e) -> { ByteBufCodecs.stringUtf8(200).encode(b, e.son); b.writeByte(e.ou); b.writeDouble(e.p.x); b.writeDouble(e.p.y); b.writeDouble(e.p.z); b.writeFloat(e.volume); b.writeFloat(e.hauteur); }, b -> new Bruit(ByteBufCodecs.stringUtf8(200).decode(b), b.readByte(), new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), b.readFloat(), b.readFloat()));
        @Override public Type<Bruit> type() { return T; }
    }
    /** Du jeu : ce que le joueur a réglé. */
    public record Veut(int reglage) implements CustomPacketPayload { public static final Type<Veut> T = Reseau.type("frisson_veut"); static final StreamCodec<ByteBuf, Veut> C = ByteBufCodecs.VAR_INT.map(Veut::new, Veut::reglage); @Override public Type<Veut> type() { return T; } }

    static void canaux(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var o = e.registrar("1").optional(); o.playToClient(Etat.T, Etat.C, (p, c) -> nexus.client.Frissons.recevoir(p)); o.playToClient(Bruit.T, Bruit.C, (p, c) -> nexus.client.Frissons.bruit(p));
        o.playToServer(Veut.T, Veut.C, (p, c) -> { if (c.player() instanceof ServerPlayer j) REGLAGES.put(j.getUUID(), Reglage.values()[Math.clamp(p.reglage, 0, 2)]); });
    }
    private static final Map<UUID, Reglage> REGLAGES = new HashMap<>();
    /** Son jeu sait-il faire ? */ public static boolean peut(ServerPlayer j) { return j.connection.hasChannel(Etat.T) && Apparitions.peut(j) && !Scenes.parti(j.getUUID()); }
    /** Ce qu'il accepte ; COUPE tant que son jeu n'a rien dit. */ public static Reglage reglage(ServerPlayer j) { return peut(j) ? REGLAGES.getOrDefault(j.getUUID(), Reglage.COUPE) : Reglage.COUPE; }
    /** À redire au moins toutes les deux secondes ; cinq fois par seconde suffisent, son jeu glisse de l'une à l'autre. */ public static void sentir(ServerPlayer j, Etat e) { if (peut(j)) PacketDistributor.sendToPlayer(j, e); }
    public static void bruit(ServerPlayer j, ResourceLocation son, int ou, Vec3 p, double volume, double hauteur) { if (peut(j)) PacketDistributor.sendToPlayer(j, new Bruit(son.toString(), (byte) ou, p, (float) volume, (float) hauteur)); }
    /** Tout le monde du son, entier. */ public static float[] sons() { float[] f = new float[SoundSource.values().length]; Arrays.fill(f, 1); return f; }

    // --- des blocs vus autrement ----------------------------------------------------------------------------------------------------------------
    /** Ce que chacun voit à la place du vrai. Le monde, lui, ne sait rien. */ private static final class Masque { final ServerLevel l; final Map<BlockPos, BlockState> b = new HashMap<>(); Masque(ServerLevel l) { this.l = l; } }
    private static final Map<UUID, Masque> MASQUES = new HashMap<>();
    /** Ce bloc devient s pour lui seul, jusqu'à `demasquer`, son départ ou un changement du vrai. La même boîte de choc (ou aucune) : sinon il se cognerait à ce qu'il ne voit pas ; refusé sinon. */
    public static boolean masquer(ServerPlayer j, BlockPos p, BlockState s) {
        ServerLevel l = j.serverLevel(); if (!peut(j) || !pareil(l, p, s)) return false;
        Masque m = MASQUES.get(j.getUUID()); if (m == null || m.l != l) { demasquer(j); MASQUES.put(j.getUUID(), m = new Masque(l)); } if (m.b.size() >= 256) return false; m.b.put(p.immutable(), s); j.connection.send(new ClientboundBlockUpdatePacket(p, s)); return true;
    }
    /** Se cogne-t-on à l'un exactement comme à l'autre ? */ static boolean pareil(ServerLevel l, BlockPos p, BlockState s) { return !Shapes.joinIsNotEmpty(l.getBlockState(p).getCollisionShape(l, p), s.getCollisionShape(l, p), BooleanOp.NOT_SAME); }
    public static boolean masque(ServerPlayer j, BlockPos p) { Masque m = MASQUES.get(j.getUUID()); return m != null && m.b.containsKey(p); }
    /** Le vrai bloc revient. Par le chemin ordinaire du jeu : tous ceux qui le voient le reçoivent tel qu'il est, même derrière une porte. */
    public static void demasquer(ServerPlayer j, BlockPos p) { Masque m = MASQUES.get(j.getUUID()); if (m != null && m.b.remove(p) != null) m.l.getChunkSource().blockChanged(p); }
    public static void demasquer(ServerPlayer j) { Masque m = MASQUES.remove(j.getUUID()); if (m != null) m.b.keySet().forEach(m.l.getChunkSource()::blockChanged); }

    static void brancher(IEventBus jeu) {
        // un morceau de terrain renvoyé arrive vrai : on y remet ce qu'il croyait voir
        jeu.addListener((ChunkWatchEvent.Sent e) -> { Masque m = MASQUES.get(e.getPlayer().getUUID()); if (m != null && m.l == e.getLevel()) m.b.forEach((p, s) -> { if (e.getPos().equals(new net.minecraft.world.level.ChunkPos(p))) e.getPlayer().connection.send(new ClientboundBlockUpdatePacket(p, s)); }); });
        jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { MASQUES.remove(e.getEntity().getUUID()); REGLAGES.remove(e.getEntity().getUUID()); });
        jeu.addListener((ServerTickEvent.Post e) -> { if (!MASQUES.isEmpty() && e.getServer().getTickCount() % 20 == 0) for (UUID u : List.copyOf(MASQUES.keySet())) { ServerPlayer j = e.getServer().getPlayerList().getPlayer(u); if (j == null) MASQUES.remove(u); else if (MASQUES.get(u).l != j.level()) demasquer(j); } });
        jeu.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { MASQUES.clear(); REGLAGES.clear(); });
    }
    private Frissons() {}
}
