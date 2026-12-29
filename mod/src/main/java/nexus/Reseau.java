package nexus;

import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Les messages entre le jeu et le serveur. Le serveur revérifie tout : distance, prix, stock, crédits. */
public final class Reseau {
    private static final StreamCodec<ByteBuf, String> COURT = ByteBufCodecs.stringUtf8(128);
    private static final StreamCodec<ByteBuf, Map<String, Integer>> PANIER = ByteBufCodecs.map(LinkedHashMap::new, COURT, ByteBufCodecs.VAR_INT, 64);
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String n) { return new CustomPacketPayload.Type<>(Registre.id(n)); }

    public record Route(int x, int z, int secondes, int pieces) {
        static final StreamCodec<ByteBuf, Route> C = StreamCodec.composite(ByteBufCodecs.INT, Route::x, ByteBufCodecs.INT, Route::z, ByteBufCodecs.VAR_INT, Route::secondes, ByteBufCodecs.VAR_INT, Route::pieces, Route::new);
    }
    public record MagasinVu(long solde, long aVendre, List<Route> routes, String mot) implements CustomPacketPayload {
        static final Type<MagasinVu> T = Reseau.type("magasin");
        static final StreamCodec<ByteBuf, MagasinVu> C = StreamCodec.composite(ByteBufCodecs.VAR_LONG, MagasinVu::solde, ByteBufCodecs.VAR_LONG, MagasinVu::aVendre, Route.C.apply(ByteBufCodecs.list(16)), MagasinVu::routes, COURT, MagasinVu::mot, MagasinVu::new);
        @Override public Type<MagasinVu> type() { return T; }
    }
    public record EtalVu(BlockPos pos, ItemStack article, int stock, long prix, String nom, boolean aMoi, long solde, String mot) implements CustomPacketPayload {
        static final Type<EtalVu> T = Reseau.type("etal");
        static final StreamCodec<RegistryFriendlyByteBuf, EtalVu> C = StreamCodec.of((b, v) -> {
            b.writeBlockPos(v.pos); ItemStack.OPTIONAL_STREAM_CODEC.encode(b, v.article); b.writeVarInt(v.stock); b.writeVarLong(v.prix); b.writeUtf(v.nom, 64); b.writeBoolean(v.aMoi); b.writeVarLong(v.solde); b.writeUtf(v.mot, 128);
        }, b -> new EtalVu(b.readBlockPos(), ItemStack.OPTIONAL_STREAM_CODEC.decode(b), b.readVarInt(), b.readVarLong(), b.readUtf(64), b.readBoolean(), b.readVarLong(), b.readUtf(128)));
        @Override public Type<EtalVu> type() { return T; }
    }
    public record Commander(Map<String, Integer> panier, int x, int z) implements CustomPacketPayload {
        static final Type<Commander> T = Reseau.type("commander");
        static final StreamCodec<ByteBuf, Commander> C = StreamCodec.composite(PANIER, Commander::panier, ByteBufCodecs.INT, Commander::x, ByteBufCodecs.INT, Commander::z, Commander::new);
        @Override public Type<Commander> type() { return T; }
    }
    public record Vendre(String id) implements CustomPacketPayload {
        static final Type<Vendre> T = Reseau.type("vendre");
        static final StreamCodec<ByteBuf, Vendre> C = StreamCodec.composite(COURT, Vendre::id, Vendre::new);
        @Override public Type<Vendre> type() { return T; }
    }
    /** achat = nombre voulu au prix vu ; 0 = le propriétaire change le prix. */
    public record Etal(BlockPos pos, int achat, long prix) implements CustomPacketPayload {
        static final Type<Etal> T = Reseau.type("etal_geste");
        static final StreamCodec<ByteBuf, Etal> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Etal::pos, ByteBufCodecs.VAR_INT, Etal::achat, ByteBufCodecs.VAR_LONG, Etal::prix, Etal::new);
        @Override public Type<Etal> type() { return T; }
    }
    /** Poser ce qu'on a en main exactement là où le fantôme était. */
    public record Poser(BlockPos pos, Pose pose) implements CustomPacketPayload {
        static final Type<Poser> T = Reseau.type("poser");
        static final StreamCodec<ByteBuf, Poser> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Poser::pos, Pose.C, Poser::pose, Poser::new);
        @Override public Type<Poser> type() { return T; }
    }
    /** Décrocher un bion d'un coup (clic gauche). */
    public record Retirer(BlockPos pos, Pose pose) implements CustomPacketPayload {
        static final Type<Retirer> T = Reseau.type("retirer");
        static final StreamCodec<ByteBuf, Retirer> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Retirer::pos, Pose.C, Retirer::pose, Retirer::new);
        @Override public Type<Retirer> type() { return T; }
    }
    /** Tourner d'un quart de tour une pièce posée, autour du connecteur qui la tient. */
    /** Monter un connecteur du bion tenu : la pièce `bit` du connecteur n, à mettre ou à enlever (Monture). */
    public record Monter(int n, int bit, boolean met) implements CustomPacketPayload {
        static final Type<Monter> T = Reseau.type("monter");
        static final StreamCodec<ByteBuf, Monter> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Monter::n, ByteBufCodecs.VAR_INT, Monter::bit, ByteBufCodecs.BOOL, Monter::met, Monter::new);
        @Override public Type<Monter> type() { return T; }
    }
    /** tout : il a déjà monté le même ; fer : un fer alimenté est à portée ; mot : pourquoi non. */
    public record MonterVu(boolean tout, boolean fer, String mot) implements CustomPacketPayload {
        static final Type<MonterVu> T = Reseau.type("monter_vu");
        static final StreamCodec<ByteBuf, MonterVu> C = StreamCodec.composite(ByteBufCodecs.BOOL, MonterVu::tout, ByteBufCodecs.BOOL, MonterVu::fer, ByteBufCodecs.stringUtf8(128), MonterVu::mot, MonterVu::new);
        @Override public Type<MonterVu> type() { return T; }
    }
    public record Quart(BlockPos pos, Pose pose, int vise, boolean plus) implements CustomPacketPayload {
        static final Type<Quart> T = Reseau.type("quart");
        static final StreamCodec<ByteBuf, Quart> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Quart::pos, Pose.C, Quart::pose, ByteBufCodecs.VAR_INT, Quart::vise, ByteBufCodecs.BOOL, Quart::plus, Quart::new);
        @Override public Type<Quart> type() { return T; }
    }
    /** Le dessin d'une face en matrice LED, un octet par LED, et si elle doit être allumée. */
    public record Dessiner(BlockPos pos, Pose pose, byte[] dessin, boolean on) implements CustomPacketPayload {
        static final Type<Dessiner> T = Reseau.type("dessiner");
        static final StreamCodec<ByteBuf, Dessiner> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Dessiner::pos, Pose.C, Dessiner::pose, ByteBufCodecs.byteArray(256), Dessiner::dessin, ByteBufCodecs.BOOL, Dessiner::on, Dessiner::new);
        @Override public Type<Dessiner> type() { return T; }
    }
    public record Tourner(int rot) implements CustomPacketPayload {
        static final Type<Tourner> T = Reseau.type("tourner");
        static final StreamCodec<ByteBuf, Tourner> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Tourner::rot, Tourner::new);
        @Override public Type<Tourner> type() { return T; }
    }

    /** Les pièces des univers, sans leur apparence : le jeu demande celles qu'il n'a pas. */
    public record PieceVue(String id, String nom, String etat, String effet, List<Integer> taille, boolean bouton, boolean outil, boolean secteur, Montage montage, String empreinte, /** Au magasin ; 0 : pas à vendre. */ int prix, List<Connecteur> connecteurs, boolean ossature, boolean foyer, /** Une face de cubion : son épaisseur ; 0 : non. */ int ep, int accueil, Projection.Lampe lampe, Affiche.Dalle affiche, int son, int rayon, /** Son rayon au magasin. */ int famille) {
        static final StreamCodec<ByteBuf, PieceVue> C = StreamCodec.of((b, p) -> {
            for (String s : new String[]{p.id, p.nom, p.etat, p.effet, p.empreinte}) ByteBufCodecs.stringUtf8(256).encode(b, s);
            for (int i = 0; i < 3; i++) b.writeShort(p.taille.get(i)); b.writeBoolean(p.bouton); b.writeBoolean(p.outil); b.writeBoolean(p.secteur); p.montage.ecrire(b); ByteBufCodecs.VAR_INT.encode(b, p.prix); Connecteur.ecrire(b, p.connecteurs); b.writeBoolean(p.ossature); b.writeBoolean(p.foyer); b.writeByte(p.ep); b.writeByte(p.accueil); Projection.Lampe.ecrire(b, p.lampe); Affiche.Dalle.ecrire(b, p.affiche); b.writeShort(p.son); b.writeByte(p.rayon); b.writeByte(p.famille);
        }, b -> { var c = ByteBufCodecs.stringUtf8(256); String i = c.decode(b), n = c.decode(b), e = c.decode(b), f = c.decode(b), h = c.decode(b); return new PieceVue(i, n, e, f, List.of(mm(b), mm(b), mm(b)), b.readBoolean(), b.readBoolean(), b.readBoolean(), Montage.lire(b), h, ByteBufCodecs.VAR_INT.decode(b), Connecteur.lire(b), b.readBoolean(), b.readBoolean(), Math.clamp(b.readByte(), 0, 16), b.readByte(), Projection.Lampe.lire(b), Affiche.Dalle.lire(b), Math.clamp(b.readShort(), -1, 128), b.readByte(), b.readByte()); });
        private static int mm(ByteBuf b) { return Math.clamp(b.readShort(), 1, 1024); }
    }
    public record Pieces(List<PieceVue> liste) implements CustomPacketPayload {
        static final Type<Pieces> T = Reseau.type("pieces");
        static final StreamCodec<ByteBuf, Pieces> C = PieceVue.C.apply(ByteBufCodecs.list(4096)).map(Pieces::new, Pieces::liste);
        @Override public Type<Pieces> type() { return T; }
    }
    public record Demander(String empreinte) implements CustomPacketPayload {
        static final Type<Demander> T = Reseau.type("demander");
        static final StreamCodec<ByteBuf, Demander> C = StreamCodec.composite(COURT, Demander::empreinte, Demander::new);
        @Override public Type<Demander> type() { return T; }
    }
    public record Apparence(String empreinte, byte[] boites) implements CustomPacketPayload {
        static final Type<Apparence> T = Reseau.type("apparence");
        static final StreamCodec<ByteBuf, Apparence> C = StreamCodec.composite(COURT, Apparence::empreinte, ByteBufCodecs.byteArray(Univers.APPARENCE_MAX), Apparence::boites, Apparence::new);
        @Override public Type<Apparence> type() { return T; }
    }

    /** Le rendu d'une dimension (Rendus), entier ; vide : elle n'en a plus. */
    public record RenduVu(String cle, byte[] corps) implements CustomPacketPayload {
        static final Type<RenduVu> T = Reseau.type("rendu");
        static final StreamCodec<ByteBuf, RenduVu> C = StreamCodec.composite(COURT, RenduVu::cle, ByteBufCodecs.byteArray(Rendus.CORPS_MAX), RenduVu::corps, RenduVu::new);
        @Override public Type<RenduVu> type() { return T; }
    }
    /** Un autre univers, vu de loin (Horizon). */
    public record Monde(String id, int couleur, boolean ouvert) { static final StreamCodec<ByteBuf, Monde> C = StreamCodec.composite(COURT, Monde::id, ByteBufCodecs.INT, Monde::couleur, ByteBufCodecs.BOOL, Monde::ouvert, Monde::new); }
    public record MondesVus(List<Monde> liste) implements CustomPacketPayload {
        static final Type<MondesVus> T = Reseau.type("mondes");
        static final StreamCodec<ByteBuf, MondesVus> C = Monde.C.apply(ByteBufCodecs.list(Horizon.MAX)).map(MondesVus::new, MondesVus::liste);
        @Override public Type<MondesVus> type() { return T; }
    }
    /** Un bion vient d'être inventé : lui seul, avec son apparence. Il arrive avant qu'on puisse le poser. */
    public record PieceNeuve(PieceVue piece, byte[] boites) implements CustomPacketPayload {
        static final Type<PieceNeuve> T = Reseau.type("piece_neuve");
        static final StreamCodec<ByteBuf, PieceNeuve> C = StreamCodec.composite(PieceVue.C, PieceNeuve::piece, ByteBufCodecs.byteArray(Univers.APPARENCE_MAX), PieceNeuve::boites, PieceNeuve::new);
        @Override public Type<PieceNeuve> type() { return T; }
    }
    /** L'établi : le plan à montrer (vide : rien de neuf), et s'il a un prototype dessus. ouvre : on vient de cliquer dessus. */
    public record EtabliVu(BlockPos pos, Pose pose, byte[] plan, String mot, boolean ouvre, boolean essai) implements CustomPacketPayload {
        static final Type<EtabliVu> T = Reseau.type("etabli");
        static final StreamCodec<ByteBuf, EtabliVu> C = StreamCodec.composite(BlockPos.STREAM_CODEC, EtabliVu::pos, Pose.C, EtabliVu::pose, ByteBufCodecs.byteArray(Plan.OCTETS_MAX), EtabliVu::plan, COURT, EtabliVu::mot, ByteBufCodecs.BOOL, EtabliVu::ouvre, ByteBufCodecs.BOOL, EtabliVu::essai, EtabliVu::new);
        @Override public Type<EtabliVu> type() { return T; }
    }
    /** quoi : voir Etabli.geste. base : l'empreinte du plan d'où l'on est parti. */
    public record EtabliGeste(BlockPos pos, Pose pose, int quoi, int n, byte[] plan, String base) implements CustomPacketPayload {
        static final Type<EtabliGeste> T = Reseau.type("etabli_geste");
        static final StreamCodec<ByteBuf, EtabliGeste> C = StreamCodec.composite(BlockPos.STREAM_CODEC, EtabliGeste::pos, Pose.C, EtabliGeste::pose, ByteBufCodecs.VAR_INT, EtabliGeste::quoi, ByteBufCodecs.VAR_INT, EtabliGeste::n, ByteBufCodecs.byteArray(Plan.OCTETS_MAX), EtabliGeste::plan, COURT, EtabliGeste::base, EtabliGeste::new);
        @Override public Type<EtabliGeste> type() { return T; }
    }

    /** Ce qu'une imprimante sait faire. cle : une pièce, ou « plan:N », la coque du plan de cette case du sac. ticks, mm. */
    public record Imprimable(String cle, String nom, int grammes, int ticks, int mm) {
        static final StreamCodec<ByteBuf, Imprimable> C = StreamCodec.composite(COURT, Imprimable::cle, COURT, Imprimable::nom, ByteBufCodecs.VAR_INT, Imprimable::grammes, ByteBufCodecs.VAR_INT, Imprimable::ticks, ByteBufCodecs.VAR_INT, Imprimable::mm, Imprimable::new);
    }
    /** entite : le cubion qui roule, ou -1. bobines : teinte, grammes, teinte, grammes… duree 0 : au repos. manque : ce qui l'arrête ; mot : la réponse au dernier geste. */
    public record ImprimanteVu(boolean ouvre, int entite, BlockPos pos, Pose tete, List<Imprimable> liste, List<Integer> bobines, String quoi, int fait, int duree, String manque, String mot, int vitesse) implements CustomPacketPayload {
        static final Type<ImprimanteVu> T = Reseau.type("imprimante");
        static final StreamCodec<RegistryFriendlyByteBuf, ImprimanteVu> C = StreamCodec.of((b, v) -> { b.writeBoolean(v.ouvre); b.writeInt(v.entite); b.writeBlockPos(v.pos); Pose.C.encode(b, v.tete); b.writeCollection(v.liste, Imprimable.C::encode); b.writeCollection(v.bobines, (x, i) -> x.writeInt(i)); b.writeUtf(v.quoi, 128); b.writeVarInt(v.fait); b.writeVarInt(v.duree); b.writeUtf(v.manque, 128); b.writeUtf(v.mot, 128); b.writeVarInt(v.vitesse); },
            b -> new ImprimanteVu(b.readBoolean(), b.readInt(), b.readBlockPos(), Pose.C.decode(b), b.readList(Imprimable.C::decode), b.readList(x -> x.readInt()), b.readUtf(128), b.readVarInt(), b.readVarInt(), b.readUtf(128), b.readUtf(128), b.readVarInt()));
        @Override public Type<ImprimanteVu> type() { return T; }
    }
    /** quoi : voir Imprimante.geste. modele : la forme d'un fichier du joueur, sinon null. */
    public record ImprimanteGeste(int entite, BlockPos pos, Pose tete, int quoi, String cle, int bobine, Modele modele, byte[] trace) implements CustomPacketPayload {
        static final Type<ImprimanteGeste> T = Reseau.type("imprimante_geste");
        static final StreamCodec<RegistryFriendlyByteBuf, ImprimanteGeste> C = StreamCodec.of((b, v) -> { b.writeInt(v.entite); b.writeBlockPos(v.pos); Pose.C.encode(b, v.tete); b.writeVarInt(v.quoi); b.writeUtf(v.cle, 128); b.writeVarInt(v.bobine); b.writeBoolean(v.modele != null); if (v.modele != null) { b.writeUtf(v.modele.nom(), 32); for (int k = 0; k < 3; k++) { b.writeVarInt(v.modele.mm()[k]); b.writeVarInt(v.modele.n()[k]); } b.writeByteArray(v.modele.boites()); } b.writeByteArray(v.trace); },
            b -> { int e = b.readInt(); BlockPos p = b.readBlockPos(); Pose t = Pose.C.decode(b); int q = b.readVarInt(); String c = b.readUtf(128); int f = b.readVarInt(); Modele m = null; if (b.readBoolean()) { String n = b.readUtf(32); int[] x = new int[3], y = new int[3]; for (int k = 0; k < 3; k++) { x[k] = b.readVarInt(); y[k] = b.readVarInt(); } m = new Modele(Plan.propre(n, 32), x, y, b.readByteArray(Modele.OCTETS_MAX)); } return new ImprimanteGeste(e, p, t, q, c, f, m, b.readByteArray(Trace.OCTETS_MAX)); });
        @Override public Type<ImprimanteGeste> type() { return T; }
    }

    /** Ce qu'un fer sait faire. cle : « pour:ID », « plan:N » (le plan de cette case du sac), ou « sac:N » : l'objet de cette case, à dessouder. composants : séparés par des virgules. */
    public record Brasable(String cle, String nom, String composants, int points) {
        static final StreamCodec<ByteBuf, Brasable> C = StreamCodec.composite(ByteBufCodecs.stringUtf8(160), Brasable::cle, COURT, Brasable::nom, ByteBufCodecs.stringUtf8(512), Brasable::composants, ByteBufCodecs.VAR_INT, Brasable::points, Brasable::new);
        public boolean dessoude() { return cle.startsWith("sac:"); }
    }
    /** L'ouvrage lui-même est dans le réglage du fer, déjà chez le joueur. etain en dixièmes de gramme. */
    public record BrasageVu(boolean ouvre, BlockPos pos, Pose fer, List<Brasable> liste, int etain, String manque, String mot) implements CustomPacketPayload {
        static final Type<BrasageVu> T = Reseau.type("brasage");
        static final StreamCodec<RegistryFriendlyByteBuf, BrasageVu> C = StreamCodec.of((b, v) -> { b.writeBoolean(v.ouvre); b.writeBlockPos(v.pos); Pose.C.encode(b, v.fer); b.writeCollection(v.liste, Brasable.C::encode); b.writeVarInt(v.etain); b.writeUtf(v.manque, 128); b.writeUtf(v.mot, 128); },
            b -> new BrasageVu(b.readBoolean(), b.readBlockPos(), Pose.C.decode(b), b.readList(Brasable.C::decode), b.readVarInt(), b.readUtf(128), b.readUtf(128)));
        @Override public Type<BrasageVu> type() { return T; }
    }
    /** quoi : voir Brasage.geste. */
    public record BrasageGeste(BlockPos pos, Pose fer, int quoi, String cle, int n) implements CustomPacketPayload {
        static final Type<BrasageGeste> T = Reseau.type("brasage_geste");
        static final StreamCodec<ByteBuf, BrasageGeste> C = StreamCodec.composite(BlockPos.STREAM_CODEC, BrasageGeste::pos, Pose.C, BrasageGeste::fer, ByteBufCodecs.VAR_INT, BrasageGeste::quoi, ByteBufCodecs.stringUtf8(160), BrasageGeste::cle, ByteBufCodecs.VAR_INT, BrasageGeste::n, BrasageGeste::new);
        @Override public Type<BrasageGeste> type() { return T; }
    }
    /** Refaire ce circuit libre : tout se repose sur le tapis, pris dans le sac (Paillasse.refaire). */
    public record OuvrageGeste(BlockPos pos, Pose fer, byte[] ouvrage) implements CustomPacketPayload {
        static final Type<OuvrageGeste> T = Reseau.type("ouvrage_geste");
        static final StreamCodec<ByteBuf, OuvrageGeste> C = StreamCodec.composite(BlockPos.STREAM_CODEC, OuvrageGeste::pos, Pose.C, OuvrageGeste::fer, ByteBufCodecs.byteArray(Ouvrage.OCTETS_MAX), OuvrageGeste::ouvrage, OuvrageGeste::new);
        @Override public Type<OuvrageGeste> type() { return T; }
    }

    /** Un endroit de la liste de la tablette. `univers` vide = ce serveur ; `univers2` = son nom à lire. `poids` : Poids. */
    public record Lieu(String univers, String dimension, String nom, String univers2, boolean ok, int poids) {
        static final StreamCodec<ByteBuf, Lieu> C = StreamCodec.composite(COURT, Lieu::univers, COURT, Lieu::dimension, COURT, Lieu::nom, COURT, Lieu::univers2, ByteBufCodecs.BOOL, Lieu::ok, ByteBufCodecs.VAR_INT, Lieu::poids, Lieu::new);
    }
    public record Lieux(String sorte, List<Lieu> liste, String mot) implements CustomPacketPayload {
        static final Type<Lieux> T = Reseau.type("lieux");
        static final StreamCodec<ByteBuf, Lieux> C = StreamCodec.composite(COURT, Lieux::sorte, Lieu.C.apply(ByteBufCodecs.list(512)), Lieux::liste, COURT, Lieux::mot, Lieux::new);
        @Override public Type<Lieux> type() { return T; }
    }
    public record Ouvrir(Adresse vers) implements CustomPacketPayload {
        static final Type<Ouvrir> T = Reseau.type("ouvrir");
        static final StreamCodec<RegistryFriendlyByteBuf, Ouvrir> C = StreamCodec.of((b, o) -> o.vers.ecrire(b), b -> new Ouvrir(Adresse.lire(b)));
        @Override public Type<Ouvrir> type() { return T; }
    }

    /** Ce qu'il y a de l'autre côté d'une porte ouverte : gardé, au cas où on la passe. */
    public record Preparer(String empreinte, byte[] boites) implements CustomPacketPayload {
        static final Type<Preparer> T = Reseau.type("preparer");
        static final StreamCodec<ByteBuf, Preparer> C = StreamCodec.composite(COURT, Preparer::empreinte, ByteBufCodecs.byteArray(Univers.APPARENCE_MAX), Preparer::boites, Preparer::new);
        @Override public Type<Preparer> type() { return T; }
    }
    /** Dans les mains : monter la pièce de cette case du sac, du côté montré ; ou démonter la n-ième pièce. */
    public record Mains(int quoi, int cote, boolean monter) implements CustomPacketPayload {
        static final Type<Mains> T = Reseau.type("mains");
        static final StreamCodec<ByteBuf, Mains> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Mains::quoi, ByteBufCodecs.VAR_INT, Mains::cote, ByteBufCodecs.BOOL, Mains::monter, Mains::new);
        @Override public Type<Mains> type() { return T; }
    }

    /** Un robot qu'on pilote : ce qui l'empêche de bouger, ou "" ; sa charge en %, ou -1 sans batterie. */
    public record RobotVu(boolean ouvre, String mot, int charge, /** 0 il n'a pas d'outil, 1 arrêtés, 2 en marche. */ int outils, /** Dans l'espace : ce qu'il lui reste de gaz, sur 100 ; -1 : il roule. */ int gaz) implements CustomPacketPayload {
        static final Type<RobotVu> T = Reseau.type("robot");
        static final StreamCodec<ByteBuf, RobotVu> C = StreamCodec.composite(ByteBufCodecs.BOOL, RobotVu::ouvre, ByteBufCodecs.stringUtf8(128), RobotVu::mot, ByteBufCodecs.VAR_INT, RobotVu::charge, ByteBufCodecs.VAR_INT, RobotVu::outils, ByteBufCodecs.VAR_INT, RobotVu::gaz, RobotVu::new);
        @Override public Type<RobotVu> type() { return T; }
    }
    /** Ce que tiennent ses touches, redit tant qu'elles sont tenues. fin : il pose la manette. */
    /** Une partie de baby-foot, un tour : où en sont la balle, les barres des deux camps et leur angle. ouvre : le camp de celui qui commence à jouer, ou -1. */
    public record BabyVu(BlockPos pos, int ouvre, int phase, float u, float v, float rouge, float bleu, float angleR, float angleB) implements CustomPacketPayload {
        static final Type<BabyVu> T = Reseau.type("baby");
        static final StreamCodec<ByteBuf, BabyVu> C = StreamCodec.of((b, x) -> { b.writeLong(x.pos.asLong()); b.writeByte(x.ouvre); b.writeByte(x.phase); for (float f : new float[]{x.u, x.v, x.rouge, x.bleu, x.angleR, x.angleB}) b.writeFloat(f); }, b -> new BabyVu(BlockPos.of(b.readLong()), b.readByte(), b.readByte(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat()));
        @Override public Type<BabyVu> type() { return T; }
    }
    public record BabyGeste(BlockPos pos, float glisse, boolean tir, boolean fin) implements CustomPacketPayload {
        static final Type<BabyGeste> T = Reseau.type("baby_geste");
        static final StreamCodec<ByteBuf, BabyGeste> C = StreamCodec.of((b, x) -> { b.writeLong(x.pos.asLong()); b.writeFloat(x.glisse); b.writeBoolean(x.tir); b.writeBoolean(x.fin); }, b -> new BabyGeste(BlockPos.of(b.readLong()), b.readFloat(), b.readBoolean(), b.readBoolean()));
        @Override public Type<BabyGeste> type() { return T; }
    }
    public record RobotOrdre(int marche, int tourne, int monte, /** Ses outils font l'inverse. */ boolean outils, boolean fin) implements CustomPacketPayload {
        static final Type<RobotOrdre> T = Reseau.type("robot_ordre");
        static final StreamCodec<ByteBuf, RobotOrdre> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, RobotOrdre::marche, ByteBufCodecs.VAR_INT, RobotOrdre::tourne, ByteBufCodecs.VAR_INT, RobotOrdre::monte, ByteBufCodecs.BOOL, RobotOrdre::outils, ByteBufCodecs.BOOL, RobotOrdre::fin, RobotOrdre::new);
        @Override public Type<RobotOrdre> type() { return T; }
    }

    /** La télécommande d'un cubion sur tuyau : a avance, r recule, s stop, g et d tournent, m monter dessus. Les lettres du vrai programme. */
    public record Telecommande(int entite, char quoi) implements CustomPacketPayload {
        static final Type<Telecommande> T = Reseau.type("telecommande");
        static final StreamCodec<ByteBuf, Telecommande> C = StreamCodec.of((b, t) -> { b.writeInt(t.entite); b.writeChar(t.quoi); }, b -> new Telecommande(b.readInt(), b.readChar()));
        @Override public Type<Telecommande> type() { return T; }
    }

    /** L'état d'un réseau électrique, vu depuis une de ses machines. etat : 0 = courant, 1 = disjoncté, 2 = rien ne produit, 3 = son interrupteur est ouvert. */
    public record CourantVu(BlockPos pos, /** Le bion, dans son bloc (Borne). */ int n, int genre, int produit, int demande, int capacite, int etat, int machines, int piles, int pilesMax, int charge, boolean coupe, int energie, int flux, long t, List<Courant.Point> histoire) implements CustomPacketPayload {
        static final Type<CourantVu> T = Reseau.type("courant");
        static final StreamCodec<RegistryFriendlyByteBuf, CourantVu> C = StreamCodec.of((b, v) -> {
            b.writeBlockPos(v.pos); for (int i : new int[]{v.n, v.genre, v.produit, v.demande, v.capacite, v.etat, v.machines, v.piles, v.pilesMax, v.charge}) b.writeInt(i);
            b.writeBoolean(v.coupe); b.writeInt(v.energie); b.writeInt(v.flux); b.writeLong(v.t); b.writeCollection(v.histoire, (x, p) -> { x.writeLong(p.t()); x.writeInt(p.produit()); x.writeInt(p.demande()); x.writeInt(p.capacite()); });
        }, b -> new CourantVu(b.readBlockPos(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readBoolean(), b.readInt(), b.readInt(), b.readLong(), b.readList(x -> new Courant.Point(x.readLong(), x.readInt(), x.readInt(), x.readInt()))));
        @Override public Type<CourantVu> type() { return T; }
    }
    /** quoi : 0 = relire, 1 = réarmer le disjoncteur, 2 = allumer ou éteindre cette machine. */
    public record CourantGeste(BlockPos pos, int n, int quoi) implements CustomPacketPayload {
        static final Type<CourantGeste> T = Reseau.type("courant_geste");
        static final StreamCodec<ByteBuf, CourantGeste> C = StreamCodec.composite(BlockPos.STREAM_CODEC, CourantGeste::pos, ByteBufCodecs.VAR_INT, CourantGeste::n, ByteBufCodecs.VAR_INT, CourantGeste::quoi, CourantGeste::new);
        @Override public Type<CourantGeste> type() { return T; }
    }
    /** Un portail. libre = watts encore disponibles sur le réseau ; crans = les blocs du cadre ; tientIci, tientLoin = secondes avant de manquer de courant (-1 : on n'en voit pas la fin) ; ouvert, le premier dit ce qu'il reste. */
    public record PortailVu(BlockPos pos, int energie, int reserve, int prend, int libre, int ici, int ailleurs, int crans, int tientIci, int tientLoin, boolean ouvert, boolean faible, /** 0 : rien de choisi, 1 : il se charge, 2 : il attend l'autre côté, 3 : ouvert. */ int etat, /** Là où il va, ou la dernière fois ; univers « ? » : nulle part. */ Adresse choisi, String vers, String mot, List<Lieu> liste) implements CustomPacketPayload {
        static final Type<PortailVu> T = Reseau.type("portail");
        static final StreamCodec<RegistryFriendlyByteBuf, PortailVu> C = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); for (int i : new int[]{v.energie, v.reserve, v.prend, v.libre, v.ici, v.ailleurs, v.crans, v.tientIci, v.tientLoin}) b.writeInt(i); b.writeBoolean(v.ouvert); b.writeBoolean(v.faible); b.writeVarInt(v.etat); v.choisi.ecrire(b); b.writeUtf(v.vers, 128); b.writeUtf(v.mot, 128); b.writeCollection(v.liste, (x, y) -> Lieu.C.encode(x, y)); },
            b -> new PortailVu(b.readBlockPos(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readBoolean(), b.readBoolean(), b.readVarInt(), Adresse.lire(b), b.readUtf(128), b.readUtf(128), b.readList(x -> Lieu.C.decode(x))));
        @Override public Type<PortailVu> type() { return T; }
    }
    /** quoi : 0 = relire, 1 = ouvrir, 2 = fermer. */
    public record PortailGeste(BlockPos pos, int quoi, Adresse vers) implements CustomPacketPayload {
        static final Type<PortailGeste> T = Reseau.type("portail_geste");
        static final StreamCodec<RegistryFriendlyByteBuf, PortailGeste> C = StreamCodec.of((b, g) -> { b.writeBlockPos(g.pos); b.writeVarInt(g.quoi); g.vers.ecrire(b); }, b -> new PortailGeste(b.readBlockPos(), b.readVarInt(), Adresse.lire(b)));
        @Override public Type<PortailGeste> type() { return T; }
    }
    static void ouvrirCourant(ServerPlayer j, Courant.Noeud n) { if (n == null) return; Courant c = Courant.de(j.serverLevel()); c.ciel(n); PacketDistributor.sendToPlayer(j, c.vue(j.serverLevel(), n)); }
    private static void courant(ServerPlayer j, CourantGeste g) {
        if (!j.level().isLoaded(g.pos) || !j.canInteractWithBlock(g.pos, 2)) return; Courant c = Courant.de(j.serverLevel()); var n = c.noeud(new Borne(g.pos, g.n)); if (n == null) return;
        if (g.quoi == 1) c.rearmer(n); if (g.quoi == 2 && (n.genre == Courant.Genre.GENERATEUR || n.genre == Courant.Genre.INTERRUPTEUR)) c.basculer(n, !n.coupe);
        ouvrirCourant(j, n);
    }

    /** Le jeu quitte ce monde et entre là : « adresse:port », ou « lien:CLÉ » de machine à machine. */
    /** Son billet, signé, à présenter là-bas. x, y, z : là où il était en traversant ; il y sera au même endroit, plus ce qu'il a marché depuis. */
    public record Partir(String adresse, double x, double y, double z, byte[] billet) implements CustomPacketPayload {
        static final Type<Partir> T = Reseau.type("partir");
        static final StreamCodec<ByteBuf, Partir> C = StreamCodec.composite(COURT, Partir::adresse, ByteBufCodecs.DOUBLE, Partir::x, ByteBufCodecs.DOUBLE, Partir::y, ByteBufCodecs.DOUBLE, Partir::z, ByteBufCodecs.byteArray(Passager.BILLET), Partir::billet, Partir::new);
        @Override public Type<Partir> type() { return T; }
    }
    /** L'univers qui vient de prendre son ancien sac : son jeu le note, plus personne d'autre ne le prendra (Anciens). */
    public record Pris(String cle) implements CustomPacketPayload {
        static final Type<Pris> T = Reseau.type("pris"); static final StreamCodec<ByteBuf, Pris> C = COURT.map(Pris::new, Pris::cle);
        @Override public Type<Pris> type() { return T; }
    }
    /** Un univers qui n'est pas un Minecraft (Scenes, Preparation, client/Ailleurs). Viser : charge-le ; Avance : où j'en suis, sur 100 ; Seuils : je passe la porte, ou j'en reviens ; Absents : qui est ailleurs. */
    public record Viser(String entree) implements CustomPacketPayload { static final Type<Viser> T = Reseau.type("viser"); static final StreamCodec<ByteBuf, Viser> C = StreamCodec.composite(COURT, Viser::entree, Viser::new); @Override public Type<Viser> type() { return T; } }
    public record Avance(String entree, int pour) implements CustomPacketPayload { static final Type<Avance> T = Reseau.type("avance"); static final StreamCodec<ByteBuf, Avance> C = StreamCodec.composite(COURT, Avance::entree, ByteBufCodecs.VAR_INT, Avance::pour, Avance::new); @Override public Type<Avance> type() { return T; } }
    public record Seuils(int porte, boolean dedans) implements CustomPacketPayload { static final Type<Seuils> T = Reseau.type("seuils"); static final StreamCodec<ByteBuf, Seuils> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Seuils::porte, ByteBufCodecs.BOOL, Seuils::dedans, Seuils::new); @Override public Type<Seuils> type() { return T; } }
    /** Un couloir (Couloirs). Traversee : son numéro, à qui l'univers doit signer, et par où l'on ressort ; Issue : ce que l'univers en dit, porté par le joueur ; Rive : son corps est à ce bout-là. */
    public record Traversee(String numero, String de, String cle, String porte, boolean oblige) implements CustomPacketPayload { static final Type<Traversee> T = Reseau.type("traversee"); static final StreamCodec<ByteBuf, Traversee> C = StreamCodec.composite(COURT, Traversee::numero, COURT, Traversee::de, COURT, Traversee::cle, COURT, Traversee::porte, ByteBufCodecs.BOOL, Traversee::oblige, Traversee::new); @Override public Type<Traversee> type() { return T; } }
    public record Issue(String quoi, String heure, String sceau) implements CustomPacketPayload { static final Type<Issue> T = Reseau.type("issue"); static final StreamCodec<ByteBuf, Issue> C = StreamCodec.composite(COURT, Issue::quoi, COURT, Issue::heure, COURT, Issue::sceau, Issue::new); @Override public Type<Issue> type() { return T; } }
    public record Rive(boolean loin, String monde, double x, double y, double z, float yaw, int w, int h, double cx, double cy, double cz) implements CustomPacketPayload { static final Type<Rive> T = Reseau.type("rive"); static final StreamCodec<ByteBuf, Rive> C = StreamCodec.of((b, r) -> { b.writeBoolean(r.loin); COURT.encode(b, r.monde); for (double v : new double[]{r.x, r.y, r.z, r.cx, r.cy, r.cz}) b.writeDouble(v); b.writeFloat(r.yaw); b.writeByte(r.w); b.writeByte(r.h); }, b -> { boolean l = b.readBoolean(); String m = COURT.decode(b); double x = b.readDouble(), y = b.readDouble(), z = b.readDouble(), cx = b.readDouble(), cy = b.readDouble(), cz = b.readDouble(); return new Rive(l, m, x, y, z, b.readFloat(), b.readByte(), b.readByte(), cx, cy, cz); }); @Override public Type<Rive> type() { return T; } }
    /** Une faille (Failles). Fendre : ce que le joueur demande (liste, ouvrir, prete, passe, fermer) ; Fendue : oui, et où se relier si c'est une scène vue d'une autre ; ou non, et pourquoi. */
    public record Fendre(String quoi, Adresse vers, String forme) implements CustomPacketPayload { public static final Type<Fendre> T = Reseau.type("fendre"); static final StreamCodec<RegistryFriendlyByteBuf, Fendre> C = StreamCodec.of((b, f) -> { b.writeUtf(f.quoi, 16); f.vers.ecrire(b); b.writeUtf(f.forme, 64); }, b -> new Fendre(b.readUtf(16), Adresse.lire(b), b.readUtf(64))); @Override public Type<Fendre> type() { return T; } }
    public record Fendue(boolean oui, String mot, String entree) implements CustomPacketPayload { static final Type<Fendue> T = Reseau.type("fendue"); static final StreamCodec<ByteBuf, Fendue> C = StreamCodec.composite(ByteBufCodecs.BOOL, Fendue::oui, COURT, Fendue::mot, COURT, Fendue::entree, Fendue::new); @Override public Type<Fendue> type() { return T; } }
    public record Absents(List<UUID> liste) implements CustomPacketPayload { static final Type<Absents> T = Reseau.type("absents"); static final StreamCodec<ByteBuf, Absents> C = net.minecraft.core.UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(256)).map(Absents::new, Absents::liste); @Override public Type<Absents> type() { return T; } }
    /** Le bagage (Bagage, client/Bagages). Valise : lui-même, dans les deux sens ; Jeton : le nombre tiré par la scène où j'entre (porte -1 : montre-moi seulement) ; Douane : ce que l'univers de cette porte pourra lire. */
    public record Valise(byte[] b) implements CustomPacketPayload { public static final Type<Valise> T = Reseau.type("valise"); static final StreamCodec<ByteBuf, Valise> C = ByteBufCodecs.byteArray(Bagage.MAX + 64).map(Valise::new, Valise::b); @Override public Type<Valise> type() { return T; } }
    public record Jeton(int porte, String jeton) implements CustomPacketPayload { public static final Type<Jeton> T = Reseau.type("jeton"); static final StreamCodec<ByteBuf, Jeton> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Jeton::porte, COURT, Jeton::jeton, Jeton::new); @Override public Type<Jeton> type() { return T; } }
    public record Douane(String nom, String sujets, boolean commun) implements CustomPacketPayload { static final Type<Douane> T = Reseau.type("douane"); static final StreamCodec<ByteBuf, Douane> C = StreamCodec.composite(COURT, Douane::nom, ByteBufCodecs.stringUtf8(2048), Douane::sujets, ByteBufCodecs.BOOL, Douane::commun, Douane::new); @Override public Type<Douane> type() { return T; } }
    /** Les morceaux qui jouent dans l'univers que montre un décor (Bruits, client/Sons) : redit chaque seconde. depuis : combien de tours ils jouent déjà. */
    public record AirVu(String id, double x, double y, double z, int portee, float force, int depuis) { static final StreamCodec<ByteBuf, AirVu> C = StreamCodec.of((b, a) -> { COURT.encode(b, a.id); b.writeDouble(a.x); b.writeDouble(a.y); b.writeDouble(a.z); b.writeByte(a.portee); b.writeFloat(a.force); b.writeInt(a.depuis); }, b -> new AirVu(COURT.decode(b), b.readDouble(), b.readDouble(), b.readDouble(), b.readUnsignedByte(), b.readFloat(), b.readInt())); }
    public record Airs(String monde, int place, List<AirVu> liste) implements CustomPacketPayload { static final Type<Airs> T = Reseau.type("airs"); static final StreamCodec<ByteBuf, Airs> C = StreamCodec.composite(COURT, Airs::monde, ByteBufCodecs.VAR_INT, Airs::place, AirVu.C.apply(ByteBufCodecs.list(8)), Airs::liste, Airs::new); @Override public Type<Airs> type() { return T; } }
    /** Une porte vers cette adresse est tout près : son jeu s'y connecte d'avance. Redit tant qu'il est près. */
    public record Approche(String adresse) implements CustomPacketPayload {
        static final Type<Approche> T = Reseau.type("approche");
        static final StreamCodec<ByteBuf, Approche> C = StreamCodec.composite(COURT, Approche::adresse, Approche::new);
        @Override public Type<Approche> type() { return T; }
    }
    /** Son jeu n'a pas pu entrer là-bas : il reste ici. */
    public record Rate() implements CustomPacketPayload {
        static final Type<Rate> T = Reseau.type("rate"); static final StreamCodec<ByteBuf, Rate> C = StreamCodec.unit(new Rate());
        @Override public Type<Rate> type() { return T; }
    }
    /** Dernière étape avant d'entrer dans un serveur : tout est prêt, on attend que son jeu dise d'y aller. */
    public record Attente() implements CustomPacketPayload {
        static final Type<Attente> T = Reseau.type("attente"); static final StreamCodec<ByteBuf, Attente> C = StreamCodec.unit(new Attente());
        @Override public Type<Attente> type() { return T; }
    }
    /** Il entre : le billet de la porte d'où il vient (vide : par le menu), et son ancien sac tant qu'aucun univers ne l'a pris (Anciens). */
    public record Franchir(byte[] billet, byte[] ancien) implements CustomPacketPayload {
        static final Type<Franchir> T = Reseau.type("franchir"); static final StreamCodec<ByteBuf, Franchir> C = StreamCodec.composite(ByteBufCodecs.byteArray(Passager.BILLET), Franchir::billet, ByteBufCodecs.byteArray(Sac.MAX), Franchir::ancien, Franchir::new);
        @Override public Type<Franchir> type() { return T; }
    }
    private record Porche() implements net.neoforged.neoforge.network.configuration.ICustomConfigurationTask {
        static final Type T = new Type(Registre.id("porche"));
        @Override public void run(java.util.function.Consumer<CustomPacketPayload> dire) { dire.accept(new Attente()); }
        @Override public Type type() { return T; }
    }
    static void porche(net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent e) { if (e.getListener().hasChannel(Attente.T)) e.register(new Porche()); }

    /** Ce qui vient d'être envoyé se défait sous les yeux : une entité (son numéro), ou un bloc (-1, où, son état). */
    public record Dissoudre(int entite, BlockPos pos, int bloc) implements CustomPacketPayload {
        static final Type<Dissoudre> T = Reseau.type("dissoudre");
        static final StreamCodec<ByteBuf, Dissoudre> C = StreamCodec.composite(ByteBufCodecs.INT, Dissoudre::entite, BlockPos.STREAM_CODEC, Dissoudre::pos, ByteBufCodecs.VAR_INT, Dissoudre::bloc, Dissoudre::new);
        @Override public Type<Dissoudre> type() { return T; }
    }
    /** La bulle d'une remise à l'origine. etat : 0 plus rien, 1 calcul, 2 prêt, 3 compte à rebours, 4 l'onde. blocs : x + 64, y + 64, z + 64 sur 7 bits, puis 1 = il part, 0 = il revient. */
    public record Bulle(BlockPos centre, int rayon, int etat, int reste, int[] blocs) implements CustomPacketPayload {
        static final Type<Bulle> T = Reseau.type("bulle");
        static final StreamCodec<RegistryFriendlyByteBuf, Bulle> C = StreamCodec.of((b, v) -> { b.writeBlockPos(v.centre); b.writeVarInt(v.rayon); b.writeVarInt(v.etat); b.writeVarInt(v.reste); b.writeVarIntArray(v.blocs); }, b -> new Bulle(b.readBlockPos(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarIntArray(Remise.MONTRES)));
        @Override public Type<Bulle> type() { return T; }
    }
    public record RemiseVu(BlockPos pos, int rayon, int max, int etat, int pct, int partent, int reviennent, int coffres, int reste, int secondes, String ou, String mot) implements CustomPacketPayload {
        static final Type<RemiseVu> T = Reseau.type("remise");
        static final StreamCodec<RegistryFriendlyByteBuf, RemiseVu> C = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); for (int i : new int[]{v.rayon, v.max, v.etat, v.pct, v.partent, v.reviennent, v.coffres, v.reste, v.secondes}) b.writeVarInt(i); b.writeUtf(v.ou, 128); b.writeUtf(v.mot, 128); },
            b -> new RemiseVu(b.readBlockPos(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readUtf(128), b.readUtf(128)));
        @Override public Type<RemiseVu> type() { return T; }
    }
    /** quoi : 0 relire, 1 changer le rayon, 2 lancer, 3 annuler. */
    public record RemiseGeste(BlockPos pos, int quoi, int rayon) implements CustomPacketPayload {
        static final Type<RemiseGeste> T = Reseau.type("remise_geste");
        static final StreamCodec<ByteBuf, RemiseGeste> C = StreamCodec.composite(BlockPos.STREAM_CODEC, RemiseGeste::pos, ByteBufCodecs.VAR_INT, RemiseGeste::quoi, ByteBufCodecs.VAR_INT, RemiseGeste::rayon, RemiseGeste::new);
        @Override public Type<RemiseGeste> type() { return T; }
    }

    /** Une vraie info. age en secondes, -1 = pas encore arrivée ; chiffre : on peut la comparer. */
    public record DonneeVue(String id, String nom, String texte, double nombre, boolean chiffre, int age) {
        static final StreamCodec<ByteBuf, DonneeVue> C = StreamCodec.composite(COURT, DonneeVue::id, COURT, DonneeVue::nom, COURT, DonneeVue::texte, ByteBufCodecs.DOUBLE, DonneeVue::nombre, ByteBufCodecs.BOOL, DonneeVue::chiffre, ByteBufCodecs.INT, DonneeVue::age, DonneeVue::new);
    }
    public record TextoVu(long n, String de, String texte, int age, boolean aMoi) {
        static final StreamCodec<ByteBuf, TextoVu> C = StreamCodec.composite(ByteBufCodecs.VAR_LONG, TextoVu::n, COURT, TextoVu::de, ByteBufCodecs.stringUtf8(256), TextoVu::texte, ByteBufCodecs.VAR_INT, TextoVu::age, ByteBufCodecs.BOOL, TextoVu::aMoi, TextoVu::new);
    }
    public record AppareilVu(net.minecraft.core.GlobalPos ou, String monde, boolean on) {
        static final StreamCodec<ByteBuf, AppareilVu> C = StreamCodec.composite(net.minecraft.core.GlobalPos.STREAM_CODEC, AppareilVu::ou, COURT, AppareilVu::monde, ByteBufCodecs.BOOL, AppareilVu::on, AppareilVu::new);
    }
    /** Ce que capte un téléphone. tout : avec les infos, les messages et les appareils. */
    public record NetVu(boolean tout, int barres, boolean internet, boolean partout, String univers, String pageNom, String page, List<DonneeVue> donnees, List<TextoVu> textos, List<AppareilVu> appareils) implements CustomPacketPayload {
        static final Type<NetVu> T = Reseau.type("net");
        static final StreamCodec<RegistryFriendlyByteBuf, NetVu> C = StreamCodec.of((b, v) -> { b.writeBoolean(v.tout); b.writeByte(v.barres); b.writeBoolean(v.internet); b.writeBoolean(v.partout); b.writeUtf(v.univers, 128); b.writeUtf(v.pageNom, 64); b.writeUtf(v.page, 256); b.writeCollection(v.donnees, DonneeVue.C::encode); b.writeCollection(v.textos, TextoVu.C::encode); b.writeCollection(v.appareils, AppareilVu.C::encode); },
            b -> new NetVu(b.readBoolean(), b.readByte(), b.readBoolean(), b.readBoolean(), b.readUtf(128), b.readUtf(64), b.readUtf(256), b.readList(DonneeVue.C::decode), b.readList(TextoVu.C::decode), b.readList(AppareilVu.C::decode)));
        @Override public Type<NetVu> type() { return T; }
    }
    /** quoi : 0 = les barres, 1 = tout, 2 = écrire un message, 3 = allumer ou éteindre un appareil. */
    public record NetGeste(int quoi, String texte, net.minecraft.core.GlobalPos ou) implements CustomPacketPayload {
        static final Type<NetGeste> T = Reseau.type("net_geste");
        static final StreamCodec<ByteBuf, NetGeste> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, NetGeste::quoi, ByteBufCodecs.stringUtf8(256), NetGeste::texte, net.minecraft.core.GlobalPos.STREAM_CODEC, NetGeste::ou, NetGeste::new);
        @Override public Type<NetGeste> type() { return T; }
    }
    /** etat : 0 = marche, 1 = pas de bion secteur, 2 = pas de courant. hauteur en dixièmes de mètre. */
    public record AntenneVu(BlockPos pos, boolean passerelle, int etat, int watts, int portee, int hauteur, int besoin, boolean ciel, int reliees, boolean internet) implements CustomPacketPayload {
        static final Type<AntenneVu> T = Reseau.type("antenne");
        static final StreamCodec<RegistryFriendlyByteBuf, AntenneVu> C = StreamCodec.of((b, v) -> { b.writeBlockPos(v.pos); b.writeBoolean(v.passerelle); for (int i : new int[]{v.etat, v.watts, v.portee, v.hauteur, v.besoin}) b.writeVarInt(i); b.writeBoolean(v.ciel); b.writeVarInt(v.reliees); b.writeBoolean(v.internet); },
            b -> new AntenneVu(b.readBlockPos(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readBoolean()));
        @Override public Type<AntenneVu> type() { return T; }
    }
    /** ouvre : il vient de cliquer dessus ; sinon c'est une mise à jour, qui ne rouvre pas un écran fermé. */
    public record InfoVu(boolean ouvre, BlockPos pos, Pose pose, List<DonneeVue> donnees, String choix, int sens, double seuil, int barres, boolean internet, boolean vrai) implements CustomPacketPayload {
        static final Type<InfoVu> T = Reseau.type("info");
        static final StreamCodec<RegistryFriendlyByteBuf, InfoVu> C = StreamCodec.of((b, v) -> { b.writeBoolean(v.ouvre); b.writeBlockPos(v.pos); Pose.C.encode(b, v.pose); b.writeCollection(v.donnees, DonneeVue.C::encode); b.writeUtf(v.choix, 128); b.writeVarInt(v.sens); b.writeDouble(v.seuil); b.writeByte(v.barres); b.writeBoolean(v.internet); b.writeBoolean(v.vrai); },
            b -> new InfoVu(b.readBoolean(), b.readBlockPos(), Pose.C.decode(b), b.readList(DonneeVue.C::decode), b.readUtf(128), b.readVarInt(), b.readDouble(), b.readByte(), b.readBoolean(), b.readBoolean()));
        @Override public Type<InfoVu> type() { return T; }
    }
    /** sens -1 = seulement relire. */
    public record InfoRegle(BlockPos pos, Pose pose, String donnee, int sens, double seuil) implements CustomPacketPayload {
        static final Type<InfoRegle> T = Reseau.type("info_regle");
        static final StreamCodec<ByteBuf, InfoRegle> C = StreamCodec.composite(BlockPos.STREAM_CODEC, InfoRegle::pos, Pose.C, InfoRegle::pose, COURT, InfoRegle::donnee, ByteBufCodecs.INT, InfoRegle::sens, ByteBufCodecs.DOUBLE, InfoRegle::seuil, InfoRegle::new);
        @Override public Type<InfoRegle> type() { return T; }
    }

    /** Un capteur : ce qu'il sait mesurer, ce qu'il lit, son seuil et de tant à tant. */
    public record CapteurVu(boolean ouvre, BlockPos pos, Pose pose, List<String> quois, int quoi, String texte, int v, int seuil, int min, int max, boolean dessus, boolean vrai) implements CustomPacketPayload {
        static final Type<CapteurVu> T = Reseau.type("capteur");
        static final StreamCodec<RegistryFriendlyByteBuf, CapteurVu> C = StreamCodec.of((b, v) -> { b.writeBoolean(v.ouvre); b.writeBlockPos(v.pos); Pose.C.encode(b, v.pose); b.writeCollection(v.quois, (x, s) -> x.writeUtf(s, 64)); b.writeVarInt(v.quoi); b.writeUtf(v.texte, 64); b.writeInt(v.v); b.writeInt(v.seuil); b.writeInt(v.min); b.writeInt(v.max); b.writeBoolean(v.dessus); b.writeBoolean(v.vrai); },
            b -> new CapteurVu(b.readBoolean(), b.readBlockPos(), Pose.C.decode(b), b.readList(x -> x.readUtf(64)), b.readVarInt(), b.readUtf(64), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readBoolean(), b.readBoolean()));
        @Override public Type<CapteurVu> type() { return T; }
    }
    /** quoi -1 = seulement relire. */
    public record CapteurGeste(BlockPos pos, Pose pose, int quoi, int seuil, boolean dessus) implements CustomPacketPayload {
        static final Type<CapteurGeste> T = Reseau.type("capteur_geste");
        static final StreamCodec<ByteBuf, CapteurGeste> C = StreamCodec.composite(BlockPos.STREAM_CODEC, CapteurGeste::pos, Pose.C, CapteurGeste::pose, ByteBufCodecs.INT, CapteurGeste::quoi, ByteBufCodecs.INT, CapteurGeste::seuil, ByteBufCodecs.BOOL, CapteurGeste::dessus, CapteurGeste::new);
        @Override public Type<CapteurGeste> type() { return T; }
    }
    /** Le regard posé sur une pièce : que mesure-t-elle ? */
    public record Lire(BlockPos pos, Pose pose) implements CustomPacketPayload {
        static final Type<Lire> T = Reseau.type("lire"); static final StreamCodec<ByteBuf, Lire> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Lire::pos, Pose.C, Lire::pose, Lire::new);
        @Override public Type<Lire> type() { return T; }
    }
    public record Lu(BlockPos pos, Pose pose, String texte, /** La molette de la souris agit dessus. */ boolean roule) implements CustomPacketPayload {
        static final Type<Lu> T = Reseau.type("lu"); static final StreamCodec<ByteBuf, Lu> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Lu::pos, Pose.C, Lu::pose, COURT, Lu::texte, ByteBufCodecs.BOOL, Lu::roule, Lu::new);
        @Override public Type<Lu> type() { return T; }
    }

    /** Un clavier s'ouvre, avec ce qui y est écrit ; puis une touche à la fois (Commandes.nom). */
    public record ClavierVu(BlockPos pos, Pose pose, String mot) implements CustomPacketPayload {
        static final Type<ClavierVu> T = Reseau.type("clavier"); static final StreamCodec<ByteBuf, ClavierVu> C = StreamCodec.composite(BlockPos.STREAM_CODEC, ClavierVu::pos, Pose.C, ClavierVu::pose, COURT, ClavierVu::mot, ClavierVu::new);
        @Override public Type<ClavierVu> type() { return T; }
    }
    /** Ce qu'une affiche doit montrer (Affiche). dessin : vide, ou 16 × 16. tous : toute sa machine. */
    public record Afficher(BlockPos pos, Pose pose, int scene, int couleur, String mot, byte[] dessin, boolean on, boolean tous) implements CustomPacketPayload {
        static final Type<Afficher> T = Reseau.type("afficher");
        static final StreamCodec<ByteBuf, Afficher> C = StreamCodec.of((b, a) -> { BlockPos.STREAM_CODEC.encode(b, a.pos); Pose.C.encode(b, a.pose); b.writeByte(a.scene).writeInt(a.couleur); COURT.encode(b, a.mot); ByteBufCodecs.byteArray(256).encode(b, a.dessin); b.writeBoolean(a.on); b.writeBoolean(a.tous); },
            b -> new Afficher(BlockPos.STREAM_CODEC.decode(b), Pose.C.decode(b), b.readByte(), b.readInt(), COURT.decode(b), ByteBufCodecs.byteArray(256).decode(b), b.readBoolean(), b.readBoolean()));
        @Override public Type<Afficher> type() { return T; }
    }
    /** Commander un lecteur (Son.agir). */
    public record Sonner(BlockPos pos, Pose pose, int quoi, int n) implements CustomPacketPayload {
        static final Type<Sonner> T = Reseau.type("sonner"); static final StreamCodec<ByteBuf, Sonner> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Sonner::pos, Pose.C, Sonner::pose, ByteBufCodecs.VAR_INT, Sonner::quoi, ByteBufCodecs.VAR_INT, Sonner::n, Sonner::new);
        @Override public Type<Sonner> type() { return T; }
    }
    public record Taper(BlockPos pos, Pose pose, int touche) implements CustomPacketPayload {
        static final Type<Taper> T = Reseau.type("taper"); static final StreamCodec<ByteBuf, Taper> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Taper::pos, Pose.C, Taper::pose, ByteBufCodecs.VAR_INT, Taper::touche, Taper::new);
        @Override public Type<Taper> type() { return T; }
    }
    public record Rouler(BlockPos pos, Pose pose, int sens) implements CustomPacketPayload {
        static final Type<Rouler> T = Reseau.type("rouler"); static final StreamCodec<ByteBuf, Rouler> C = StreamCodec.composite(BlockPos.STREAM_CODEC, Rouler::pos, Pose.C, Rouler::pose, ByteBufCodecs.INT, Rouler::sens, Rouler::new);
        @Override public Type<Rouler> type() { return T; }
    }

    /** Tic, là où il est : ou = 1 une pièce posée, 2 un cubion qui roule, 3 le téléphone du joueur ; genre = Nid (anneau, matrice, hologramme) ; x y z en millièmes. 0 : il n'est plus là. */
    public record TicVu(int ou, BlockPos pos, Pose pose, int entite, int genre, int minutes, int sec, String humeur, String allure, int x, int y, int z, int gros, /** Projeté : son terrain. */ Projection.Vue terrain) implements CustomPacketPayload {
        static final Type<TicVu> T = Reseau.type("tic"); public static final TicVu RIEN = new TicVu(0, BlockPos.ZERO, new Pose("nid", 0, 0, 0, 0), 0, 0, 0, 0, "", "", 0, 0, 0, 0, Projection.Vue.RIEN);
        static final StreamCodec<RegistryFriendlyByteBuf, TicVu> C = StreamCodec.of((b, v) -> { b.writeByte(v.ou); if (v.ou == 0) return; b.writeBlockPos(v.pos); Pose.C.encode(b, v.pose); for (int i : new int[]{v.entite, v.genre, v.minutes, v.sec, v.x, v.y, v.z, v.gros}) b.writeVarInt(i); b.writeUtf(v.humeur, 64); b.writeUtf(v.allure, 4096); if (v.genre != Nid.PROJECTION) return; for (float f : new float[]{v.terrain.s0(), v.terrain.s1(), v.terrain.t0(), v.terrain.t1()}) b.writeFloat(f); b.writeCollection(v.terrain.autres(), (x, s) -> { x.writeBlockPos(s.pos()); Pose.C.encode(x, s.pose()); x.writeVarInt(s.entite()); }); },
            b -> { int o = b.readByte(); if (o == 0) return RIEN; BlockPos p = b.readBlockPos(); Pose q = Pose.C.decode(b); int[] i = new int[8]; for (int k = 0; k < 8; k++) i[k] = b.readVarInt(); String h = b.readUtf(64), a = b.readUtf(4096); return new TicVu(o, p, q, i[0], i[1], i[2], i[3], h, a, i[4], i[5], i[6], i[7], i[1] != Nid.PROJECTION ? Projection.Vue.RIEN : new Projection.Vue(b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readList(x -> new Projection.Source(x.readBlockPos(), Pose.C.decode(x), x.readVarInt())))); });
        @Override public Type<TicVu> type() { return T; }
    }

    /** quoi : 0 ce que chaque jeu dessine (vide : plus de ligne ici), 1 l'écran d'une ligne, 2 l'ouvrir. */
    public record ChaineVue(int quoi, BlockPos pos, Pose pose, net.minecraft.nbt.CompoundTag v) implements CustomPacketPayload {
        static final Type<ChaineVue> T = Reseau.type("chaine");
        static final StreamCodec<ByteBuf, ChaineVue> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, ChaineVue::quoi, BlockPos.STREAM_CODEC, ChaineVue::pos, Pose.C, ChaineVue::pose, ByteBufCodecs.TRUSTED_COMPOUND_TAG, ChaineVue::v, ChaineVue::new);
        @Override public Type<ChaineVue> type() { return T; }
    }
    /** quoi : voir Chaine.geste. */
    public record ChaineGeste(BlockPos pos, Pose pose, int quoi, int n) implements CustomPacketPayload {
        static final Type<ChaineGeste> T = Reseau.type("chaine_geste");
        static final StreamCodec<ByteBuf, ChaineGeste> C = StreamCodec.composite(BlockPos.STREAM_CODEC, ChaineGeste::pos, Pose.C, ChaineGeste::pose, ByteBufCodecs.VAR_INT, ChaineGeste::quoi, ByteBufCodecs.VAR_INT, ChaineGeste::n, ChaineGeste::new);
        @Override public Type<ChaineGeste> type() { return T; }
    }

    /** Une voie de tapis (Convoi), entière ; vide : elle n'existe plus. */
    public record VoieVue(int id, net.minecraft.nbt.CompoundTag v) implements CustomPacketPayload {
        static final Type<VoieVue> T = Reseau.type("voie");
        static final StreamCodec<ByteBuf, VoieVue> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, VoieVue::id, ByteBufCodecs.TRUSTED_COMPOUND_TAG, VoieVue::v, VoieVue::new);
        @Override public Type<VoieVue> type() { return T; }
    }
    /** Ce qui y est entré et sorti pendant ce tick. */
    public record VoieGestes(int id, List<Voie.Geste> l) implements CustomPacketPayload {
        static final Type<VoieGestes> T = Reseau.type("voie_gestes");
        private static final StreamCodec<RegistryFriendlyByteBuf, Voie.Geste> G = StreamCodec.of((b, g) -> { b.writeByte(g.quoi()); b.writeVarLong(g.h()); b.writeVarLong(g.n()); if (g.quoi() == 1) { ItemStack.STREAM_CODEC.encode(b, g.s()); b.writeVec3(g.e()); } }, b -> { int q = b.readByte(); long h = b.readVarLong(), n = b.readVarLong(); return q == 1 ? new Voie.Geste(q, h, n, ItemStack.STREAM_CODEC.decode(b), b.readVec3()) : new Voie.Geste(q, h, n, ItemStack.EMPTY, net.minecraft.world.phys.Vec3.ZERO); });
        static final StreamCodec<RegistryFriendlyByteBuf, VoieGestes> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, VoieGestes::id, G.apply(ByteBufCodecs.list()), VoieGestes::l, VoieGestes::new);
        @Override public Type<VoieGestes> type() { return T; }
    }

    /** Les ensembles que l'univers d'ici propose : au magasin, dans l'onglet, dans JEI. */
    public record EnsemblesVus(List<Ensembles.Def> liste) implements CustomPacketPayload {
        static final Type<EnsemblesVus> T = Reseau.type("ensembles"); private static final StreamCodec<ByteBuf, Ensembles.Def> D = StreamCodec.composite(COURT, Ensembles.Def::id, ByteBufCodecs.TRUSTED_COMPOUND_TAG, Ensembles.Def::nbt, ByteBufCodecs.VAR_INT, Ensembles.Def::rang, ByteBufCodecs.VAR_INT, Ensembles.Def::prix, Ensembles.Def::new);
        static final StreamCodec<ByteBuf, EnsemblesVus> C = D.apply(ByteBufCodecs.list(Ensembles.MAX)).map(EnsemblesVus::new, EnsemblesVus::liste);
        @Override public Type<EnsemblesVus> type() { return T; }
    }
    /** Ce que la clé a trouvé : « tout » ce qui se touche et « seul », ce bloc ; ou « nonTout », « nonSeul », la phrase qui dit pourquoi. */
    public record EnsembleVu(BlockPos pos, net.minecraft.nbt.CompoundTag v) implements CustomPacketPayload {
        static final Type<EnsembleVu> T = Reseau.type("ensemble");
        static final StreamCodec<ByteBuf, EnsembleVu> C = StreamCodec.composite(BlockPos.STREAM_CODEC, EnsembleVu::pos, ByteBufCodecs.TRUSTED_COMPOUND_TAG, EnsembleVu::v, EnsembleVu::new);
        @Override public Type<EnsembleVu> type() { return T; }
    }
    /** quoi : voir Ensembles.geste. */
    public record EnsembleGeste(int quoi, BlockPos pos, int n, String nom) implements CustomPacketPayload {
        static final Type<EnsembleGeste> T = Reseau.type("ensemble_geste");
        static final StreamCodec<ByteBuf, EnsembleGeste> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, EnsembleGeste::quoi, BlockPos.STREAM_CODEC, EnsembleGeste::pos, ByteBufCodecs.VAR_INT, EnsembleGeste::n, COURT, EnsembleGeste::nom, EnsembleGeste::new);
        @Override public Type<EnsembleGeste> type() { return T; }
    }

    /** Le langage entre le jeu et le serveur. Il ne change que si un message change en cassant : une petite version du mod reste compatible. */
    static final String LANGAGE = "29";
    static void enregistrer(RegisterPayloadHandlersEvent e) {
        var r = e.registrar(LANGAGE); nexus.pions.Etranger.canaux(e);
        r.playToClient(Pieces.T, Pieces.C, (p, c) -> { if (!net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) return; Catalogue.recevoir(p.liste); nexus.client.NexusClient.pieces(p); });
        // facultatifs : un jeu ou un serveur d'avant ne les a pas, et ses portes restent des tourbillons
        var o = e.registrar("1").optional(); o.playToClient(Airs.T, Airs.C, (p, c) -> nexus.client.Sons.airs(p)); o.playToServer(Fendre.T, Fendre.C, (p, c) -> Failles.geste((ServerPlayer) c.player(), p)); o.playToClient(Fendue.T, Fendue.C, (p, c) -> nexus.client.Failles.reponse(p)); o.playToClient(Traversee.T, Traversee.C, (p, c) -> nexus.client.Ailleurs.traverser(p)); o.playToClient(Rive.T, Rive.C, (p, c) -> nexus.client.Ailleurs.rive(p)); o.playToServer(Issue.T, Issue.C, (p, c) -> Couloirs.dire((ServerPlayer) c.player(), p)); o.playToClient(Viser.T, Viser.C, (p, c) -> nexus.client.Ailleurs.viser(p.entree)); o.playToServer(Avance.T, Avance.C, (p, c) -> Preparation.dit((ServerPlayer) c.player(), p)); o.playBidirectional(Seuils.T, Seuils.C, (p, c) -> { if (c.player() instanceof ServerPlayer j) Scenes.franchir(j, p); else nexus.client.Ailleurs.refuse(); }); o.playToServer(Jeton.T, Jeton.C, (p, c) -> Bagage.demander((ServerPlayer) c.player(), p)); o.playToClient(Douane.T, Douane.C, (p, c) -> nexus.client.Bagages.annoncer(p));
        o.commonBidirectional(Valise.T, Valise.C, (p, c) -> { if (c.flow().isClientbound()) nexus.client.Bagages.recevoir(p.b); else if (c.listener() instanceof net.minecraft.server.network.ServerConfigurationPacketListenerImpl l) Bagage.deposer(l.getOwner().getId(), p.b); else if (c.player() instanceof ServerPlayer j) Bagage.revenir(j, p.b); });
        o.playToClient(Absents.T, Absents.C, (p, c) -> nexus.client.Ailleurs.absents(p.liste));
        e.registrar("1").optional().playToClient(RenduVu.T, RenduVu.C, (p, c) -> nexus.client.Rendu.recevoir(p, c.connection())); e.registrar("1").optional().playToClient(MondesVus.T, MondesVus.C, (p, c) -> nexus.client.Rendu.mondes(p));
        e.registrar("1").optional().playToClient(nexus.pions.Lointain.Vu.T, nexus.pions.Lointain.Vu.C, (p, c) -> nexus.client.Volumes.recevoir(p, c.connection())).playToClient(nexus.pions.Lointain.Change.T, nexus.pions.Lointain.Change.C, (p, c) -> nexus.client.Volumes.change(p, c.connection())).playToServer(nexus.pions.Lointain.Demande.T, nexus.pions.Lointain.Demande.C, (p, c) -> nexus.pions.Lointain.demande((ServerPlayer) c.player(), p));
        e.registrar("1").optional().playToClient(nexus.pions.Panorama.Vu.T, nexus.pions.Panorama.Vu.C, (p, c) -> nexus.client.Panoramas.recevoir(p, c.connection())).playToServer(nexus.pions.Panorama.Demande.T, nexus.pions.Panorama.Demande.C, (p, c) -> nexus.pions.Panorama.demande((ServerPlayer) c.player(), p));
        r.playToClient(EnsemblesVus.T, EnsemblesVus.C, (p, c) -> { if (!net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) return; Ensembles.recevoir(p.liste); nexus.client.EnsembleVue.recus(); });
        r.playToClient(EnsembleVu.T, EnsembleVu.C, (p, c) -> nexus.client.EnsembleEcran.capture(p)); r.playToServer(EnsembleGeste.T, EnsembleGeste.C, (p, c) -> { ServerPlayer j = (ServerPlayer) c.player(); Ensembles.geste(j, p, pres(j)); });
        r.playToClient(PieceNeuve.T, PieceNeuve.C, (p, c) -> { Catalogue.ajouter(p.piece); nexus.client.NexusClient.piece(p); }); r.playToClient(EtabliVu.T, EtabliVu.C, (p, c) -> nexus.client.EtabliEcran.vu(p)); r.playToServer(EtabliGeste.T, EtabliGeste.C, (p, c) -> Etabli.geste((ServerPlayer) c.player(), p));
        r.playToClient(ImprimanteVu.T, ImprimanteVu.C, (p, c) -> nexus.client.Impression.vu(p)); r.playToServer(ImprimanteGeste.T, ImprimanteGeste.C, (p, c) -> Imprimante.geste((ServerPlayer) c.player(), p));
        r.playToClient(ChaineVue.T, ChaineVue.C, (p, c) -> nexus.client.Lignes.vue(p)); r.playToServer(ChaineGeste.T, ChaineGeste.C, (p, c) -> Chaine.geste((ServerPlayer) c.player(), p));
        r.playToClient(VoieVue.T, VoieVue.C, (p, c) -> nexus.client.Convois.vue(p)); r.playToClient(VoieGestes.T, VoieGestes.C, (p, c) -> nexus.client.Convois.gestes(p));
        r.playToClient(BrasageVu.T, BrasageVu.C, (p, c) -> nexus.client.Soudage.vu(p)); r.playToServer(BrasageGeste.T, BrasageGeste.C, (p, c) -> Brasage.geste((ServerPlayer) c.player(), p)); r.playToServer(OuvrageGeste.T, OuvrageGeste.C, (p, c) -> Brasage.refaire((ServerPlayer) c.player(), p));
        r.playToClient(Preparer.T, Preparer.C, (p, c) -> nexus.client.NexusClient.preparer(p));
        r.playToClient(Apparence.T, Apparence.C, (p, c) -> nexus.client.NexusClient.apparence(p));
        r.playToClient(Lieux.T, Lieux.C, (p, c) -> nexus.client.Voyages.lieux(p));
        r.playToServer(Mains.T, Mains.C, (p, c) -> Atelier.geste((ServerPlayer) c.player(), p));
        r.playToServer(Ouvrir.T, Ouvrir.C, (p, c) -> TabletteItem.ouvrir((ServerPlayer) c.player(), p));
        r.playToServer(Demander.T, Demander.C, (p, c) -> { byte[] b = Univers.apparence(p.empreinte); if (b != null) PacketDistributor.sendToPlayer((ServerPlayer) c.player(), new Apparence(p.empreinte, b)); });
        r.playToClient(Dissoudre.T, Dissoudre.C, (p, c) -> nexus.client.Ondes.dissoudre(p)); r.playToClient(Bulle.T, Bulle.C, (p, c) -> nexus.client.Ondes.bulle(p)); r.playToClient(RemiseVu.T, RemiseVu.C, (p, c) -> nexus.client.Ondes.ecran(p));
        r.playToServer(RemiseGeste.T, RemiseGeste.C, (p, c) -> Remise.geste((ServerPlayer) c.player(), p));
        r.playToClient(NetVu.T, NetVu.C, (p, c) -> nexus.client.Telephone.recu(p)); r.playToClient(AntenneVu.T, AntenneVu.C, (p, c) -> nexus.client.Antennes.antenne(p)); r.playToClient(InfoVu.T, InfoVu.C, (p, c) -> nexus.client.Antennes.info(p));
        r.playToServer(NetGeste.T, NetGeste.C, (p, c) -> Toile.geste((ServerPlayer) c.player(), p)); r.playToServer(InfoRegle.T, InfoRegle.C, (p, c) -> Toile.regler((ServerPlayer) c.player(), p));
        r.playToClient(CapteurVu.T, CapteurVu.C, (p, c) -> nexus.client.Sonde.vu(p)); r.playToServer(CapteurGeste.T, CapteurGeste.C, (p, c) -> Capteurs.geste((ServerPlayer) c.player(), p));
        r.playToClient(Lu.T, Lu.C, (p, c) -> nexus.client.Sonde.lu(p)); r.playToServer(Lire.T, Lire.C, (p, c) -> Capteurs.lire((ServerPlayer) c.player(), p));
        r.playToClient(ClavierVu.T, ClavierVu.C, (p, c) -> nexus.client.Clavier.vu(p)); r.playToServer(Taper.T, Taper.C, (p, c) -> Commandes.touches((ServerPlayer) c.player(), p)); r.playToServer(Rouler.T, Rouler.C, (p, c) -> Commandes.rouler((ServerPlayer) c.player(), p));
        r.playToClient(TicVu.T, TicVu.C, (p, c) -> nexus.client.Tic.recu(p));
        r.playToClient(Partir.T, Partir.C, (p, c) -> nexus.client.Bascule.partir(p, c.connection())); r.playToClient(Approche.T, Approche.C, (p, c) -> nexus.client.Bascule.approcher(p.adresse, c.connection())); r.playToServer(Rate.T, Rate.C, (p, c) -> Passager.rate((ServerPlayer) c.player()));
        r.configurationToClient(Attente.T, Attente.C, (p, c) -> nexus.client.Bascule.attente(c)); r.configurationToServer(Franchir.T, Franchir.C, (p, c) -> { String non = Passager.presenter(((net.minecraft.server.network.ServerCommonPacketListenerImpl) c.listener()).getOwner().getId(), p.billet, p.ancien); if (non != null) c.disconnect(net.minecraft.network.chat.Component.literal(non)); else c.finishCurrentTask(Porche.T); });
        r.executesOn(net.neoforged.neoforge.network.registration.HandlerThread.NETWORK).playToClient(Pris.T, Pris.C, (p, c) -> nexus.client.Bascule.pris(p.cle));
        Liaison.brancher(r); Ordi.brancher(r); Cerveau.brancher(r); Tenue.brancher(r); r.playToClient(CourantVu.T, CourantVu.C, (p, c) -> nexus.client.Electricite.vu(p));
        r.playToServer(CourantGeste.T, CourantGeste.C, (p, c) -> courant((ServerPlayer) c.player(), p));
        r.playToClient(PortailVu.T, PortailVu.C, (p, c) -> nexus.client.Voyages.pupitre(p));
        r.playToServer(PortailGeste.T, PortailGeste.C, (p, c) -> Portail.geste((ServerPlayer) c.player(), p));
        r.playToServer(Telecommande.T, Telecommande.C, (p, c) -> { if (c.player().level().getEntity(p.entite) instanceof CubionTuyau x && c.player().mayBuild() && c.player().distanceToSqr(x) < 400) x.ordre((ServerPlayer) c.player(), p.quoi); });
        r.playToClient(BabyVu.T, BabyVu.C, (p, c) -> nexus.client.Baby.vu(p)); r.playToServer(BabyGeste.T, BabyGeste.C, (p, c) -> BabyFoot.geste((ServerPlayer) c.player(), p));
        r.playToClient(RobotVu.T, RobotVu.C, (p, c) -> nexus.client.Robots.vu(p)); r.playToServer(RobotOrdre.T, RobotOrdre.C, (p, c) -> Robot.geste((ServerPlayer) c.player(), p));
        r.playToClient(MagasinVu.T, MagasinVu.C, (p, c) -> nexus.client.Ecrans.magasin(p));
        r.playToClient(EtalVu.T, EtalVu.C, (p, c) -> nexus.client.Ecrans.etal(p));
        r.playToServer(Commander.T, Commander.C, (p, c) -> { ServerPlayer j = (ServerPlayer) c.player(); if (pres(j)) ouvrirMagasin(j, dire(Magasin.commander(j, p.panier, p.x, p.z), "Commande partie")); });
        r.playToServer(Vendre.T, Vendre.C, (p, c) -> { ServerPlayer j = (ServerPlayer) c.player(); if (pres(j)) ouvrirMagasin(j, dire(Magasin.vendre(j, p.id), "Vendu")); });
        r.playToServer(Etal.T, Etal.C, (p, c) -> {
            ServerPlayer j = (ServerPlayer) c.player();
            if (!j.canInteractWithBlock(p.pos, 2) || !j.level().isLoaded(p.pos) || !(j.level().getBlockEntity(p.pos) instanceof EtalBE b)) return;
            String mot;
            if (p.achat > 0) mot = dire(EtalBlock.acheter(j, b, p.achat, p.prix), "Acheté");
            else if (EtalBlock.aLui(b, j) && p.prix >= 1 && p.prix <= 1_000_000) { b.prix = p.prix; b.change(); mot = "Prix changé"; }
            else mot = "Refusé";
            ouvrirEtal(j, b, mot);
        });
        r.playToServer(Tourner.T, Tourner.C, (p, c) -> { ItemStack s = c.player().getMainHandItem(); if (s.getItem() instanceof BionItem) s.set(Registre.ROT.get(), Math.floorMod(p.rot, 24)); else if (s.is(Registre.ENSEMBLE.get())) { if ((p.rot & 3) == 0) s.remove(Registre.ROT.get()); else s.set(Registre.ROT.get(), p.rot & 3); } });
        r.playToServer(Poser.T, Poser.C, (p, c) -> BionItem.poser((ServerPlayer) c.player(), p.pos, p.pose));
        r.playToServer(Dessiner.T, Dessiner.C, (p, c) -> Dessin.recevoir((ServerPlayer) c.player(), p));
        r.playToServer(Sonner.T, Sonner.C, (p, c) -> Son.recevoir((ServerPlayer) c.player(), p));
        r.playToServer(Afficher.T, Afficher.C, (p, c) -> Affiche.recevoir((ServerPlayer) c.player(), p));
        r.playToServer(Monter.T, Monter.C, (p, c) -> Monture.geste((ServerPlayer) c.player(), p)); r.playToClient(MonterVu.T, MonterVu.C, (p, c) -> nexus.client.GrosPlan.vu(p));
        r.playToServer(Quart.T, Quart.C, (p, c) -> CadreBlock.tourner((ServerPlayer) c.player(), p.pos, p.pose, net.minecraft.core.Direction.from3DDataValue(Math.floorMod(p.vise, 6)), p.plus));
        r.playToServer(Retirer.T, Retirer.C, (p, c) -> CadreBlock.decrocher((ServerPlayer) c.player(), p.pos, p.pose));
    }
    private static String dire(String refus, String bien) { return refus == null ? bien : refus; }
    /** Le magasin ne répond qu'à côté d'une borne : pas de commande à distance avec un client bricolé. */
    private static boolean pres(ServerPlayer j) {
        for (BlockPos p : BlockPos.withinManhattan(j.blockPosition(), 6, 6, 6)) if (j.level().getBlockState(p).is(Registre.MAGASIN.get())) return true;
        return false;
    }
    static void ouvrirMagasin(ServerPlayer j, String mot) {
        Banque b = Banque.de(j.server); long t = j.server.overworld().getGameTime();
        List<Route> r = new ArrayList<>();
        for (var c : b.commandes) if (c.a().equals(j.getUUID())) r.add(new Route(c.ou().getX(), c.ou().getZ(), (int) Math.max(0, (c.prete() - t) / 20), c.panier().values().stream().mapToInt(i -> i).sum()));
        PacketDistributor.sendToPlayer(j, new MagasinVu(b.solde(j.getUUID()), b.resteAVendre(j.getUUID(), j.server.overworld().getDayTime() / 24000), r, mot));
    }
    static void ouvrirEtal(ServerPlayer j, EtalBE b) { ouvrirEtal(j, b, ""); }
    static void ouvrirEtal(ServerPlayer j, EtalBE b, String mot) {
        PacketDistributor.sendToPlayer(j, new EtalVu(b.getBlockPos(), b.article, b.stock, b.prix, b.nomA, EtalBlock.aLui(b, j), Banque.de(j.server).solde(j.getUUID()), mot));
    }
    private Reseau() {}
}
