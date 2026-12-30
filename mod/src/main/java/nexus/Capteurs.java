package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Les capteurs : toute pièce qui a `mesure`. Chacun regarde vraiment le monde autour de lui, deux fois par seconde (une fois pour ceux qui font une image), seulement là où c'est chargé.
 * Portées, angles et défauts sont ceux des vrais modules : le laser traverse le verre, les ultrasons non mais la laine les avale, le radar traverse les murs sauf le métal.
 */
public final class Capteurs {
    enum Genre {
        DISTANCE(4, "cm", new Quoi("Devant lui", 0, 400, 100, false)), ULTRASONS(4, "cm", new Quoi("Devant lui", 0, 400, 100, false)),
        LIDAR(12, "cm", new Quoi("Quelqu'un", 0, 1200, 300, false), new Quoi("Obstacle", 0, 1200, 100, false)), RADAR(5, "", new Quoi("Combien ils sont", 0, 10, 1, true), new Quoi("Le plus proche (cm)", 0, 500, 200, false)),
        CAMERA(16, "", new Quoi("Joueurs", 0, 10, 1, true), new Quoi("Bêtes", 0, 10, 1, true), new Quoi("Monstres", 0, 10, 1, true), new Quoi("Objets par terre", 0, 64, 1, true)),
        THERMIQUE(12, "°C", new Quoi("Le plus chaud", -30, 1200, 60, true)), MAGNETO(3, "", new Quoi("Fer tout près (%)", 0, 100, 20, true), new Quoi("Cap (°)", 0, 359, 180, true)),
        AIR(4, "", new Quoi("Température (°C)", -30, 60, 25, true), new Quoi("Humidité (%)", 0, 100, 80, true), new Quoi("CO₂ (ppm)", 400, 5000, 1000, true), new Quoi("Altitude (m)", -64, 320, 100, true)),
        LUMIERE(1, "", new Quoi("Jour", 0, 15, 7, false), new Quoi("Toute lumière", 0, 15, 7, false)),
        SOL(4, "", new Quoi("Eau du sol (%)", 0, 100, 40, false), new Quoi("Récolte mûre (%)", 0, 100, 80, true)),
        ETOILES(3, "", new Quoi("Voit les étoiles", 0, 1, 1, true), new Quoi("Cap (°)", 0, 359, 180, true));
        final int portee; final String unite; final List<Quoi> quois; Genre(int p, String u, Quoi... q) { portee = p; unite = u; quois = List.of(q); }
        /** Il fait une image : plus lourd, donc deux fois moins souvent. */ boolean image() { return this == CAMERA || this == THERMIQUE || this == DISTANCE || this == LIDAR; }
    }
    /** Une chose qu'il sait mesurer : de tant à tant, le seuil au départ, et s'il se déclenche au-dessus. */
    record Quoi(String nom, int min, int max, int seuil, boolean dessus) {}
    /** `mesure` d'une pièce : {"genre": "distance", "portee": 4}. */
    record Regle(Genre genre, int portee) {
        static Regle lire(JsonObject o) { Genre g; try { g = Genre.valueOf(Univers.texte(o, "genre", "").toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { throw new IllegalStateException("mesure : genre parmi " + Arrays.toString(Genre.values()).toLowerCase(Locale.ROOT)); } return new Regle(g, o.has("portee") ? Math.clamp(o.get("portee").getAsInt(), 1, 32) : g.portee); }
    }
    /** Où il est et comment il est tourné : son devant, sa droite, son haut. */
    record Oeil(Vec3 ou, Vec3 vers, Vec3 droite, Vec3 haut) {
        static Vec3 v(Direction d) { return Vec3.atLowerCornerOf(d.getNormal()); }
        static Oeil de(BlockPos b, Pose p, boolean dessus) { Direction f = p.dir(), d = dessus ? Rot.tourner(p.rot(), Direction.UP) : f; AABB a = p.boite(); double n = d.getAxis().choose(a.getXsize(), a.getYsize(), a.getZsize()) / 2 + .002; return new Oeil(a.getCenter().add(Vec3.atLowerCornerOf(b)).add(v(d).scale(n)), v(f), v(Rot.tourner(p.rot(), Direction.EAST)), v(Rot.tourner(p.rot(), Direction.UP))); }
        Vec3 rayon(double x, double y) { return vers.add(droite.scale(x)).add(haut.scale(y)).normalize(); }
    }
    static Vec3 milieu(BlockPos b, Posee p) { return p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b)); }

    // --- quand -------------------------------------------------------------------------------------------------------------------------------------------
    /** Tant de tours entre deux mesures, et tant de mesures au plus par tour : au-delà, elles attendent leur tour. */
    static final int RYTHME = 10, PAR_TOUR = 200;
    private static final Map<ServerLevel, Map<BlockPos, Long>> TOUS = new WeakHashMap<>();
    static void entrer(ServerLevel l, CadreBE b) { boolean un = false; for (Posee p : b.poses()) un |= Valeurs.capteur(p.pose.id()) != null; var m = TOUS.computeIfAbsent(l, k -> new LinkedHashMap<>()); if (un) m.putIfAbsent(b.getBlockPos().immutable(), l.getGameTime() + 1 + Math.floorMod(b.getBlockPos().hashCode(), RYTHME)); else m.remove(b.getBlockPos()); }
    /** Il vient de changer de bloc : il regarde tout de suite. */ static void vite(ServerLevel l, BlockPos p) { var m = TOUS.get(l); if (m != null) m.computeIfPresent(p, (k, v) -> l.getGameTime() + 1); }
    static void vider() { TOUS.clear(); }
    static int nombre(ServerLevel l) { return TOUS.getOrDefault(l, Map.of()).size(); }
    static void tour(ServerLevel l) {
        var m = TOUS.get(l); if (m == null || m.isEmpty()) return; long t = l.getGameTime(); int reste = PAR_TOUR; List<BlockPos> dus = new ArrayList<>(); for (var e : m.entrySet()) if (e.getValue() <= t) dus.add(e.getKey());
        if (dus.size() > PAR_TOUR) dus.sort(Comparator.comparingLong(m::get));
        for (BlockPos p : dus) {
            if (reste <= 0) break; if (!l.isLoaded(p) || !(l.getBlockEntity(p) instanceof CadreBE b)) { m.remove(p); continue; } m.put(p, t + RYTHME); boolean un = false;
            for (Posee x : List.copyOf(b.poses())) { Regle r = Valeurs.capteur(x.pose.id()); if (r == null) continue; un = true; if (b.trouver(x.pose) != x) continue; boolean neuf = !x.reglage.contains(Valeurs.VAL); if (r.genre.image() && !neuf && t / RYTHME % 2 != 0 && Robot.de(b) == null) continue; reste -= r.genre.image() ? 4 : 1; mesurer(l, b, x, r); }
            if (!un) m.remove(p);
        }
    }
    static void mesurer(ServerLevel l, CadreBE b, Posee x, Regle r) {
        boolean ecran = r.genre.image() && l.hasNearbyAlivePlayer(b.getBlockPos().getX(), b.getBlockPos().getY(), b.getBlockPos().getZ(), 24) && b.relies(x).stream().anyMatch(n -> n.p().pose.bion().leds() > 0 || Affiche.de(n.p().pose) != null);
        var n = lire(l, Oeil.de(b.getBlockPos(), x.pose, r.genre == Genre.LIDAR), r, quoi(r, x), ecran); Valeurs.dire(b, x, n); if (b.isRemoved() || b.trouver(x.pose) != x) return; boolean v = passe(r, x, n.v()); if (!x.reglage.contains(Valeurs.VRAI) || v != x.reglage.getBoolean(Valeurs.VRAI)) { Robot.sourd = Robot.loin(r) || r.genre == Genre.ETOILES; try { Valeurs.tenir(b, x, v); } finally { Robot.sourd = false; } }
    }
    // ce qu'on lui a réglé : `quoi`, `seuil`, `sous`
    static int quoi(Regle r, Posee x) { return Math.clamp(x.reglage.getInt("quoi"), 0, r.genre.quois.size() - 1); }
    static int seuil(Regle r, Posee x) { Quoi q = r.genre.quois.get(quoi(r, x)); return x.reglage.contains("seuil") ? Math.clamp(x.reglage.getInt("seuil"), q.min, q.max) : q.seuil; }
    static boolean dessus(Regle r, Posee x) { return x.reglage.contains("sous") ? !x.reglage.getBoolean("sous") : r.genre.quois.get(quoi(r, x)).dessus; }
    /** Son seuil est-il passé ? Une fois passé, il faut revenir un peu plus loin pour qu'il lâche : une valeur qui hésite ne clignote pas. */
    static boolean passe(Regle r, Posee x, int v) { Quoi q = r.genre.quois.get(quoi(r, x)); int s = seuil(r, x), jeu = x.reglage.getBoolean(Valeurs.VRAI) && q.max - q.min >= 50 ? (q.max - q.min) / 50 : 0; return dessus(r, x) ? v >= s - jeu : v <= s + jeu; }

    // --- lire le monde -----------------------------------------------------------------------------------------------------------------------------------
    /** Ce qui arrête un rayon : lumière (caméra), laser (le verre et l'eau le laissent passer), son (la laine l'avale : pas d'écho). */
    enum Onde { VUE, LASER, SON }
    record Touche(double d, BlockState bloc, BlockPos pos, Entity qui) {}
    /** Le premier obstacle, bloc ou être vivant ; bloc et qui null : rien jusqu'à n. */
    static Touche rayon(ServerLevel l, Vec3 a, Vec3 vers, double n, Onde o, List<Entity> la) {
        Vec3 b = a.add(vers.scale(n)); Touche t = BlockGetter.traverseBlocks(a, b, l, (c, q) -> {
            if (!c.isLoaded(q)) return new Touche(a.distanceTo(Vec3.atCenterOf(q)), null, null, null); BlockState s = c.getBlockState(q); if (s.isAir()) return null; boolean liquide = !s.getFluidState().isEmpty() && (o != Onde.LASER || s.getFluidState().is(FluidTags.LAVA));
            if (o == Onde.LASER && !s.canOcclude() && (s.getBlock() instanceof TransparentBlock || s.getBlock() instanceof IronBarsBlock && !s.is(Blocks.IRON_BARS))) return null;
            VoxelShape f = s.getBlock() instanceof CadreBlock && c.getBlockEntity(q) instanceof CadreBE k ? k.forme(false) : s.getShape(c, q); BlockHitResult h = f.clip(a, b, q), g = liquide ? s.getFluidState().getShape(c, q).clip(a, b, q) : null; if (h == null || g != null && g.getLocation().distanceToSqr(a) < h.getLocation().distanceToSqr(a)) h = g;
            if (h != null && o == Onde.SON && Math.abs(Oeil.v(h.getDirection()).dot(vers)) < .5) return new Touche(n, null, null, null);   // il rase cette surface : l'écho part ailleurs
            return h == null ? null : new Touche(h.getLocation().distanceTo(a), s, q.immutable(), null);
        }, c -> new Touche(n, null, null, null));
        for (Entity e : la) { var h = e.getBoundingBox().clip(a, b); if (h.isPresent() && h.get().distanceTo(a) < t.d) t = new Touche(h.get().distanceTo(a), null, null, e); } return t;
    }
    private static boolean vivant(Entity e) { return e.isAlive() && !e.isSpectator() && e instanceof LivingEntity && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand); }
    private static List<Entity> autour(ServerLevel l, Vec3 v, double n) { PlateauBE k = Epreuve.en(l, v); return l.getEntities((Entity) null, new AABB(v, v).inflate(n), e -> vivant(e) && Epreuve.voit(k, e)); }
    /** Dans son champ (demi-angle dont voici le cosinus), à portée, et rien d'opaque entre les deux. */
    private static boolean voit(ServerLevel l, Oeil o, Entity e, double n, double cos) { Vec3 d = e.getBoundingBox().getCenter().subtract(o.ou); double k = d.length(); return k <= n && (k < .3 || d.dot(o.vers) >= cos * k && rayon(l, o.ou, d.scale(1 / k), k, Onde.LASER, List.of()).bloc == null); }
    private static boolean monstre(Entity e) { return e instanceof Enemy; }

    static Valeurs.Lecture lire(ServerLevel l, Oeil o, Regle r, int quoi, boolean ecran) {
        int n = r.portee; Quoi q = r.genre.quois.get(quoi); BlockPos ici = BlockPos.containing(o.ou);
        return switch (r.genre) {
            case DISTANCE -> { var la = autour(l, o.ou, n); int d = cm(rayon(l, o.ou, o.vers, n, Onde.LASER, la).d); yield new Valeurs.Lecture(d, pct(q, d), !ecran ? null : t -> image(t, .41, o, v -> { double k = rayon(l, o.ou, v, n, Onde.LASER, la).d / n; return k > .99 ? 0 : chaleur(1 - k); })); }
            case ULTRASONS -> {   // un cône de 15° : le premier écho gagne, et la laine ne répond pas
                var la = autour(l, o.ou, n); double m = n; for (double[] k : new double[][]{{0, 0}, {.13, 0}, {-.13, 0}, {0, .13}, {0, -.13}}) { var t = rayon(l, o.ou, o.rayon(k[0], k[1]), n, Onde.SON, la); if (t.bloc == null || !t.bloc.is(BlockTags.WOOL) && !t.bloc.is(BlockTags.WOOL_CARPETS)) m = Math.min(m, t.d); }
                yield new Valeurs.Lecture(cm(m), pct(q, cm(m)));
            }
            case LIDAR -> {   // un tour complet autour de son dessus : il voit à plat, juste au-dessus de lui
                var la = autour(l, o.ou, n); double[] tour = new double[64]; Entity[] qui = new Entity[64]; double gens = n, mur = n;
                for (int i = 0; i < 64; i++) { double a = Math.PI * i / 32; var t = rayon(l, o.ou, o.droite.scale(Math.sin(a)).add(o.vers.scale(Math.cos(a))), n, Onde.LASER, la); tour[i] = t.d; qui[i] = t.qui; if (t.qui != null) gens = Math.min(gens, t.d); if (t.bloc != null) mur = Math.min(mur, t.d); }
                int d = cm(quoi == 0 ? gens : mur); yield new Valeurs.Lecture(d, pct(q, d), !ecran ? null : t -> carte(t, n, tour, qui));
            }
            case RADAR -> {   // 60° de chaque côté, à travers les murs ; quelqu'un d'immobile compte aussi, il respire
                int k = 0; double d = n; for (Entity e : autour(l, o.ou, n)) { Vec3 v = e.getBoundingBox().getCenter().subtract(o.ou); double m = v.length(); if (m > n || m > .3 && v.dot(o.vers) < .5 * m || metal(l, o.ou, v, m)) continue; k++; d = Math.min(d, m); }
                int v = quoi == 0 ? k : cm(d); yield new Valeurs.Lecture(v, pct(q, v));
            }
            case CAMERA -> {
                int k = 0; if (quoi == 3) { for (Entity e : l.getEntities((Entity) null, new AABB(o.ou, o.ou).inflate(n), e -> e instanceof ItemEntity)) if (voit(l, o, e, n, .84)) k += ((ItemEntity) e).getItem().getCount(); }
                else for (Entity e : autour(l, o.ou, n)) if ((quoi == 0 ? e instanceof Player : !(e instanceof Player) && monstre(e) == (quoi == 2)) && voit(l, o, e, n, .84)) k++;
                List<Entity> la = ecran ? autour(l, o.ou, n) : List.of(); yield new Valeurs.Lecture(k, pct(q, k), !ecran ? null : t -> image(t, .65, o, v -> peau(l, rayon(l, o.ou, v, n, Onde.VUE, la))));
            }
            case THERMIQUE -> {
                var la = autour(l, o.ou, n); int air = degres(l, ici); int[] m = {-99}; byte[] im = image(8, .52, o, v -> { int c = chaud(l, rayon(l, o.ou, v, n, Onde.VUE, la), air); m[0] = Math.max(m[0], c); return chaleur(c <= 40 ? (c - air) / 60.0 : .5 + c / 1500.0); });
                yield new Valeurs.Lecture(m[0], m[0] <= 60 ? m[0] : 60 + m[0] / 30.0, !ecran ? null : t -> t == 8 ? im : grossir(im));
            }
            case MAGNETO -> { if (quoi == 1) { int c = cap(o); yield new Valeurs.Lecture(c, c / 3.6); } int f = fer(l, o.ou, n); yield new Valeurs.Lecture(f, f); }
            case AIR -> { int v = switch (quoi) { case 0 -> degres(l, ici); case 1 -> l.isRainingAt(ici.above()) ? 100 : Math.round(100 * Math.clamp(l.getBiome(ici).value().getModifiedClimateSettings().downfall(), 0, 1)); case 2 -> gaz(l, o.ou, ici, n); default -> ici.getY(); }; yield new Valeurs.Lecture(v, pct(q, v)); }
            case LUMIERE -> { BlockPos p = ici; PlateauBE k = Epreuve.en(l, o.ou); int v = k != null ? k.nuit() ? 0 : 15 : Math.max(0, l.getBrightness(LightLayer.SKY, p) - l.getSkyDarken()); if (quoi == 1) v = Math.max(v, l.getBrightness(LightLayer.BLOCK, p)); if (!l.dimensionType().hasSkyLight() && quoi == 0) v = 0; yield new Valeurs.Lecture(v, v / .15); }
            case ETOILES -> { int v = !ciel(l, o, ici) ? 0 : quoi == 0 ? 1 : cap(o); yield new Valeurs.Lecture(v, pct(q, v)); }
            case SOL -> { int v = champ(l, ici, n, quoi == 1); yield new Valeurs.Lecture(v, v); }
        };
    }
    private static int cap(Oeil o) { return o.vers.y != 0 ? 0 : Math.floorMod(Math.round((float) Math.toDegrees(Math.atan2(o.vers.x, -o.vers.z))), 360); }
    /** Rien juste devant lui, et le noir derrière : l'espace, ou une nuit claire. */
    private static boolean ciel(ServerLevel l, Oeil o, BlockPos ici) { PlateauBE k = Epreuve.en(l, o.ou); if (k != null) return k.nuit(); return (Espace.est(l) || l.isNight() && !l.isRaining() && o.vers.y >= 0 && l.canSeeSky(ici)) && rayon(l, o.ou, o.vers, 3, Onde.VUE, List.of()).bloc == null; }
    static boolean etoiles(ServerLevel l, BlockPos b, Posee p) { Oeil o = Oeil.de(b, p.pose, false); return ciel(l, o, BlockPos.containing(o.ou)); }
    private static int cm(double m) { return (int) Math.round(100 * m); }
    private static double pct(Quoi q, int v) { return 100.0 * (v - q.min) / (q.max - q.min); }
    /** Le radar ne passe pas le métal. */
    private static boolean metal(ServerLevel l, Vec3 a, Vec3 v, double n) { for (double k = .25; k < n; k += .25) { BlockPos p = BlockPos.containing(a.add(v.scale(k / n))); if (l.isLoaded(p) && ferreux(l.getBlockState(p)) && l.getBlockState(p).canOcclude()) return true; } return false; }
    private static boolean ferreux(BlockState s) { return s.is(Blocks.IRON_BLOCK) || s.is(Blocks.RAW_IRON_BLOCK) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.ANVIL) || s.is(BlockTags.RAILS) || s.is(Blocks.HOPPER) || s.is(Blocks.CAULDRON) || s.is(Blocks.IRON_BARS) || s.is(Blocks.CHAIN) || s.is(Blocks.IRON_DOOR) || s.is(Blocks.IRON_TRAPDOOR) || s.is(Blocks.LODESTONE) || s.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE) || s.is(Blocks.BLAST_FURNACE) || s.is(Blocks.SMITHING_TABLE); }
    private static int fer(ServerLevel l, Vec3 a, int n) {
        double d = n + 1; for (BlockPos p : BlockPos.withinManhattan(BlockPos.containing(a), n, n, n)) { double k = Math.sqrt(p.distToCenterSqr(a)); if (k < d && l.isLoaded(p) && ferreux(l.getBlockState(p))) d = k; }
        for (Entity e : l.getEntities((Entity) null, new AABB(a, a).inflate(n), e -> e instanceof AbstractMinecart || e instanceof IronGolem || e instanceof LivingEntity v && !e.isSpectator() && java.util.stream.StreamSupport.stream(v.getAllSlots().spliterator(), false).anyMatch(Capteurs::enFer))) d = Math.min(d, e.getBoundingBox().getCenter().distanceTo(a));
        return (int) Math.round(100 * Math.clamp(1 - (d - .5) / (n + .5), 0, 1));
    }
    private static boolean enFer(ItemStack s) { return s.getItem() instanceof ArmorItem a && (a.getMaterial().is(ArmorMaterials.IRON) || a.getMaterial().is(ArmorMaterials.CHAIN)) || s.getItem() instanceof TieredItem t && t.getTier() == Tiers.IRON || s.is(Items.IRON_INGOT) || s.is(Items.SHIELD); }
    /** La température du lieu : son climat, un peu plus frais en hauteur (le jeu le compte) et la nuit sous le ciel. */
    static int degres(ServerLevel l, BlockPos p) { PlateauBE k = Epreuve.en(l, Vec3.atCenterOf(p)); if (k != null && k.degres() != null) return k.degres(); if (l.dimensionType().ultraWarm()) return 55; double c = Chaleur.climat(l, p); if (l.canSeeSky(p)) c -= l.isNight() ? 6 : 0; if (l.isRainingAt(p)) c -= 3; return (int) Math.round(Math.clamp(c, -30, 55)); }
    /** Dehors, 420. Dedans, chacun qui respire et chaque feu en ajoute. */
    private static int gaz(ServerLevel l, Vec3 a, BlockPos p, int n) { if (l.canSeeSky(p)) return 420; int v = 420 + 350 * autour(l, a, n).size(); for (BlockPos q : BlockPos.withinManhattan(p, n, 2, n)) if (l.isLoaded(q)) { BlockState s = l.getBlockState(q); if (s.is(BlockTags.FIRE) || (s.is(BlockTags.CAMPFIRES) || s.getBlock() instanceof AbstractFurnaceBlock) && s.getValue(BlockStateProperties.LIT)) v += 800; } return Math.min(v, 5000); }
    /** Le champ autour de la sonde : l'eau de sa terre labourée, ou ce qui y est mûr. Sans champ, rien n'a soif et rien n'est mûr. */
    private static int champ(ServerLevel l, BlockPos p, int n, boolean mur) {
        int k = 0, v = 0; for (BlockPos q : BlockPos.betweenClosed(p.offset(-n, -2, -n), p.offset(n, 1, n))) { if (!l.isLoaded(q)) continue; BlockState s = l.getBlockState(q);
            if (!mur && s.getBlock() instanceof FarmBlock) { k++; v += s.getValue(FarmBlock.MOISTURE) * 100 / FarmBlock.MAX_MOISTURE; } else if (mur && s.getBlock() instanceof CropBlock c) { k++; if (c.isMaxAge(s)) v += 100; } }
        return k == 0 ? mur ? 0 : 100 : v / k;
    }
    private static int chaud(ServerLevel l, Touche t, int air) {
        if (t.qui != null) return t.qui instanceof Blaze || t.qui instanceof MagmaCube ? 400 : t.qui.isOnFire() ? 300 : t.qui.getType().is(EntityTypeTags.UNDEAD) || t.qui instanceof IronGolem ? air : 37; if (t.bloc == null) return air; BlockState s = t.bloc;
        if (s.getFluidState().is(FluidTags.LAVA)) return 1100; if (s.is(BlockTags.FIRE)) return 800; if (s.is(Blocks.MAGMA_BLOCK)) return 200; boolean feu = s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT); if (s.is(BlockTags.CAMPFIRES)) return feu ? 600 : air; if (s.getBlock() instanceof AbstractFurnaceBlock) return feu ? 150 : air; if (s.getBlock() instanceof TorchBlock) return 90; if (s.is(BlockTags.ICE)) return -5; if (s.is(BlockTags.SNOW)) return -1; return air;
    }

    // --- les images ------------------------------------------------------------------------------------------------------------------------------------------
    /** Un rayon par LED, dans un champ dont voici la tangente du demi-angle. Une matrice de 16 est rouge : une LED s'y allume si le point est clair. */
    private static byte[] image(int t, double champ, Oeil o, java.util.function.ToIntFunction<Vec3> point) {
        byte[] d = new byte[t * t]; for (int i = 0; i < d.length; i++) { int c = point.applyAsInt(o.rayon(((i % t + .5) / t * 2 - 1) * champ, (1 - (i / t + .5) / t * 2) * champ)); d[i] = (byte) (t == Dessin.COULEURS ? c : (c >> 4 & 3) + (c >> 2 & 3) * 2 + (c & 3) >= 4 + 2 * ((i + i / t) % 2) ? 0x30 : 0); } return d;
    }
    private static byte[] grossir(byte[] p) { byte[] d = new byte[256]; for (int i = 0; i < 256; i++) d[i] = (byte) (p[i / 32 * 8 + i % 16 / 2] >> 4 >= 2 ? 0x30 : 0); return d; }
    /** Du bleu au blanc, en passant par le rouge. */
    private static int chaleur(double k) { int[] c = {0x01, 0x02, 0x03, 0x12, 0x21, 0x30, 0x34, 0x38, 0x3D, 0x3F}; return c[(int) Math.clamp(k * c.length, 0, c.length - 1)]; }
    private static int peau(ServerLevel l, Touche t) {
        if (t.qui != null) return t.qui instanceof Player ? 0x3F : monstre(t.qui) ? 0x30 : 0x3C; if (t.bloc == null) return l.isDay() ? 0x07 : 0x01; int c = t.bloc.getMapColor(l, t.pos).col, r = 0; double k = t.bloc.getFluidState().isEmpty() ? .5 + .5 * l.getMaxLocalRawBrightness(t.pos.above()) / 15 : 1;
        for (int i = 16; i >= 0; i -= 8) r = r << 2 | (int) Math.clamp(Math.round((c >> i & 255) * k / 85), 0, 3); return r;
    }
    /** Vu de dessus, lui au milieu : les murs en bleu, les vivants en rouge. */
    private static byte[] carte(int t, int n, double[] tour, Entity[] qui) {
        byte[] d = new byte[t * t]; for (int i = 0; i < 64; i++) { if (tour[i] >= n - .01) continue; double a = Math.PI * i / 32, k = tour[i] / n * t / 2; int x = (int) Math.clamp(t / 2.0 + Math.sin(a) * k, 0, t - 1), y = (int) Math.clamp(t / 2.0 - Math.cos(a) * k, 0, t - 1); if (d[y * t + x] != 0x30) d[y * t + x] = (byte) (qui[i] != null || t != Dessin.COULEURS ? 0x30 : 0x07); }
        int m = t / 2; d[m * t + m] = (byte) (t == Dessin.COULEURS ? 0x3F : 0x30); return d;
    }

    // --- le régler ----------------------------------------------------------------------------------------------------------------------------------------------
    static String texte(Regle r, Posee x) { Quoi q = r.genre.quois.get(quoi(r, x)); String n = q.nom; int k = n.indexOf('('); String u = k > 0 ? n.substring(k + 1, n.length() - 1) : r.genre.unite; return x.reglage.contains(Valeurs.VAL) ? x.reglage.getInt(Valeurs.VAL) + (u.isEmpty() ? "" : " " + u) : "…"; }
    static void ouvrir(ServerPlayer j, BlockPos p, Posee x, boolean ouvre) { Regle r = Valeurs.capteur(x.pose.id()); if (r != null && j.level().getBlockEntity(p) instanceof CadreBE) PacketDistributor.sendToPlayer(j, vue((CadreBE) j.level().getBlockEntity(p), p, x, r, ouvre)); }
    static Reseau.CapteurVu vue(CadreBE b, BlockPos p, Posee x, Regle r, boolean ouvre) { Quoi q = r.genre.quois.get(quoi(r, x)); return new Reseau.CapteurVu(ouvre, p, x.pose, r.genre.quois.stream().map(Quoi::nom).toList(), quoi(r, x), texte(r, x), x.reglage.getInt(Valeurs.VAL), seuil(r, x), q.min, q.max, dessus(r, x), x.reglage.getBoolean(Valeurs.VRAI), Valeurs.sources(b, x), Valeurs.tous(b, x)); }
    /** quoi -1 : relire seulement. Changer ce qu'il mesure remet son seuil de départ. */
    static void geste(ServerPlayer j, Reseau.CapteurGeste g) {
        var l = j.serverLevel(); if (!l.isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 2) || !(l.getBlockEntity(g.pos()) instanceof CadreBE b)) return; Posee x = b.trouver(g.pose()); Regle r = x == null ? null : Valeurs.capteur(x.pose.id()); if (r == null) return;
        if (g.quoi() >= 0 && g.quoi() < r.genre.quois.size() && j.mayBuild() && l.mayInteract(j, g.pos())) {
            Quoi q = r.genre.quois.get(g.quoi()); if (g.quoi() != quoi(r, x)) { x.reglage.putInt("quoi", g.quoi()); x.reglage.remove("seuil"); x.reglage.remove("sous"); } else { x.reglage.putInt("seuil", Math.clamp(g.seuil(), q.min, q.max)); x.reglage.putBoolean("sous", !g.dessus()); }
            b.setChanged(); mesurer(l, b, x, r); if (b.trouver(x.pose) != x) return;
        }
        if (g.quoi() == -2 && j.mayBuild() && l.mayInteract(j, g.pos())) { Valeurs.tous(b, x, g.dessus()); if (b.trouver(x.pose) != x) return; }
        ouvrir(j, g.pos(), x, false);
    }
    /** Le nom d'une pièce qu'on regarde dit aussi ce qu'elle mesure, ou où elle en est. */
    static void lire(ServerPlayer j, Reseau.Lire g) { var l = j.serverLevel(); if (!l.isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 16) || !(l.getBlockEntity(g.pos()) instanceof CadreBE b) || !(b.trouver(g.pose()) instanceof Posee x)) return; Regle r = Valeurs.capteur(x.pose.id()); var c = Commandes.genre(x.pose.id()); if (r != null || c != null) PacketDistributor.sendToPlayer(j, new Reseau.Lu(g.pos(), g.pose(), c != null ? Commandes.texte(x) : texte(r, x), c != null && c.roule())); }

    // --- dans un cubion sur tuyau ------------------------------------------------------------------------------------------------------------------------------
    /** Son seuil passe : il s'arrête. Il lâche : il repart comme avant. */
    static void rouler(CubionTuyau c) {
        if ((c.tickCount + c.getId()) % RYTHME != 0) return; boolean un = false, v = false, tous = false, tout = true; for (Posee x : c.contenu()) { Regle r = Valeurs.capteur(x.pose.id()); if (r == null) continue; un = true; var q = c.tournee(c.angle(1)).mul(Rot.q(x.pose.rot())); Vec3 d = v(q, 0, 0, -1), o = c.milieu(x.pose, c.angle(1)).add(d.scale(.03)); var n = lire((ServerLevel) c.level(), new Oeil(o, d, v(q, 1, 0, 0), v(q, 0, 1, 0)), r, quoi(r, x), false); boolean k = passe(r, x, n.v()); x.reglage.putBoolean(Valeurs.VRAI, k); v |= k; tout &= k; tous |= x.reglage.getBoolean(Valeurs.TOUS); }
        if (un) c.obstacle(tous ? tout : v);
    }
    private static Vec3 v(org.joml.Quaternionf q, float x, float y, float z) { var r = q.transform(new org.joml.Vector3f(x, y, z)); return new Vec3(r.x, r.y, r.z); }
    private Capteurs() {}
}
