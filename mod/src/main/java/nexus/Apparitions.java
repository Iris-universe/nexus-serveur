package nexus;

import io.netty.buffer.ByteBuf;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Apercevoir ce qui vit ou se dresse en ce moment dans un autre univers, posé ici, chez un seul joueur (docs/APPARITIONS.md). Le code d'un univers l'appelle ({@link #voir}) ; ce fichier choisit où regarder, et ne montre que du vrai :
 * une scène voisine allumée, où le jeu du joueur se relie lui-même ; ou un autre monde de ce serveur, dont on lui envoie les êtres et les blocs, relus en direct. Rien d'allumé : rien à voir.
 * Rien n'entre dans le monde d'ici : ni entité, ni bloc, ni choc. Un jeu qui ne connaît pas les apparitions n'en sait rien.
 */
public final class Apparitions {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Rayon d'un morceau de monde, sa hauteur, êtres au plus, distance où on les garde. */ public static final int R = 5, HAUT = 8; private static final int ETRES = 8, LOIN = 11, TENU = 60;

    // --- ce qui part vers le jeu du joueur --------------------------------------------------------------------------------------------------
    /** Une scène à apercevoir. porte : celle où chacun a sa partie, pour y envoyer un sosie ; vide : on regarde seulement. */
    public record Scenette(int id, String entree, boolean seul, float force, int duree, boolean doux) implements CustomPacketPayload {
        static final Type<Scenette> T = Reseau.type("scenette"); static final StreamCodec<ByteBuf, Scenette> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Scenette::id, ByteBufCodecs.stringUtf8(512), Scenette::entree, ByteBufCodecs.BOOL, Scenette::seul, ByteBufCodecs.FLOAT, Scenette::force, ByteBufCodecs.VAR_INT, Scenette::duree, ByteBufCodecs.BOOL, Scenette::doux, Scenette::new); @Override public Type<Scenette> type() { return T; } }
    /** Un bloc du morceau, depuis son milieu. */ public record Pose(BlockPos p, BlockState s) {}
    /** Un morceau d'un autre monde ; sans bloc, rien que ses êtres. */
    public record Morceau(int id, float force, int duree, String biome, List<Pose> blocs) implements CustomPacketPayload {
        static final Type<Morceau> T = Reseau.type("morceau"); private static final StreamCodec<ByteBuf, BlockState> S = ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY);
        static final StreamCodec<RegistryFriendlyByteBuf, Morceau> C = StreamCodec.of((b, m) -> { b.writeVarInt(m.id); b.writeFloat(m.force); b.writeVarInt(m.duree); b.writeUtf(m.biome, 200); b.writeVarInt(m.blocs.size()); for (Pose p : m.blocs) { b.writeByte(p.p.getX()); b.writeByte(p.p.getY()); b.writeByte(p.p.getZ()); S.encode(b, p.s); } },
            b -> { int i = b.readVarInt(); float f = b.readFloat(); int d = b.readVarInt(); String o = b.readUtf(200); int n = b.readVarInt(); if (n < 0 || n > 4096) throw new io.netty.handler.codec.DecoderException("morceau"); List<Pose> l = new ArrayList<>(n); for (int k = 0; k < n; k++) l.add(new Pose(new BlockPos(b.readByte(), b.readByte(), b.readByte()), S.decode(b))); return new Morceau(i, f, d, o, l); });
        @Override public Type<Morceau> type() { return T; } }
    /** Ce qui ne se dit qu'une fois d'un être, ou quand ça change. */ public record Fiche(EntityType<?> type, UUID uuid, String nom) {}
    public record Etre(int n, Fiche fiche, List<SynchedEntityData.DataValue<?>> donnees, List<com.mojang.datafixers.util.Pair<EquipmentSlot, ItemStack>> tenue, float[] allure, Vec3 p, float corps, float tete, float haut, boolean sol, boolean frappe, boolean mal) {}
    /** Tous ceux qu'on voit en ce moment : qui n'y est plus s'en va. Vingt fois par seconde au plus, une fois sur deux ici. */
    public record Etres(int id, List<Etre> l) implements CustomPacketPayload {
        static final Type<Etres> T = Reseau.type("etres"); private static final StreamCodec<RegistryFriendlyByteBuf, EntityType<?>> E = ByteBufCodecs.registry(Registries.ENTITY_TYPE);
        static final StreamCodec<RegistryFriendlyByteBuf, Etres> C = StreamCodec.of((b, m) -> { b.writeVarInt(m.id); b.writeVarInt(m.l.size()); for (Etre e : m.l) {
                b.writeVarInt(e.n); b.writeByte((e.fiche != null ? 1 : 0) | (e.sol ? 2 : 0) | (e.frappe ? 4 : 0) | (e.mal ? 8 : 0)); if (e.fiche != null) { E.encode(b, e.fiche.type); b.writeUUID(e.fiche.uuid); b.writeUtf(e.fiche.nom, 64); } for (var d : e.donnees) d.write(b); b.writeByte(255);
                b.writeByte(e.tenue.size()); for (var t : e.tenue) { b.writeByte(t.getFirst().ordinal()); ItemStack.OPTIONAL_STREAM_CODEC.encode(b, t.getSecond()); } b.writeByte(e.allure.length); for (float f : e.allure) b.writeFloat(f); b.writeFloat((float) e.p.x); b.writeFloat((float) e.p.y); b.writeFloat((float) e.p.z); b.writeFloat(e.corps); b.writeFloat(e.tete); b.writeFloat(e.haut); } },
            b -> { int i = b.readVarInt(), n = b.readVarInt(); if (n < 0 || n > 64) throw new io.netty.handler.codec.DecoderException("êtres"); List<Etre> l = new ArrayList<>(n); for (int k = 0; k < n; k++) {
                int q = b.readVarInt(), f = b.readByte(); Fiche c = (f & 1) == 0 ? null : new Fiche(E.decode(b), b.readUUID(), b.readUtf(64)); List<SynchedEntityData.DataValue<?>> d = new ArrayList<>(); for (int x; (x = b.readUnsignedByte()) != 255; ) d.add(SynchedEntityData.DataValue.read(b, x));
                List<com.mojang.datafixers.util.Pair<EquipmentSlot, ItemStack>> t = new ArrayList<>(); for (int x = b.readUnsignedByte(); x > 0; x--) t.add(com.mojang.datafixers.util.Pair.of(EquipmentSlot.values()[b.readUnsignedByte() % EquipmentSlot.values().length], ItemStack.OPTIONAL_STREAM_CODEC.decode(b))); float[] a = new float[b.readUnsignedByte()]; for (int x = 0; x < a.length; x++) a[x] = b.readFloat();
                l.add(new Etre(q, c, d, t, a, new Vec3(b.readFloat(), b.readFloat(), b.readFloat()), b.readFloat(), b.readFloat(), b.readFloat(), (f & 2) != 0, (f & 4) != 0, (f & 8) != 0)); } return new Etres(i, l); });
        @Override public Type<Etres> type() { return T; } }
    /** Vers le jeu : cette apparition s'efface (0 : toutes). Du jeu : elle est finie, ou il n'y avait rien à voir. */
    public record Finie(int id, boolean vue) implements CustomPacketPayload { static final Type<Finie> T = Reseau.type("apparition_finie"); static final StreamCodec<ByteBuf, Finie> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Finie::id, ByteBufCodecs.BOOL, Finie::vue, Finie::new); @Override public Type<Finie> type() { return T; } }

    /** Où une mise en scène veut quelqu'un. mode : 0 nulle part (mais ses bruits viennent de là) ; 1 il guette : il ne change de place que si personne ne regarde, et se fige sous le regard ; 2 il vient vers là à la vue de tous, à vite blocs par seconde ; 3 il fonce sur le joueur. clair : 1 à la lumière d'ici, 0 une silhouette noire. */
    public record Place(byte mode, Vec3 p, float clair, float vite) { public static Place rien(Vec3 p) { return new Place((byte) 0, p, 1, 0); } }
    /** Les places de ceux que montre l'apparition id, et ce qu'on entend d'eux (0 à 1). Envoyé une première fois, vide, avant l'apparition : elle attend ces ordres au lieu de se poser seule. */
    public record Places(int id, float son, float visible, List<Place> l) implements CustomPacketPayload {
        static final Type<Places> T = Reseau.type("places"); static final StreamCodec<ByteBuf, Places> C = StreamCodec.of((b, m) -> { b.writeInt(m.id); b.writeFloat(m.son); b.writeFloat(m.visible); b.writeByte(m.l.size()); for (Place p : m.l) { b.writeByte(p.mode); b.writeDouble(p.p.x); b.writeDouble(p.p.y); b.writeDouble(p.p.z); b.writeFloat(p.clair); b.writeFloat(p.vite); } },
            b -> { int i = b.readInt(); float s = b.readFloat(), v = b.readFloat(); int n = b.readUnsignedByte(); if (n > 8) throw new io.netty.handler.codec.DecoderException("places"); List<Place> l = new ArrayList<>(n); for (int k = 0; k < n; k++) l.add(new Place(b.readByte(), new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), b.readFloat(), b.readFloat())); return new Places(i, s, v, l); });
        @Override public Type<Places> type() { return T; } }
    /** Du jeu : combien d'êtres sont prêts, et lesquels (un bit chacun) sont en ce moment sous les yeux du joueur. */
    public record Regardes(int id, int prets, int vus) implements CustomPacketPayload { public static final Type<Regardes> T = Reseau.type("regardes"); static final StreamCodec<ByteBuf, Regardes> C = StreamCodec.composite(ByteBufCodecs.VAR_INT, Regardes::id, ByteBufCodecs.VAR_INT, Regardes::prets, ByteBufCodecs.VAR_INT, Regardes::vus, Regardes::new); @Override public Type<Regardes> type() { return T; } }

    static void canaux(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var o = e.registrar("1").optional(); o.playToClient(Places.T, Places.C, (p, c) -> nexus.client.Apparitions.places(p)); o.playToServer(Regardes.T, Regardes.C, (p, c) -> { if (c.player() instanceof ServerPlayer j) { Vue v = HANTES.get(j.getUUID()); if (v != null) for (Une a : v.l) if (a.id == p.id) { v.prets = Math.min(8, p.prets); v.vus = p.vus; } } });
        o.playToClient(Scenette.T, Scenette.C, (p, c) -> nexus.client.Apparitions.scenette(p)); o.playToClient(Morceau.T, Morceau.C, (p, c) -> nexus.client.Apparitions.morceau(p)); o.playToClient(Etres.T, Etres.C, (p, c) -> nexus.client.Apparitions.etres(p));
        o.playBidirectional(Finie.T, Finie.C, (p, c) -> { if (c.player() instanceof ServerPlayer j) { for (var m : List.of(VUES, HANTES)) { Vue v = m.get(j.getUUID()); if (v != null) v.dit(p); } } else nexus.client.Apparitions.finir(p.id()); });
    }

    // --- pour le code d'un univers ------------------------------------------------------------------------------------------------------------
    /** Son jeu sait-il les dessiner ? */ public static boolean peut(ServerPlayer j) { return j.connection.hasChannel(Scenette.T); }
    /** À redire au moins toutes les deux secondes tant que ça dure ; se taire suffit à tout effacer. force : de 0 à 1 (au-delà de 0,6, deux à la fois). doux : ni monstre ni univers de combat, une seule à la fois. */
    public static void voir(ServerPlayer j, double force, boolean doux) { if (!peut(j)) return; Vue v = VUES.computeIfAbsent(j.getUUID(), k -> new Vue(j)); v.j = j; v.force = (float) Math.clamp(force, .05, 1); v.doux = doux; v.dit = j.server.getTickCount(); }
    /** Ce qu'il voit en ce moment, pour les essais et les commandes. */ public static List<String> etat(ServerPlayer j) { Vue v = VUES.get(j.getUUID()); return v == null ? List.of() : v.l.stream().map(a -> a.quoi + (a.vue ? " (vue)" : "")).toList(); }
    /** Pour les essais : la prochaine vient de là (« scene:… » ou un monde), tout de suite. */ public static void forcer(ServerPlayer j, String d) { Vue v = VUES.get(j.getUUID()); if (v == null) return; for (Une a : v.l) a.fin = 1; v.force0 = d; v.prochaine = 0; }
    /** Pour une mise en scène (Frissons) : quelqu'un de vraiment vivant ailleurs, plutôt hostile ou un joueur, qui ne se montre pas de lui-même mais là où l'on dit ({@link #placer}). À redire toutes les deux secondes, comme `voir`. */
    public static void hanter(ServerPlayer j) { if (!peut(j) || !j.connection.hasChannel(Places.T)) return; Vue v = HANTES.computeIfAbsent(j.getUUID(), k -> { Vue n = new Vue(j); n.tenue = true; n.force = 1; n.prochaine = 0; return n; }); v.j = j; v.dit = j.server.getTickCount(); }
    /** Au plus huit places, une par être. son : ce qu'on entend d'eux ; visible : de 0 à 1, en fondu. */
    public static void placer(ServerPlayer j, List<Place> l, double son, double visible) { Vue v = HANTES.get(j.getUUID()); if (v != null) for (Une a : v.l) if (a.vue) PacketDistributor.sendToPlayer(j, new Places(a.id, (float) son, (float) visible, l)); }
    /** Combien sont prêts ; 0 : personne encore, ou rien d'allumé ailleurs. */ public static int prets(ServerPlayer j) { Vue v = HANTES.get(j.getUUID()); return v == null || v.l.stream().noneMatch(a -> a.vue) ? 0 : v.prets; }
    /** Un bit par place : il l'a sous les yeux. */ public static int vus(ServerPlayer j) { return prets(j) == 0 ? 0 : HANTES.get(j.getUUID()).vus; }
    /** Qui hante, pour les commandes et les essais. */ public static String hante(ServerPlayer j) { Vue v = HANTES.get(j.getUUID()); return v == null || v.l.isEmpty() ? "" : v.l.getFirst().quoi + (v.l.getFirst().vue ? " (prêt)" : ""); }
    /** Pour les essais : que ce soit de là. */ public static void hanterDe(ServerPlayer j, String d) { hanter(j); Vue v = HANTES.get(j.getUUID()); if (v != null) { v.force0 = d; for (Une a : v.l) a.fin = 1; v.prochaine = 0; } }
    /** Un monde que les apparitions ne montrent pas (une réserve, un décor caché). */ public static final Set<String> CACHES = new HashSet<>();

    // --- ce que chacun voit ----------------------------------------------------------------------------------------------------------------------
    private static final Map<UUID, Vue> VUES = new HashMap<>(), HANTES = new HashMap<>(); private static int numeros; private static final Random HASARD = new Random(); /** Où quelqu'un est passé, monde par monde : de vrais endroits à regarder quand personne n'y est. */ private static final Map<ResourceKey<Level>, ArrayDeque<Vec3>> PASSAGES = new HashMap<>();
    private static class Une { final int id = ++numeros; final String quoi; boolean vue; long fin; final long nee; Une(String q, long f, long t) { quoi = q; fin = f; nee = t; } /** false : finie. */ boolean tour(Vue v, long t) { return t < fin; } }
    private static final class Vue {
        ServerPlayer j; float force; boolean doux; long dit, prochaine; String force0; final List<Une> l = new ArrayList<>(); final Map<String, Long> rates = new HashMap<>(); String derniere = ""; /** Une mise en scène place ceux-là. */ boolean tenue; int prets, vus;
        Vue(ServerPlayer j) { this.j = j; prochaine = j.server.getTickCount() + 40; }
        void dit(Finie f) { for (Une a : l) if (a.id == f.id) { if (f.vue) { a.vue = true; if (vues() > aLaFois()) { a.fin = 1; prochaine = j.server.getTickCount() + 40; } return; } if (!a.vue) rates.put(a.quoi, (long) j.server.getTickCount() + 900); a.fin = 0; prochaine = Math.min(prochaine, j.server.getTickCount() + (a.vue ? 60 : 10)); } }
        private int aLaFois() { return tenue || doux || force < .6 ? 1 : 2; } private long vues() { return l.stream().filter(a -> a.vue).count(); }
        /** Celle qui cherche encore au bout de huit secondes (un monstre endormi loin de là) n'en retient pas une autre. */
        boolean tour(MinecraftServer s) {
            long t = s.getTickCount(); boolean encore = t - dit < TENU && !j.hasDisconnected() && j.isAlive() && !Scenes.parti(j.getUUID()); if (!encore) { if (!j.hasDisconnected()) for (Une a : l) PacketDistributor.sendToPlayer(j, new Finie(a.id, false)); l.clear(); return false; }
            l.removeIf(a -> { if (a.tour(this, t)) return false; if (a.fin != 0) PacketDistributor.sendToPlayer(j, new Finie(a.id, true)); if (force0 == null) prochaine = Math.max(prochaine, t + 30 + HASARD.nextInt(60)); return true; });
            if (vues() < aLaFois() && l.stream().filter(x -> !x.vue && t - x.nee < 160).findAny().isEmpty() && l.size() < 4 && t >= prochaine) { prochaine = t + 20; Une a = choisir(t); if (a != null) { l.add(a); derniere = a.quoi; prochaine = t + (doux ? 160 : 90); } } return true;
        }
        /** Les vrais gens d'abord, puis tout ce qui est allumé, jamais deux fois de suite la même chose s'il y a le choix. */
        private Une choisir(long t) {
            rates.values().removeIf(x -> x < t); Map<String, Double> p = new LinkedHashMap<>(); String ici = Acces.nom(j.level());
            for (ServerLevel w : j.server.getAllLevels()) { String n = Acces.nom(w); if (n.equals(ici) || Miroir.cache(n) || CACHES.contains(n) || !Acces.entre(ici, n, "portail")) continue; boolean gens = w.players().stream().anyMatch(x -> bon(x)); p.put(n, gens ? 6. : tenue ? .8 : 2.); }
            for (Voisins.Voisin v : Voisins.tous()) { var d = v.dims; if (!v.scene || d == null || v.entree.isEmpty()) continue; for (var x : d) { String o = x.id().substring(x.id().indexOf(':') + 1); if (o.equals("sortie") || doux && o.equals("seul") || tenue && !o.equals("seul")) continue; p.put(v.id + "|" + v.entree + "|" + o, o.equals("seul") ? 4. : 1.); } }
            if (force0 != null) { String f = force0; force0 = null; p.keySet().removeIf(k -> !k.contains(f)); rates.clear(); derniere = ""; } p.keySet().removeAll(rates.keySet()); for (Une a : l) p.remove(a.quoi); if (p.size() > 1) p.remove(derniere); if (p.isEmpty()) return null;
            double r = HASARD.nextDouble() * p.values().stream().mapToDouble(x -> x).sum(); String q = null; for (var e : p.entrySet()) { q = e.getKey(); if ((r -= e.getValue()) < 0) break; } if (System.getProperty("nexus.apparitions.dire") != null) JOURNAL.info("Apparition pour {} : {}", j.getScoreboardName(), q);
            if (q.indexOf('|') < 0) { Une a = new Monde(q, t); if (tenue) PacketDistributor.sendToPlayer(j, new Places(a.id, 0, 0, List.of())); return a; } String[] k = q.split("\\|"); boolean seul = k[2].equals("seul"); int d = tenue ? 12_000 : 500 + HASARD.nextInt(200); Une a = new Une(q, t + d + 1500, t); if (tenue) PacketDistributor.sendToPlayer(j, new Places(a.id, 0, 0, List.of())); PacketDistributor.sendToPlayer(j, new Scenette(a.id, k[1] + "|" + k[2], seul, force, d, doux)); return a;
        }
    }
    private static boolean bon(Entity e) { return e.isAlive() && !e.isInvisible() && !e.isSpectator() && !(e instanceof ServerPlayer j && Scenes.parti(j.getUUID())); }

    /** Un autre monde de ce serveur. On y trouve quelqu'un, ou une bête, ou un endroit qui ressemble à quelque chose ; ses chunks restent éveillés le temps qu'on les voie, et jamais un seul n'est fabriqué pour ça. */
    private static final class Monde extends Une {
        private final String nom; private long depuis; private Vec3 p; private boolean blocs; private Deque<Vec3> ou; private CompletableFuture<Boolean> la; private Vec3 essai; private ServerPlayer lui; private int empreinte; private final Map<Integer, Integer> tenues = new HashMap<>(); private final Set<Integer> dits = new HashSet<>();
        Monde(String n, long t) { super(n, t + 400, t); nom = n; }
        private ServerLevel monde(MinecraftServer s) { for (ServerLevel w : s.getAllLevels()) if (Acces.nom(w).equals(nom)) return w; return null; }
        @Override boolean tour(Vue v, long t) {
            ServerLevel w = monde(v.j.server); if (w == null) return rien(v); if (p == null) return chercher(v, w, t); if (t >= fin) return false; if (t % 100 == 0) eveiller(w, p, 2);
            // quelqu'un qui marche emmène ce qu'on voit de lui ; s'il part loin, il s'efface
            if ((t & 1) == 0) dire(v, w); if (blocs && t % 20 == 0) montrer(v, w, false); if (lui != null && (!bon(lui) || lui.level() != w || lui.distanceToSqr(p) > 14 * 14)) return false; return true;
        }
        private boolean rien(Vue v) { v.rates.put(quoi, (long) v.j.server.getTickCount() + 900); v.prochaine = v.j.server.getTickCount() + 10; fin = 0; return false; }
        private static void eveiller(ServerLevel w, Vec3 p, int r) { ChunkPos c = new ChunkPos(BlockPos.containing(p)); w.getChunkSource().addRegionTicket(TicketType.PORTAL, c, r, c.getWorldPosition()); }
        private static boolean eveille(ServerLevel w, Vec3 p) { ChunkPos c = new ChunkPos(BlockPos.containing(p)); for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (w.getChunkSource().getChunkNow(c.x + x, c.z + z) == null) return false; return true; }
        /** Les cinq chunks de côté sont déjà sur le disque, entiers. */
        private static CompletableFuture<Boolean> existe(ServerLevel w, Vec3 p) { ChunkPos c = new ChunkPos(BlockPos.containing(p)); CompletableFuture<Boolean> r = CompletableFuture.completedFuture(true); for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) r = r.thenCombine(w.getChunkSource().chunkMap.read(new ChunkPos(c.x + x, c.z + z)), (a, b) -> a && b.isPresent() && b.get().getString("Status").endsWith("full")); return r.exceptionally(e -> false); }
        private boolean chercher(Vue v, ServerLevel w, long t) {
            if (depuis == 0) { depuis = t; fin = t + 900; List<ServerPlayer> g = new ArrayList<>(w.players().stream().filter(x -> bon(x)).toList()); if (!g.isEmpty()) { lui = g.get(HASARD.nextInt(g.size())); poser(v, w, lui.position(), !v.tenue && HASARD.nextInt(3) == 0, t); return true; }
                List<Vec3> l = new ArrayList<>(PASSAGES.getOrDefault(w.dimension(), new ArrayDeque<>())); Collections.shuffle(l, HASARD); double k = DimensionType.getTeleportationScale(v.j.level().dimensionType(), w.dimensionType()); ou = new ArrayDeque<>(l.subList(0, Math.min(3, l.size()))); ou.add(new Vec3(v.j.getX() * k, 64, v.j.getZ() * k)); ou.add(w.getSharedSpawnPos().getCenter()); ou.add(new Vec3(.5, 64, .5)); }
            if (essai == null) { if (ou.isEmpty()) return rien(v); essai = ou.poll(); la = existe(w, essai); return true; } if (!la.isDone()) return t < fin; if (!la.join()) { essai = null; return true; }
            eveiller(w, essai, 2); if (!eveille(w, essai)) return t < fin || rien(v); if (depuis > 0) { depuis = -t; return true; } if (t + depuis < 30) return true; // ses bêtes arrivent un peu après son terrain
            Vec3 e = essai; List<Entity> b = w.getEntities((Entity) null, AABB.ofSize(e, 60, 400, 60), x -> vivant(x, v.doux) && (!v.tenue || x instanceof Enemy || x instanceof Player) && w.getBlockState(x.blockPosition().above()).isAir()); if (v.tenue && b.isEmpty()) { essai = null; depuis = 1; return true; } boolean morceau = !v.tenue && (b.isEmpty() || HASARD.nextInt(5) < 2); Vec3 q = null; if (!morceau) q = b.get(HASARD.nextInt(b.size())).position(); else q = beau(w, e); if (q == null && !b.isEmpty()) { q = b.get(0).position(); morceau = false; } if (q == null) { essai = null; depuis = 1; return true; } poser(v, w, q, morceau, t); return true;
        }
        private static boolean vivant(Entity x, boolean doux) { return x instanceof LivingEntity && !(x instanceof net.minecraft.world.entity.decoration.ArmorStand) && bon(x) && !(doux && (x instanceof Enemy)); }
        private void poser(Vue v, ServerLevel w, Vec3 q, boolean b, long t) { p = new Vec3(Math.floor(q.x) + .5, Math.floor(q.y + .01), Math.floor(q.z) + .5); blocs = b; fin = v.tenue ? t + 12_000 : t + 440 + HASARD.nextInt(160); montrer(v, w, true); }
        /** Le coin le plus varié du voisinage : un arbre, un bout de maison, un cristal, plutôt qu'un pré vide. */
        private static Vec3 beau(ServerLevel w, Vec3 e) { Vec3 r = null; int m = 3; for (int k = 0; k < 24; k++) { BlockPos b = pied(w, BlockPos.containing(e.x + HASARD.nextInt(33) - 16, e.y, e.z + HASARD.nextInt(33) - 16)); if (b == null) continue; Set<BlockState> s = new HashSet<>(); int n = 0; for (BlockPos q : BlockPos.betweenClosed(b.offset(-3, 0, -3), b.offset(3, 5, 3))) { BlockState x = w.getBlockState(q); if (!x.isAir() && x.getRenderShape() != RenderShape.INVISIBLE) { n++; s.add(x); } } if (n > 180) continue; int g = s.size() * 4 + Math.min(n, 40); if (g > m) { m = g; r = Vec3.atBottomCenterOf(b); } } return r; }
        /** Un sol où se tenir, à cet endroit. */
        private static BlockPos pied(ServerLevel w, BlockPos b) { if (!w.dimensionType().hasCeiling()) { BlockPos h = w.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b); return h.getY() > w.getMinBuildHeight() + 1 ? h : null; } for (int y = Math.min(110, w.getMaxBuildHeight() - 3); y > w.getMinBuildHeight() + 5; y--) { BlockPos q = new BlockPos(b.getX(), y, b.getZ()); if (w.isEmptyBlock(q) && w.isEmptyBlock(q.above()) && w.getBlockState(q.below()).isSolid()) return q; } return null; }
        private void montrer(Vue v, ServerLevel w, boolean debut) {
            List<Pose> l = new ArrayList<>(); if (blocs) { BlockPos o = BlockPos.containing(p); for (int y = -1; y < HAUT; y++) for (int z = -R; z <= R; z++) for (int x = -R; x <= R; x++) { if (x * x + z * z > R * R + 2) continue; BlockState s = w.getBlockState(o.offset(x, y, z)); if (!s.isAir() && !(s.getRenderShape() == RenderShape.INVISIBLE && s.getFluidState().isEmpty())) l.add(new Pose(new BlockPos(x, y, z), s)); } } int e = l.hashCode(); if (!debut && e == empreinte) return; empreinte = e;
            PacketDistributor.sendToPlayer(v.j, new Morceau(id, v.force, (int) Math.max(40, fin - v.j.server.getTickCount()), w.getBiome(BlockPos.containing(p)).unwrapKey().map(k -> k.location().toString()).orElse(""), l));
        }
        private void dire(Vue v, ServerLevel w) {
            List<Entity> l = w.getEntities((Entity) null, AABB.ofSize(p, LOIN * 2, 12, LOIN * 2), x -> vivant(x, v.doux) && (!v.tenue || x instanceof Enemy || x instanceof Player) && (!blocs || x.distanceToSqr(p) < R * R)); if (lui != null && !blocs && !l.contains(lui) && bon(lui) && lui.level() == w) l.add(lui); l.sort(Comparator.comparingDouble(x -> x == lui ? -1 : x.distanceToSqr(p))); if (l.size() > ETRES) l = l.subList(0, ETRES); List<Etre> r = new ArrayList<>(); Set<Integer> la = new HashSet<>();
            for (Entity x : l) { LivingEntity e = (LivingEntity) x; la.add(e.getId()); boolean neuf = dits.add(e.getId()); List<com.mojang.datafixers.util.Pair<EquipmentSlot, ItemStack>> t = new ArrayList<>(); int h = 0; for (EquipmentSlot q : EquipmentSlot.values()) { ItemStack i = e.getItemBySlot(q); h = h * 31 + ItemStack.hashItemAndComponents(i); t.add(com.mojang.datafixers.util.Pair.of(q, i.copy())); } if (Objects.equals(tenues.put(e.getId(), h), h) && !neuf) t = List.of();
                List<SynchedEntityData.DataValue<?>> d = null; if (neuf || e.tickCount % 10 < 2) { d = new ArrayList<>(); for (var q : e.getEntityData().itemsById) d.add(q.value()); } float[] a = nexus.pions.Gestes.de(e); r.add(new Etre(e.getId(), neuf ? new Fiche(e.getType(), e.getUUID(), e instanceof Player j ? j.getScoreboardName() : "") : null, d != null ? d : List.of(), t, a == null ? new float[0] : a, e.position().subtract(p), e.yBodyRot, e.getYHeadRot(), e.getXRot(), e.onGround(), e.swinging && e.swingTime <= 1, e.hurtTime > 7)); }
            dits.retainAll(la); tenues.keySet().retainAll(la); PacketDistributor.sendToPlayer(v.j, new Etres(id, r));
        }
    }

    static void brancher(IEventBus jeu) {
        jeu.addListener((ServerTickEvent.Post e) -> { MinecraftServer s = e.getServer(); if (s.getTickCount() % 200 == 0) for (ServerPlayer j : s.getPlayerList().getPlayers()) if (bon(j) && j.onGround()) { var q = PASSAGES.computeIfAbsent(j.level().dimension(), k -> new ArrayDeque<>()); if (q.stream().allMatch(p -> p.distanceToSqr(j.position()) > 24 * 24)) { q.add(j.position()); if (q.size() > 24) q.poll(); } } for (var m : List.of(VUES, HANTES)) if (!m.isEmpty()) m.values().removeIf(v -> { try { return !v.tour(s); } catch (RuntimeException x) { JOURNAL.warn("Apparition abandonnée", x); return true; } }); });
        jeu.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { VUES.remove(e.getEntity().getUUID()); HANTES.remove(e.getEntity().getUUID()); }); jeu.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { VUES.clear(); HANTES.clear(); PASSAGES.clear(); });
    }
    private Apparitions() {}
}
