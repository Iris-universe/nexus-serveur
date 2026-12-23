package nexus;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;

/**
 * Des blocs passent d'une dimension A à une dimension B (le même endroit, décalé de `d`), avec ce qu'ils contiennent, leurs câbles et ce qui est posé dessus : tout, ou rien.
 *   N.nbt    écrit sur le disque AVANT de toucher au monde : l'état d'avant (la sauvegarde) et l'état voulu, des deux côtés
 *   N.fait   renommé quand les deux mondes sont eux aussi sur le disque ; il sert à annuler
 * Un plantage au milieu : au démarrage, tout N.nbt est refait en entier. Les deux endroits sont fermés à clé pendant ce temps, donc refaire ne copie rien.
 */
final class Deplacement {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final int POSER = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    /** Millisecondes par tour de jeu, sauvegardes gardées pour annuler, distance de l'onde en un tour. */
    static final int MS = 12, GARDES = 30; static final float VITESSE = .5f;

    /** Ce qu'on veut en `p` (dans A). sens 1 : ce qui y est part en B ; -1 : ce qui est en B vient là ; 0 : rien ne bouge. `reste` : ce qu'il y a ensuite en A (sens 0 et 1). */
    record Trait(BlockPos p, int sens, BlockState reste, CompoundTag be) {}
    private record Ecrit(BlockPos p, BlockState avant, BlockState apres, CompoundTag be) {}
    record Bouge(UUID vieux, UUID neuf, boolean versB, CompoundTag nbt) {}
    private record Machine(BlockPos p, int n, boolean enB, String genre, double energie, boolean coupe, boolean signal, CompoundTag portail, /** Ce que la pièce donne, garde et reprend au plus. */ int[] cotes) {}
    private record Cable(boolean enB, Borne p, Borne q) {}

    private static MinecraftServer serveur; private static Path dossier; private static long dernier;
    private static final List<Deplacement> EN_COURS = new ArrayList<>();
    private record Attente(BooleanSupplier pret, Runnable fait) {}
    private static final List<Attente> ATTENTES = new ArrayList<>();

    final long n; final String titre, par; final ServerLevel a, b; final BlockPos d, centre; final boolean garder; final long quand;
    private final List<Ecrit> ea = new ArrayList<>(), eb = new ArrayList<>(); private final List<Bouge> bouges = new ArrayList<>(); private final List<Machine> machines = new ArrayList<>(); private final List<Cable> cables = new ArrayList<>();
    private BoundingBox ba, bb; private int ia, ib; private float front; private boolean lance; Runnable ensuite;

    private Deplacement(long n, String titre, String par, ServerLevel a, ServerLevel b, BlockPos d, BlockPos centre, boolean garder, long quand) { this.n = n; this.titre = titre; this.par = par; this.a = a; this.b = b; this.d = d; this.centre = centre; this.garder = garder; this.quand = quand; }

    // --- vie du serveur ------------------------------------------------------------------------------------------------
    static Path dossier() { return dossier; }
    static void demarrer(MinecraftServer s) {
        serveur = s; dossier = s.getWorldPath(LevelResource.ROOT).resolve("nexus_deplacements"); EN_COURS.clear(); ATTENTES.clear(); dernier = 0;
        try {
            Files.createDirectories(dossier); List<Path> l; try (var f = Files.list(dossier)) { l = f.sorted().toList(); }
            for (Path p : l) {
                String k = p.getFileName().toString(); if (!k.matches("\\d+\\.(nbt|fait)")) continue; dernier = Math.max(dernier, Long.parseLong(k.substring(0, k.indexOf('.'))));
                if (!k.endsWith(".nbt")) continue; Deplacement x = lire(p); if (x == null) { JOURNAL.error("{} : une dimension manque, il attend dans son dossier", p); continue; }
                JOURNAL.info("« {} » n'était pas fini : il est refait en entier", x.titre); EN_COURS.add(x);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        Places.lire();
    }
    static void arreter() { EN_COURS.clear(); ATTENTES.clear(); }
    static void tour() {
        if (!ATTENTES.isEmpty()) for (Attente x : List.copyOf(ATTENTES)) if (x.pret.getAsBoolean()) { ATTENTES.remove(x); x.fait.run(); }
        if (!EN_COURS.isEmpty()) for (Deplacement x : List.copyOf(EN_COURS)) x.avancer();
    }
    /** Quand c'est prêt (terrain chargé), le faire ; jamais de terrain chargé d'un coup. */
    static void quand(BooleanSupplier pret, Runnable fait) { if (ATTENTES.size() < 64) ATTENTES.add(new Attente(pret, fait)); }
    static boolean occupe() { return !EN_COURS.isEmpty(); }
    /** Cet endroit est en plein déplacement : personne n'y touche. */
    static boolean verrou(Level l, BlockPos p) { if (EN_COURS.isEmpty()) return false; for (Deplacement x : EN_COURS) if (x.a == l && x.ba != null && x.ba.isInside(p) || x.b == l && x.bb != null && x.bb.isInside(p)) return true; return false; }
    static boolean charge(ServerLevel l, BoundingBox z) {
        if (z == null) return true; boolean ok = true; var t = l.getChunkSource();
        for (int x = z.minX() >> 4; x <= z.maxX() >> 4; x++) for (int w = z.minZ() >> 4; w <= z.maxZ() >> 4; w++) { ChunkPos c = new ChunkPos(x, w); if (l.getGameTime() % 40 == 0 || t.getChunkNow(x, w) == null) t.addRegionTicket(TicketType.PORTAL, c, 2, c.getWorldPosition()); ok &= t.getChunkNow(x, w) != null && l.areEntitiesLoaded(c.toLong()); }
        return ok;
    }

    // --- prendre -------------------------------------------------------------------------------------------------------
    /** Tout est lu, puis écrit sur le disque, puis seulement commencé. Le terrain des deux côtés doit être chargé. null : rien n'est parti. */
    static Deplacement partir(String titre, String par, ServerLevel a, ServerLevel b, BlockPos d, BlockPos centre, List<Trait> traits, List<Entity> entites, boolean versB, boolean garder) {
        Deplacement x = new Deplacement(++dernier, titre, par, a, b, d, centre, garder, System.currentTimeMillis()); Set<BlockPos> quittent = new HashSet<>(), quittentB = new HashSet<>();
        for (Trait t : traits) if (t.sens != 0) { (t.sens > 0 ? quittent : quittentB).add(t.sens > 0 ? t.p : t.p.offset(d)); ServerLevel l = t.sens > 0 ? a : b; BlockPos p = t.sens > 0 ? t.p : t.p.offset(d); Portail.fermer(l, p); }
        for (Trait t : traits) {
            BlockPos q = t.p.offset(d); BlockState ca = a.getBlockState(t.p);
            if (t.sens == 0) { x.ea.add(new Ecrit(t.p, ca, t.reste, t.be)); continue; }
            BlockState cb = b.getBlockState(q);
            if (t.sens > 0) { x.ea.add(new Ecrit(t.p, ca, t.reste, t.be)); x.eb.add(new Ecrit(q, cb, ca, x.contenu(a, t.p))); x.machine(a, t.p, q, quittent, true); }
            else { x.ea.add(new Ecrit(t.p, ca, cb, x.contenu(b, q))); x.eb.add(new Ecrit(q, cb, Blocks.AIR.defaultBlockState(), null)); x.machine(b, q, t.p, quittentB, false); }
        }
        for (Entity e : entites) {
            e.ejectPassengers(); CompoundTag t = new CompoundTag(); if (!e.save(t)) continue; BlockPos v = versB ? d : BlockPos.ZERO.subtract(d); Vec3 o = e.position().add(v.getX(), v.getY(), v.getZ()); ListTag pos = new ListTag(); for (double k : new double[]{o.x, o.y, o.z}) pos.add(DoubleTag.valueOf(k)); t.put("Pos", pos);
            if (t.contains("TileX")) { t.putInt("TileX", t.getInt("TileX") + v.getX()); t.putInt("TileY", t.getInt("TileY") + v.getY()); t.putInt("TileZ", t.getInt("TileZ") + v.getZ()); }
            if (e instanceof CubionTuyau) t.putLong("ici", BlockPos.of(t.getLong("ici")).offset(v).asLong());
            UUID u = UUID.randomUUID(); t.putUUID("UUID", u); x.bouges.add(new Bouge(e.getUUID(), u, versB, t));
        }
        x.boites(); x.ranger();
        try { Voyage.ecrire(dossier.resolve(x.n + ".nbt"), octets(x.ecrire())); } catch (IOException e) { JOURNAL.error("« {} » : impossible d'écrire la sauvegarde, rien n'est parti", titre, e); return null; }
        x.vider(); EN_COURS.add(x); return x;
    }
    private CompoundTag contenu(ServerLevel l, BlockPos p) { BlockEntity e = l.getBlockEntity(p); return e == null ? null : e.saveWithId(l.registryAccess()); }
    /** Une machine garde son énergie et ses câbles ; un câble coupé au bord tombe, en objet, chez celle qui reste. */
    private void machine(ServerLevel l, BlockPos p, BlockPos q, Set<BlockPos> partent, boolean versB) {
        Courant c = Courant.de(l); c.aJour(l); for (Borne o : List.copyOf(c.ici(p))) machine(l, c, c.noeud(o), q, partent, versB);
    }
    private void machine(ServerLevel l, Courant c, Courant.Noeud m, BlockPos q, Set<BlockPos> partent, boolean versB) {
        BlockPos p = m.pos;
        machines.add(new Machine(q, m.lieu.n(), versB, m.genre.name(), Courant.maintenant(m, l.getGameTime()), m.coupe, m.signal, m.portail == null ? new CompoundTag() : m.portail.ecrire(), new int[]{m.produit, m.garde, m.reprend})); int coupes = 0;
        for (Borne v : m.cables) if (!partent.contains(v.pos())) coupes++; else if (v.pos().asLong() > p.asLong() || v.pos().equals(p) && v.n() > m.lieu.n()) cables.add(new Cable(versB, new Borne(q, m.lieu.n()), new Borne(v.pos().offset(q.subtract(p)), v.n())));
        if (coupes == 0) return; BlockPos chez = m.cables.stream().map(Borne::pos).filter(v -> !partent.contains(v)).findFirst().orElseThrow(); ItemEntity o = new ItemEntity(l, chez.getX() + .5, chez.getY() + 1, chez.getZ() + .5, new ItemStack(Registre.CABLE.get(), coupes)); CompoundTag t = new CompoundTag(); if (o.save(t)) bouges.add(new Bouge(new UUID(0, 0), o.getUUID(), !versB, t));
    }
    private void boites() { ba = boite(ea); bb = boite(eb); for (Bouge g : bouges) { var t = g.nbt.getList("Pos", Tag.TAG_DOUBLE); BlockPos p = BlockPos.containing(t.getDouble(0), t.getDouble(1), t.getDouble(2)); if (g.versB) bb = avec(bb, p); else ba = avec(ba, p); if (g.vieux.getMostSignificantBits() != 0) { if (g.versB) ba = avec(ba, p.subtract(d)); else bb = avec(bb, p.offset(d)); } } }
    private static BoundingBox avec(BoundingBox z, BlockPos p) { return z == null ? new BoundingBox(p) : BoundingBox.encapsulatingBoxes(List.of(z, new BoundingBox(p))).orElseThrow(); }
    private static BoundingBox boite(List<Ecrit> l) { return BoundingBox.encapsulatingPositions(l.stream().map(Ecrit::p).toList()).orElse(null); }
    BoundingBox arrivee() { return bb; }
    int partis() { int k = 0; for (Ecrit e : eb) if (!e.apres.isAir()) k++; return k; }
    private void ranger() { ea.sort(Comparator.comparingDouble(e -> e.p.distSqr(centre))); eb.sort(Comparator.comparingDouble(e -> e.p.subtract(d).distSqr(centre))); }
    /** Au même tour que la lecture : plus rien ne peut sortir d'un coffre, et ce qui était posé n'est plus là. */
    private void vider() {
        for (Bouge g : bouges) { Entity e = (g.versB ? a : b).getEntity(g.vieux); if (e != null) e.discard(); }
        for (int k = 0; k < 2; k++) { ServerLevel l = k == 0 ? a : b; for (Ecrit e : k == 0 ? ea : eb) if (e.avant.hasBlockEntity() && l.getBlockEntity(e.p) instanceof Container c && !(e.apres == e.avant)) c.clearContent(); }
        for (ServerLevel l : a == b ? Set.of(a) : Set.of(a, b)) for (ServerPlayer j : l.players()) if (j.containerMenu != j.inventoryMenu && (verrou(l, j.blockPosition()) || ba != null && l == a && loin(ba, j) < 100 || bb != null && l == b && loin(bb, j) < 100)) j.closeContainer();
        lance = true;
    }
    private static double loin(BoundingBox z, Entity e) { return AABB.of(z).distanceToSqr(e.position()); }

    // --- faire ---------------------------------------------------------------------------------------------------------
    private void avancer() {
        if (!charge(a, ba) || !charge(b, bb)) return; if (!lance) vider();
        long fin = System.nanoTime() + MS * 1_000_000L; front += VITESSE; double f = (double) front * front; int total = Math.max(1, ea.size());
        while (ia < ea.size() && ea.get(ia).p.distSqr(centre) <= f && System.nanoTime() < fin) poser(a, ea.get(ia++));
        if (ia < ea.size() && ea.get(ia).p.distSqr(centre) <= f) front -= VITESSE;   // en retard : l'onde attend
        while (ib < eb.size() && ib <= (long) eb.size() * ia / total && System.nanoTime() < fin + 6_000_000L) poser(b, eb.get(ib++));
        calmer(); if (ba != null) for (ServerPlayer j : a.players()) if (loin(ba, j) < 4) j.resetFallDistance();
        if (ia >= ea.size() && ib >= eb.size()) finir();
    }
    private void calmer() { if (ba != null) { a.getBlockTicks().clearArea(plus(ba)); a.getFluidTicks().clearArea(plus(ba)); } if (bb != null) { b.getBlockTicks().clearArea(plus(bb)); b.getFluidTicks().clearArea(plus(bb)); } }
    private static BoundingBox plus(BoundingBox z) { return z.inflatedBy(1); }
    private static void poser(ServerLevel l, Ecrit e) {
        Courant.de(l).enlever(e.p);   // ses câbles voyagent à part
        l.removeBlockEntity(e.p); l.setBlock(e.p, e.apres, POSER);
        if (e.apres.hasBlockEntity() && e.be != null) { BlockEntity n = BlockEntity.loadStatic(e.p, e.apres, e.be, l.registryAccess()); if (n != null) l.setBlockEntity(n); }
    }
    /** D'un coup : pour un seul bloc. */
    Deplacement tout() { while (ia < ea.size()) poser(a, ea.get(ia++)); while (ib < eb.size()) poser(b, eb.get(ib++)); finir(); return this; }
    private void finir() {
        // les machines, leur énergie et leurs câbles
        for (Machine m : machines) { ServerLevel l = m.enB ? b : a; if (m.genre.equals("PASSAGE")) { Portail.demenager(l, m.p, m.energie, m.portail); continue; } var bloc = l.getBlockState(m.p).getBlock(); Courant.Genre genre = bloc instanceof ElecBlock e ? e.genre : bloc instanceof CadreBlock ? m.n > 0 ? Courant.Genre.valueOf(m.genre) : Courant.Genre.CADRE : null; if (genre == null || !genre.name().equals(m.genre)) continue; Courant c = Courant.de(l); var k = c.poser(new Borne(m.p, m.n), genre); if (m.cotes.length == 3) { k.produit = m.cotes[0]; k.garde = m.cotes[1]; k.reprend = m.cotes[2]; } k.energie = m.energie; k.coupe = m.coupe; k.signal = m.signal; if (k.portail != null) { k.portail.lire(m.portail); } c.toucher(k); }
        for (Cable k : cables) Courant.de(k.enB ? b : a).relier(k.p, k.q);
        for (Bouge g : bouges) { ServerLevel l = g.versB ? b : a, de = g.versB ? a : b; Entity vieux = de.getEntity(g.vieux); if (vieux != null) vieux.discard(); if (l.getEntity(g.neuf) != null) continue; Entity e = EntityType.loadEntityRecursive(g.nbt.copy(), l, z -> z); if (e == null || !l.addFreshEntity(e)) JOURNAL.error("« {} » : {} n'a pas pu être remis", titre, g.nbt); }
        // ce qui vient d'être posé se raccorde (barrières, vitres) ; rien ne tombe
        for (int k = 0; k < 2; k++) { ServerLevel l = k == 0 ? a : b; for (Ecrit e : k == 0 ? ea : eb) { if (l == a && !e.apres.isAir()) { BlockState s = Block.updateFromNeighbourShapes(e.apres, l, e.p); if (s != e.apres && s.is(e.apres.getBlock())) l.setBlock(e.p, s, POSER); } if (l.getBlockEntity(e.p) instanceof CadreBE c) c.rafraichir(); } }
        calmer();
        for (Ecrit e : ea) { if (!e.apres.getFluidState().isEmpty()) a.scheduleTick(e.p, e.apres.getFluidState().getType(), 5); if (!e.avant.getFluidState().isEmpty() && e.apres.getFluidState().isEmpty()) for (Direction z : Direction.values()) { var q = e.p.relative(z); var w = a.getFluidState(q); if (!w.isEmpty()) a.scheduleTick(q, w.getType(), 5); } }
        if (ba != null) for (LivingEntity e : a.getEntitiesOfClass(LivingEntity.class, AABB.of(ba))) degager(a, e);
        graver(); EN_COURS.remove(this);
        try { Path p = dossier.resolve(n + ".nbt"); if (garder) { Files.move(p, dossier.resolve(n + ".fait"), StandardCopyOption.REPLACE_EXISTING); vieux(); } else Files.deleteIfExists(p); } catch (IOException e) { JOURNAL.error("« {} » est fini, mais son fichier reste", titre, e); }
        if (ensuite != null) ensuite.run();
    }
    /** Personne ne reste dans la pierre revenue. */
    private static void degager(ServerLevel l, LivingEntity e) { if (l.noBlockCollision(e, e.getBoundingBox().deflate(.1))) return; for (int y = e.getBlockY(); y < l.getMaxBuildHeight(); y++) { double dy = y - e.getY(); if (l.noBlockCollision(e, e.getBoundingBox().move(0, dy, 0))) { e.teleportTo(e.getX(), y, e.getZ()); e.resetFallDistance(); return; } } }
    /** Les deux endroits, les objets posés, l'électricité et les sacs sont sur le disque : à partir d'ici, plus rien à refaire. */
    private void graver() {
        for (int k = 0; k < 2; k++) {
            ServerLevel l = k == 0 ? a : b; BoundingBox z = k == 0 ? ba : bb; if (z == null) continue; var m = l.getChunkSource().chunkMap;
            for (int x = z.minX() >> 4; x <= z.maxX() >> 4; x++) for (int w = z.minZ() >> 4; w <= z.maxZ() >> 4; w++) { LevelChunk c = l.getChunkSource().getChunkNow(x, w); if (c != null) m.save(c); }
            m.flushWorker(); if (!bouges.isEmpty()) l.entityManager.saveAll(); if (!machines.isEmpty()) l.getDataStorage().save();
        }
        serveur.getPlayerList().saveAll();
    }
    private static void vieux() throws IOException { List<Path> l; try (var f = Files.list(dossier)) { l = f.filter(p -> p.toString().endsWith(".fait")).sorted(Comparator.comparingLong(p -> numero(p))).toList(); } for (int i = 0; i < l.size() - GARDES; i++) Files.delete(l.get(i)); }
    private static long numero(Path p) { return Long.parseLong(p.getFileName().toString().replaceFirst("\\..*", "")); }

    // --- annuler -------------------------------------------------------------------------------------------------------
    /** Ce qui s'annule encore, du plus récent au plus ancien. */
    static List<Deplacement> faits() { List<Deplacement> r = new ArrayList<>(); try (var f = Files.list(dossier)) { for (Path p : f.filter(p -> p.toString().endsWith(".fait")).sorted(Comparator.comparingLong(p -> -numero(p))).toList()) { Deplacement x = lire(p); if (x != null) r.add(x); } } catch (IOException e) { JOURNAL.warn("journal", e); } return r; }
    /**
     * Le chemin inverse, avec ce qui est VRAIMENT là maintenant : un coffre vidé au Néant revient vide. Un bloc déjà pris là-bas, ou un endroit où l'on a rebâti ici, reste comme il est.
     * @return pourquoi non, ou null : c'est parti (`dire` donne la suite)
     */
    static String annuler(long n, String par, java.util.function.Consumer<String> dire) {
        Path p = dossier.resolve(n + ".fait"); if (!Files.exists(p)) return "Rien à annuler au numéro " + n; Deplacement x = lire(p); if (x == null) return "Une dimension manque"; if (occupe()) return "Un déplacement est en cours, attends qu'il finisse";
        quand(() -> charge(x.a, x.ba) && charge(x.b, x.bb), () -> {
            Map<BlockPos, Ecrit> la = new HashMap<>(); for (Ecrit e : x.eb) la.put(e.p, e); List<Trait> l = new ArrayList<>(); int laisses = 0;
            for (Ecrit e : x.ea) {
                Ecrit v = la.get(e.p.offset(x.d)); boolean ici = x.a.getBlockState(e.p).is(e.apres.getBlock()) || e.apres.isAir() && x.a.getBlockState(e.p).canBeReplaced();
                if (v == null || v.apres.isAir()) { if (ici) l.add(new Trait(e.p, 0, e.avant, null)); else laisses++; }
                else if (ici && x.b.getBlockState(v.p).is(v.apres.getBlock())) l.add(new Trait(e.p, -1, null, null)); else laisses++;
            }
            List<Entity> o = new ArrayList<>(); for (Bouge g : x.bouges) if (g.versB && g.vieux.getMostSignificantBits() != 0) { Entity e = x.b.getEntity(g.neuf); if (e != null) o.add(e); else laisses++; }
            int restent = laisses; if (l.isEmpty() && o.isEmpty()) { dire.accept("Il ne reste rien à ramener"); return; }
            Deplacement y = partir("annuler " + n, par, x.a, x.b, x.d, x.centre, l, o, false, false); if (y == null) { dire.accept("Impossible d'écrire la sauvegarde : rien n'a bougé"); return; }
            y.ensuite = () -> { try { if (restent == 0) Files.deleteIfExists(p); else Files.move(p, dossier.resolve(n + ".annule"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { JOURNAL.warn("journal", e); } if (restent == 0) Places.rendre(n); Envoi.noter(par + " annule le n° " + n + (restent > 0 ? ", " + restent + " laissés" : "")); dire.accept("Annulé" + (restent > 0 ? " : " + restent + " laissés où ils sont (déjà pris, ou place reprise)" : "")); };
        });
        return null;
    }

    // --- le fichier ----------------------------------------------------------------------------------------------------
    static byte[] octets(CompoundTag t) throws IOException { var o = new ByteArrayOutputStream(); NbtIo.writeCompressed(t, o); return o.toByteArray(); }
    private CompoundTag ecrire() {
        CompoundTag t = new CompoundTag(); Map<BlockState, Integer> pal = new LinkedHashMap<>(); t.putInt("v", 1); t.putLong("n", n); t.putString("titre", titre); t.putString("par", par); t.putLong("quand", quand); t.putBoolean("garder", garder); t.putString("a", Acces.nom(a)); t.putString("b", Acces.nom(b)); t.putLong("d", d.asLong()); t.putIntArray("dxyz", new int[]{d.getX(), d.getY(), d.getZ()}); t.putLong("centre", centre.asLong());
        t.put("ea", liste(ea, pal)); t.put("eb", liste(eb, pal)); ListTag p = new ListTag(); for (BlockState s : pal.keySet()) p.add(NbtUtils.writeBlockState(s)); t.put("palette", p);
        ListTag l = new ListTag(); for (Bouge g : bouges) { CompoundTag x = new CompoundTag(); x.putUUID("vieux", g.vieux); x.putUUID("neuf", g.neuf); x.putBoolean("versB", g.versB); x.put("nbt", g.nbt); l.add(x); } t.put("bouges", l);
        l = new ListTag(); for (Machine m : machines) { CompoundTag x = new CompoundTag(); x.putLong("p", m.p.asLong()); x.putBoolean("b", m.enB); x.putString("g", m.genre); x.putDouble("e", m.energie); x.putBoolean("o", m.coupe); x.putBoolean("r", m.signal); x.put("portail", m.portail); x.putInt("n", m.n); x.putIntArray("k", m.cotes); l.add(x); } t.put("machines", l);
        l = new ListTag(); for (Cable c : cables) { CompoundTag x = new CompoundTag(); x.putBoolean("b", c.enB); x.putLong("p", c.p.pos().asLong()); x.putLong("q", c.q.pos().asLong()); x.putInt("pn", c.p.n()); x.putInt("qn", c.q.n()); l.add(x); } t.put("cables", l); return t;
    }
    private static CompoundTag liste(List<Ecrit> l, Map<BlockState, Integer> pal) {
        CompoundTag t = new CompoundTag(); long[] p = new long[l.size()]; int[] av = new int[p.length], ap = new int[p.length]; ListTag be = new ListTag();
        for (int i = 0; i < p.length; i++) { Ecrit e = l.get(i); p[i] = e.p.asLong(); av[i] = pal.computeIfAbsent(e.avant, k -> pal.size()); ap[i] = pal.computeIfAbsent(e.apres, k -> pal.size()); if (e.be != null) { CompoundTag x = new CompoundTag(); x.putInt("i", i); x.put("t", e.be); be.add(x); } }
        t.putLongArray("p", p); t.putIntArray("avant", av); t.putIntArray("apres", ap); t.put("be", be); return t;
    }
    private static ServerLevel monde(String s) { ResourceLocation r = ResourceLocation.tryParse(s); return r == null ? null : serveur.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, r)); }
    private static Deplacement lire(Path f) {
        try {
            CompoundTag t = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()); ServerLevel a = monde(t.getString("a")), b = monde(t.getString("b")); if (a == null || b == null) return null; int[] v = t.getIntArray("dxyz");
            Deplacement x = new Deplacement(t.getLong("n"), t.getString("titre"), t.getString("par"), a, b, new BlockPos(v[0], v[1], v[2]), BlockPos.of(t.getLong("centre")), t.getBoolean("garder"), t.getLong("quand")); List<BlockState> pal = new ArrayList<>(); for (Tag s : t.getList("palette", Tag.TAG_COMPOUND)) pal.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) s));
            delire(t.getCompound("ea"), pal, x.ea); delire(t.getCompound("eb"), pal, x.eb);
            for (Tag g : t.getList("bouges", Tag.TAG_COMPOUND)) { CompoundTag z = (CompoundTag) g; x.bouges.add(new Bouge(z.getUUID("vieux"), z.getUUID("neuf"), z.getBoolean("versB"), z.getCompound("nbt"))); }
            for (Tag g : t.getList("machines", Tag.TAG_COMPOUND)) { CompoundTag z = (CompoundTag) g; x.machines.add(new Machine(BlockPos.of(z.getLong("p")), z.getInt("n"), z.getBoolean("b"), z.getString("g"), z.getDouble("e"), z.getBoolean("o"), z.getBoolean("r"), z.getCompound("portail"), z.getIntArray("k"))); }
            for (Tag g : t.getList("cables", Tag.TAG_COMPOUND)) { CompoundTag z = (CompoundTag) g; x.cables.add(new Cable(z.getBoolean("b"), new Borne(BlockPos.of(z.getLong("p")), z.getInt("pn")), new Borne(BlockPos.of(z.getLong("q")), z.getInt("qn")))); }
            x.boites(); return x;
        } catch (IOException | RuntimeException e) { JOURNAL.error("{} illisible, laissé tel quel", f, e); return null; }
    }
    private static void delire(CompoundTag t, List<BlockState> pal, List<Ecrit> l) { Map<Integer, CompoundTag> be = new HashMap<>(); for (Tag x : t.getList("be", Tag.TAG_COMPOUND)) be.put(((CompoundTag) x).getInt("i"), ((CompoundTag) x).getCompound("t")); long[] p = t.getLongArray("p"); int[] av = t.getIntArray("avant"), ap = t.getIntArray("apres"); for (int i = 0; i < p.length; i++) l.add(new Ecrit(BlockPos.of(p[i]), pal.get(av[i]), pal.get(ap[i]), be.get(i))); }

    // --- ce qui va ensemble --------------------------------------------------------------------------------------------
    /** L'autre moitié d'une porte, d'un lit, d'un grand coffre, d'un piston sorti, d'un poteau : jamais l'une sans l'autre. null : il est entier. */
    static BlockPos moitie(BlockGetter l, BlockPos p, BlockState s) {
        BlockPos q = null;
        if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) q = s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? p.above() : p.below();
        else if (s.getBlock() instanceof BedBlock) q = p.relative(BedBlock.getConnectedDirection(s));
        else if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) q = p.relative(ChestBlock.getConnectedDirection(s));
        else if (s.getBlock() instanceof net.minecraft.world.level.block.piston.PistonBaseBlock && s.getValue(BlockStateProperties.EXTENDED)) q = p.relative(s.getValue(BlockStateProperties.FACING));
        else if (s.getBlock() instanceof net.minecraft.world.level.block.piston.PistonHeadBlock) q = p.relative(s.getValue(BlockStateProperties.FACING).getOpposite());
        else if (PoteauHaut.poteau(s) && l.getBlockState(p.above()).getBlock() instanceof PoteauHaut) q = p.above(); else if (s.getBlock() instanceof PoteauHaut) q = p.below();
        if (q == null) return null; Block o = l.getBlockState(q).getBlock(); return o == s.getBlock() || o instanceof net.minecraft.world.level.block.piston.PistonHeadBlock || o instanceof net.minecraft.world.level.block.piston.PistonBaseBlock || o instanceof PoteauHaut || PoteauHaut.poteau(l.getBlockState(q)) ? q : null;
    }

    /** Les zones gardées là-bas : personne n'est posé par-dessus, et leur nombre est borné. */
    static final class Places {
        record Place(long n, String dim, BoundingBox z, int blocs) {}
        private static final List<Place> L = new ArrayList<>();
        static void lire() { L.clear(); Path p = dossier.resolve("places.nbt"); if (Files.exists(p)) try { for (Tag g : NbtIo.readCompressed(p, NbtAccounter.unlimitedHeap()).getList("l", Tag.TAG_COMPOUND)) { CompoundTag t = (CompoundTag) g; int[] z = t.getIntArray("z"); L.add(new Place(t.getLong("n"), t.getString("dim"), new BoundingBox(z[0], z[1], z[2], z[3], z[4], z[5]), t.getInt("blocs"))); } } catch (IOException e) { throw new UncheckedIOException(e); } }
        private static void ecrire() { ListTag l = new ListTag(); for (Place p : L) { CompoundTag t = new CompoundTag(); t.putLong("n", p.n); t.putString("dim", p.dim); t.putIntArray("z", new int[]{p.z.minX(), p.z.minY(), p.z.minZ(), p.z.maxX(), p.z.maxY(), p.z.maxZ()}); t.putInt("blocs", p.blocs); l.add(t); } CompoundTag t = new CompoundTag(); t.put("l", l); try { Voyage.ecrire(dossier.resolve("places.nbt"), octets(t)); } catch (IOException e) { JOURNAL.error("places", e); } }
        static void garder(long n, ServerLevel l, BoundingBox z, int blocs) { L.add(new Place(n, Acces.nom(l), z, blocs)); ecrire(); }
        static void rendre(long n) { if (L.removeIf(p -> p.n == n)) ecrire(); }
        static boolean libre(ServerLevel l, BoundingBox z) { String d = Acces.nom(l); for (Place p : L) if (p.dim.equals(d) && p.z.inflatedBy(4).intersects(z)) return false; return true; }
        static int zones(ServerLevel l) { String d = Acces.nom(l); return (int) L.stream().filter(p -> p.dim.equals(d)).count(); }
        static int blocs(ServerLevel l) { String d = Acces.nom(l); return L.stream().filter(p -> p.dim.equals(d)).mapToInt(Place::blocs).sum(); }
        static Place de(long n) { for (Place p : L) if (p.n == n) return p; return null; }
    }
}
