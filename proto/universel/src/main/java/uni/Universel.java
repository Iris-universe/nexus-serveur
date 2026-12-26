package uni;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.*;

/** Essai du client universel : le serveur décrit ce que ses mods enregistrent, le jeu du joueur en fait des pions. Aucune classe ne voyage. */
@Mod("universel")
public class Universel {
    public static final Logger LOG = LoggerFactory.getLogger("universel");
    public static final int MORCEAU = 900_000, FICHE_MAX = 32 << 20, PAQUET_MAX = 256 << 20;
    /** Ce que tout jeu à jour connaît déjà ; le reste devient des pions. */
    public static boolean connu(ResourceLocation id) { var n = id.getNamespace(); return n.equals("minecraft") || n.equals("neoforge") || n.equals("universel") || n.equals("c") || n.equals("brigadier"); }
    /** Les noms du jeu nu, relevés avant que les mods n'ajoutent les leurs : certains se rangent sous « minecraft » (le lait de NeoForge, les statistiques d'AE2). */
    static final Map<net.minecraft.core.Registry<?>, Set<ResourceLocation>> NU = new IdentityHashMap<>();
    static { for (var r : net.minecraft.core.registries.BuiltInRegistries.REGISTRY) NU.put(r, Set.copyOf(r.keySet())); }
    static boolean base(net.minecraft.core.Registry<?> r, ResourceLocation id) { return id.getNamespace().equals("minecraft") ? NU.getOrDefault(r, Set.of()).contains(id) : connu(id); }
    static ResourceLocation id(String s) { return ResourceLocation.fromNamespaceAndPath("universel", s); }
    static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String s) { return new CustomPacketPayload.Type<>(id(s)); }

    public record Annonce(byte[] fiche, int tailleFiche, byte[] paquet, int taillePaquet) implements CustomPacketPayload {
        public static final Type<Annonce> TYPE = Universel.type("annonce");
        static final StreamCodec<FriendlyByteBuf, Annonce> C = StreamCodec.of((b, a) -> { b.writeByteArray(a.fiche); b.writeVarInt(a.tailleFiche); b.writeByteArray(a.paquet); b.writeVarInt(a.taillePaquet); },
            b -> new Annonce(b.readByteArray(32), b.readVarInt(), b.readByteArray(32), b.readVarInt()));
        public Type<Annonce> type() { return TYPE; }
    }
    public record Voeux(boolean fiche, boolean paquet, boolean pret) implements CustomPacketPayload {
        public static final Type<Voeux> TYPE = Universel.type("voeux");
        static final StreamCodec<FriendlyByteBuf, Voeux> C = StreamCodec.of((b, a) -> { b.writeBoolean(a.fiche); b.writeBoolean(a.paquet); b.writeBoolean(a.pret); }, b -> new Voeux(b.readBoolean(), b.readBoolean(), b.readBoolean()));
        public Type<Voeux> type() { return TYPE; }
    }
    public record Morceau(boolean paquet, int debut, byte[] octets) implements CustomPacketPayload {
        public static final Type<Morceau> TYPE = Universel.type("morceau");
        static final StreamCodec<FriendlyByteBuf, Morceau> C = StreamCodec.of((b, a) -> { b.writeBoolean(a.paquet); b.writeVarInt(a.debut); b.writeByteArray(a.octets); }, b -> new Morceau(b.readBoolean(), b.readVarInt(), b.readByteArray(MORCEAU)));
        public Type<Morceau> type() { return TYPE; }
    }
    /** Les cases d'un menu dont le jeu du joueur n'a pas la classe : x, y et si on peut y poser. */
    public record Cases(int menu, short[] x, short[] y) implements CustomPacketPayload {
        public static final Type<Cases> TYPE = Universel.type("cases");
        static final StreamCodec<FriendlyByteBuf, Cases> C = StreamCodec.of((b, a) -> { b.writeVarInt(a.menu); b.writeVarInt(a.x.length); for (int i = 0; i < a.x.length; i++) { b.writeShort(a.x[i]); b.writeShort(a.y[i]); } },
            b -> { int m = b.readVarInt(), n = b.readVarInt(); if (n < 0 || n > 2000) throw new IllegalArgumentException("trop de cases"); var x = new short[n]; var y = new short[n]; for (int i = 0; i < n; i++) { x[i] = b.readShort(); y[i] = b.readShort(); } return new Cases(m, x, y); });
        public Type<Cases> type() { return TYPE; }
    }

    /** Ce qui ne doit s'exécuter que chez le joueur. */
    public interface Jeu { void annonce(Annonce a, IPayloadContext c); void morceau(Morceau m, IPayloadContext c); void cases(Cases m); void vue(Vue.Donnees d); void relever(FriendlyByteBuf b); void rendu(FriendlyByteBuf b); }
    public static Jeu jeu;
    /** Vrai chez le joueur pendant qu'il parle à un serveur qui lui a envoyé sa fiche. */
    public static volatile boolean pions;
    public static final Set<Connection> universels = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public Universel(IEventBus bus) {
        bus.addListener(RegisterPayloadHandlersEvent.class, e -> {
            var r = e.registrar("1").optional();
            r.configurationToClient(Annonce.TYPE, Annonce.C, (p, c) -> jeu.annonce(p, c));
            r.configurationToClient(Morceau.TYPE, Morceau.C, (p, c) -> jeu.morceau(p, c));
            r.configurationToServer(Voeux.TYPE, Voeux.C, Entree::voeux);
            r.playToClient(Cases.TYPE, Cases.C, (p, c) -> jeu.cases(p));
            r.playToClient(Vue.Donnees.TYPE, Vue.Donnees.C, (p, c) -> jeu.vue(p));
            r.playToServer(Vue.Geste.TYPE, Vue.Geste.C, Vue::geste);
        });
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, e -> Entree.preparer(e.getServer()));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, e -> Banc.commandes(e.getDispatcher()));
        if (FMLEnvironment.dist == Dist.CLIENT) uni.client.Client.debut(bus);
    }
}
