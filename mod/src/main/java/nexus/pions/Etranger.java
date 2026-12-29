package nexus.pions;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.*;

/**
 * Entrer chez quelqu'un dont le monde a des blocs, des objets et des créatures que ce jeu n'a pas, sans rien installer. Le serveur les décrit (Description) : des nombres, des mots, des images, des sons ;
 * jamais du code. Le jeu du joueur en fait des pions (Pions) : un par nom, à la bonne forme, à la bonne image. Tout ce qu'ils font se décide chez le serveur.
 * Chaque connexion garde ses propres numéros (Table) : deux univers peuvent être ouverts à la fois. Voir « Les pions » dans docs/ARCHITECTURE.md.
 */
public final class Etranger {
    public static final Logger LOG = LoggerFactory.getLogger("nexus/pions");
    public static final int MORCEAU = 900_000, FICHE_MAX = 32 << 20, PAQUET_MAX = 256 << 20, TOUCHES = 3, VALEURS = 64;
    /** Les mods du modpack public et leurs espaces de noms : chacun les a déjà. Le reste devient des pions. */
    private static final Set<String> COMMUNS = Set.of("minecraft", "neoforge", "c", "brigadier", "nexus", "ordi", "immersive_portals", "immersive_portals_core", "imm_ptl", "iportal", "q_misc_util", "chunky", "cloth_config", "entityculling", "transition", "trender", "ferritecore", "iris", "sodium", "lithium", "modernfix", "jei", "mezz_config", "mcef", "spark",
        "fabric_api_base", "fabric_block_view_api_v2", "fabric_renderer_api_v1", "fabric_rendering_data_attachment_v1", "sedna", "ceres");
    static boolean commun(String mod) { return COMMUNS.contains(mod); }
    public static boolean connu(ResourceLocation id) { return COMMUNS.contains(id.getNamespace()); }
    /** Les noms du jeu nu, relevés avant que les mods n'ajoutent les leurs : certains se rangent sous « minecraft ». */
    private static final Map<Registry<?>, Set<ResourceLocation>> NU = new IdentityHashMap<>();
    static { for (var r : BuiltInRegistries.REGISTRY) NU.put(r, Set.copyOf(r.keySet())); }
    /** Le lait de NeoForge n'existe que si un mod le demande (Mekanism), et il s'appelle minecraft:milk dans une liste que NU n'a pas. */
    private static final ResourceLocation LAIT = ResourceLocation.withDefaultNamespace("milk");
    static boolean base(Registry<?> r, ResourceLocation id) { return !(r == (Object) net.neoforged.neoforge.registries.NeoForgeRegistries.FLUID_TYPES && id.equals(LAIT)) && deBase(r, id); }
    private static boolean deBase(Registry<?> r, ResourceLocation id) { return id.getNamespace().equals("minecraft") && NU.containsKey(r) ? NU.get(r).contains(id) : connu(id); }

    static ResourceLocation id(String s) { return ResourceLocation.fromNamespaceAndPath("nexus", s); }
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String s) { return new CustomPacketPayload.Type<>(id(s)); }

    /** mods : ceux que ce serveur a en plus. Un jeu qui les a tous n'a besoin de rien. */
    public record Annonce(byte[] fiche, int tailleFiche, byte[] paquet, int taillePaquet, List<String> mods) implements CustomPacketPayload {
        public static final Type<Annonce> T = Etranger.type("pions_annonce");
        static final StreamCodec<FriendlyByteBuf, Annonce> C = StreamCodec.of((b, a) -> { b.writeByteArray(a.fiche); b.writeVarInt(a.tailleFiche); b.writeByteArray(a.paquet); b.writeVarInt(a.taillePaquet); b.writeCollection(a.mods, (x, s) -> x.writeUtf(s, 64)); },
            b -> new Annonce(b.readByteArray(32), b.readVarInt(), b.readByteArray(32), b.readVarInt(), b.readCollection(n -> new ArrayList<>(Math.min(n, 1000)), x -> x.readUtf(64))));
        @Override public Type<Annonce> type() { return T; }
    }
    /** Ce qu'il lui manque ; prêt : il a tout ; complet : il a les vrais mods, rien à filtrer pour lui. */
    public record Voeux(boolean fiche, boolean paquet, boolean pret, boolean complet) implements CustomPacketPayload {
        public static final Type<Voeux> T = Etranger.type("pions_voeux");
        static final StreamCodec<FriendlyByteBuf, Voeux> C = StreamCodec.of((b, a) -> { b.writeBoolean(a.fiche); b.writeBoolean(a.paquet); b.writeBoolean(a.pret); b.writeBoolean(a.complet); }, b -> new Voeux(b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readBoolean()));
        @Override public Type<Voeux> type() { return T; }
    }
    public record Morceau(boolean paquet, int debut, byte[] octets) implements CustomPacketPayload {
        public static final Type<Morceau> T = Etranger.type("pions_morceau");
        static final StreamCodec<FriendlyByteBuf, Morceau> C = StreamCodec.of((b, a) -> { b.writeBoolean(a.paquet); b.writeVarInt(a.debut); b.writeByteArray(a.octets); }, b -> new Morceau(b.readBoolean(), b.readVarInt(), b.readByteArray(MORCEAU)));
        @Override public Type<Morceau> type() { return T; }
    }
    /** Les cases d'un menu dont ce jeu n'a pas la classe. */
    public record Cases(int menu, short[] x, short[] y) implements CustomPacketPayload {
        public static final Type<Cases> T = Etranger.type("pions_cases");
        static final StreamCodec<FriendlyByteBuf, Cases> C = StreamCodec.of((b, a) -> { b.writeVarInt(a.menu); b.writeVarInt(a.x.length); for (int i = 0; i < a.x.length; i++) { b.writeShort(a.x[i]); b.writeShort(a.y[i]); } },
            b -> { int m = b.readVarInt(), n = b.readVarInt(); if (n < 0 || n > 2000) throw new IllegalArgumentException("trop de cases"); var x = new short[n]; var y = new short[n]; for (int i = 0; i < n; i++) { x[i] = b.readShort(); y[i] = b.readShort(); } return new Cases(m, x, y); });
        @Override public Type<Cases> type() { return T; }
    }
    /** Ce que l'univers dit d'une créature en direct : les `entrees` de son Allure, dans l'ordre du fichier. */
    public record Etats(int entite, float[] valeurs) implements CustomPacketPayload {
        public static final Type<Etats> T = Etranger.type("pions_etats");
        static final StreamCodec<FriendlyByteBuf, Etats> C = StreamCodec.of((b, a) -> { b.writeVarInt(a.entite); b.writeByte(a.valeurs.length); for (float v : a.valeurs) b.writeFloat(v); },
            b -> { int e = b.readVarInt(), n = b.readByte(); if (n < 0 || n > VALEURS) throw new IllegalArgumentException("trop de valeurs"); var v = new float[n]; for (int i = 0; i < n; i++) v[i] = b.readFloat(); return new Etats(e, v); });
        @Override public Type<Etats> type() { return T; }
    }
    /** Une des touches libres (réglables), appuyée ou relâchée. L'univers en fait ce qu'il veut (Gestes). */
    public record Touche(int n, boolean bas) implements CustomPacketPayload {
        public static final Type<Touche> T = Etranger.type("pions_touche");
        static final StreamCodec<FriendlyByteBuf, Touche> C = StreamCodec.of((b, a) -> { b.writeByte(a.n); b.writeBoolean(a.bas); }, b -> new Touche(b.readByte(), b.readBoolean()));
        @Override public Type<Touche> type() { return T; }
    }
    /** Les règles de cet univers (Regles), quand elles changent en cours de partie. */
    public record ReglesVues(byte[] json) implements CustomPacketPayload {
        public static final Type<ReglesVues> T = Etranger.type("pions_regles");
        static final StreamCodec<FriendlyByteBuf, ReglesVues> C = StreamCodec.of((b, a) -> b.writeByteArray(a.json), b -> new ReglesVues(b.readByteArray(Regles.OCTETS)));
        @Override public Type<ReglesVues> type() { return T; }
    }
    /** Dans le décor copié d'une autre machine (Miroir) : les blocs que ce serveur-ci ne connaît pas. Qui a les pions de là-bas les voit tels qu'ils sont. octets : comprimé, vide pour effacer. */
    public record Decor(int place, byte[] octets) implements CustomPacketPayload {
        public static final Type<Decor> T = Etranger.type("pions_decor");
        static final StreamCodec<FriendlyByteBuf, Decor> C = StreamCodec.of((b, a) -> { b.writeVarInt(a.place); b.writeByteArray(a.octets); }, b -> new Decor(b.readVarInt(), b.readByteArray(1 << 19)));
        @Override public Type<Decor> type() { return T; }
    }

    /** Ce qui ne s'exécute que chez le joueur. */
    public interface Jeu { void annonce(Annonce a, IPayloadContext c); void morceau(Morceau m, IPayloadContext c); void cases(Cases m); void etats(Etats e); void regles(ReglesVues r, Connection c); void decor(Decor d, Connection c); Regles regles(Level l); void relever(FriendlyByteBuf b); List<net.minecraft.world.item.Item> objets(); }
    public static Jeu jeu;
    /** Côté serveur : ceux qui n'ont pas les mods d'ici. */
    public static final Set<Connection> SANS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    public static boolean sans(Connection c) { return !SANS.isEmpty() && SANS.contains(c); }

    /** Pour l'onglet créatif : ce que l'univers où l'on est a de plus. */
    public static List<net.minecraft.world.item.Item> objets() { var l = jeu == null ? null : jeu.objets(); return l != null ? l : Declares.objets(); }

    public static void canaux(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.configurationToClient(Annonce.T, Annonce.C, (p, c) -> jeu.annonce(p, c)); r.configurationToClient(Morceau.T, Morceau.C, (p, c) -> jeu.morceau(p, c)); r.configurationToServer(Voeux.T, Voeux.C, Accueil::voeux);
        r.playToClient(Cases.T, Cases.C, (p, c) -> jeu.cases(p)); r.playToClient(Etats.T, Etats.C, (p, c) -> jeu.etats(p)); r.playToClient(ReglesVues.T, ReglesVues.C, (p, c) -> jeu.regles(p, c.connection())); r.playToClient(Decor.T, Decor.C, (p, c) -> jeu.decor(p, c.connection()));
        r.playToServer(Touche.T, Touche.C, (p, c) -> Gestes.touche((net.minecraft.server.level.ServerPlayer) c.player(), p));
    }
    public static void brancher(IEventBus bus, IEventBus jeu) {
        jeu.addListener((ServerStartedEvent e) -> Accueil.preparer(e.getServer())); jeu.addListener((ServerStoppedEvent e) -> { Accueil.vider(); Panorama.vider(); Lointain.vider(); Regles.serveur(Regles.VIDE); });
        Pesees.brancher(jeu); Gestes.brancher(jeu); Declares.brancher(bus); Lointain.brancher(jeu);
    }
    private Etranger() {}
}
