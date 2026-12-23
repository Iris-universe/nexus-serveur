package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;

/**
 * Une porte et son double sont le même cadre, posé à deux endroits : même orientation, et chaque point de l'une répond au même point de l'autre.
 * Rien ne tourne donc au passage, et on ne voit jamais le double à travers la porte : il est exactement dedans.
 * « tablette » : elle se referme. « simple » : le portail électrique (Portail) ; la porte et son double suivent leur pupitre.
 */
public class Porte extends Entity {
    private static final EntityDataAccessor<String> SORTE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING), NOM = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> OUVERTE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN), GRANDE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN), FAIBLE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN), VOIT = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN);
    private Miroir miroir;
    private final Set<UUID> prets = new HashSet<>();
    private List<Entity> fenetres = List.of();
    /** Durée d'une porte de tablette : 60 s. */
    static final int DUREE = 1200;
    private Adresse vers;
    /** Une porte de tablette se ferme à cette heure (ms), même si personne n'est là pour la voir. 0 = elle reste. */
    private long fin;
    /** Le même numéro que son double : fermer l'une ferme l'autre. */
    private UUID paire;
    /** Paires fermées à la main : numéro → qui l'a dit (« » = ici) et jusqu'à quand s'en souvenir. Le double, chargé ou non, se retire à son premier tour. */
    private record Fermee(String de, long fin) {}
    private static final Map<UUID, Fermee> FERMEES = new java.util.concurrent.ConcurrentHashMap<>();
    static void oublier() { FERMEES.clear(); BAUX.clear(); }
    /** `de` : l'univers qui le demande ; il ne ferme que les portes qui mènent chez lui. */
    static void fermerPaire(UUID p, String de) { long t = System.currentTimeMillis(); FERMEES.values().removeIf(x -> x.fin < t); if (FERMEES.size() < 4096) FERMEES.putIfAbsent(p, new Fermee(de, t + DUREE * 50L + 10_000)); }
    /** Le pupitre qui la tient, et s'il est de ce côté-ci. null = porte de tablette, ou posée par une commande. */
    private BlockPos pupitre; private boolean origine, libre;
    /** Portails d'une autre machine : jusqu'à quand leur double tient sans nouvelles. */
    private static final Map<UUID, Long> BAUX = new java.util.concurrent.ConcurrentHashMap<>();
    /** Un portail dans son anneau : plus grand, et rond. */
    public boolean grande() { return entityData.get(GRANDE); }
    /** Le courant manque : elle vacille. */
    public boolean faible() { return entityData.get(FAIBLE); }
    public double milieu() { return grande() ? Portail.RAYON : Fenetre.MILIEU; }
    static Porte portail(ServerLevel l, Vec3 ou, float yaw, Adresse vers, UUID paire, BlockPos pupitre, boolean origine, long bail) {
        if (bail > 0) { long t = System.currentTimeMillis(); BAUX.values().removeIf(x -> x < t); if (BAUX.size() > 1024 || BAUX.put(paire, t + Math.min(bail, Portail.BAIL)) != null) return null; }
        if (l == null || refus(l, Acces.SIMPLE, vers) != null) { BAUX.remove(paire); return null; }
        Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.paire = paire; p.pupitre = pupitre; p.origine = origine;
        p.entityData.set(NOM, Voisins.nom(vers)); p.entityData.set(GRANDE, true); p.moveTo(ou.x, ou.y, ou.z, yaw, 0); return l.addFreshEntity(p) ? p : null;
    }
    private boolean finie(ServerLevel l) {
        if (origine) return !Portail.tient(l, pupitre, paire); if (vers.ici()) return !Portail.tient(l.getServer().getLevel(vers.cle()), pupitre, paire);
        return BAUX.getOrDefault(paire, 0L) < System.currentTimeMillis() && tickCount > 400;   // après un redémarrage, le voisin a le temps de redire qu'il tient
    }
    /** Large et mince, dans le plan de l'anneau. */
    @Override protected AABB makeBoundingBox() { if (!grande()) return super.makeBoundingBox(); boolean x = Math.abs(Mth.wrapDegrees(getYRot())) < 45 || Math.abs(Mth.wrapDegrees(getYRot())) > 135; double r = Portail.RAYON, e = .4; return new AABB(getX() - (x ? r : e), getY(), getZ() - (x ? e : r), getX() + (x ? r : e), getY() + 2 * r, getZ() + (x ? e : r)); }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> k) { super.onSyncedDataUpdated(k); if (GRANDE.equals(k)) setBoundingBox(makeBoundingBox()); }
    @Override public AABB getBoundingBoxForCulling() { return grande() ? new AABB(position(), position()).inflate(2, 0, 2).expandTowards(0, 3.4, 0) : super.getBoundingBoxForCulling(); }
    /** Dessin : grandit à l'ouverture. */
    public float taille, tailleAvant;

    public Porte(EntityType<? extends Porte> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SORTE, Acces.SIMPLE); b.define(NOM, ""); b.define(OUVERTE, true); b.define(VOIT, false); b.define(GRANDE, false); b.define(FAIBLE, false); }
    public String sorte() { return entityData.get(SORTE); }
    public String destination() { return entityData.get(NOM); }
    public boolean ouverte() { return entityData.get(OUVERTE); }
    /** On voit l'autre monde dans l'anneau (Fenetre). */
    public boolean voit() { return entityData.get(VOIT); }
    public Adresse vers() { return vers; }

    /** Un passage qui n'existe que le temps d'un envoi (Envoi) : jamais posé dans le monde. */
    static Porte passage(ServerLevel l, Vec3 ou, Adresse vers) { Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.entityData.set(SORTE, Acces.TABLETTE); p.setPos(ou); return p; }
    /** null si l'accès est refusé : une porte simple dans le Néant ne s'allume pas. */
    static Porte ouvrir(ServerLevel l, Vec3 ou, float yaw, String sorte, Adresse vers) { return ouvrir(l, ou, yaw, sorte, vers, null, DUREE * 50L); }
    static Porte ouvrir(ServerLevel l, Vec3 ou, float yaw, String sorte, Adresse vers, UUID paire, long ms) {
        if (refus(l, sorte, vers) != null) return null;
        Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.moveTo(ou.x, ou.y, ou.z, yaw, 0);
        p.libre = true; p.entityData.set(SORTE, sorte); p.entityData.set(NOM, Voisins.nom(vers)); if (sorte.equals(Acces.TABLETTE)) { p.paire = paire; p.fin = System.currentTimeMillis() + Math.clamp(ms, 0, DUREE * 50L); }
        if (!l.addFreshEntity(p)) return null;
        l.playSound(null, ou.x, ou.y, ou.z, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, .8f, 1.4f); return p;
    }
    /** La porte et son double à l'arrivée, pour pouvoir revenir. */
    static Porte ouvrirPaire(ServerLevel l, Vec3 ou, float yaw, Adresse vers) {
        Adresse retour = Adresse.ici(l, ou); UUID n = UUID.randomUUID(); Porte p = ouvrir(l, ou, yaw, Acces.TABLETTE, vers, n, DUREE * 50L); if (p == null) return null;
        if (!vers.ici()) Voisins.doubler(vers, retour, n, p.fin, yaw); else { ServerLevel w = l.getServer().getLevel(vers.cle()); ouvrir(w, arrivee(w, vers), yaw, Acces.TABLETTE, retour, n, DUREE * 50L); } return p;
    }
    /** La phrase à montrer, ou null si ça s'ouvre. L'arrivée contrôle encore de son côté. */
    static String refus(ServerLevel l, String sorte, Adresse vers) {
        if (!vers.bonne()) return "Cette adresse n'existe pas";
        if (!Acces.sortir(Acces.nom(l), sorte)) return "Rien ne s'allume ici : il faut la tablette";
        if (vers.ici()) { if (l.getServer().getLevel(vers.cle()) == null) return "Cette dimension n'existe pas"; if (!Acces.entre(Acces.nom(l), vers.dimension(), sorte)) return "Seule la tablette mène là-bas"; return null; }
        return Voisins.refus(vers, sorte);
    }
    static Vec3 surface(ServerLevel l, double x, double z) {
        BlockPos p = BlockPos.containing(x, 0, z); l.getChunk(p); int y = l.dimensionType().hasCeiling() ? sousPlafond(l, p) : l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
        if (y <= l.getMinBuildHeight()) y = Math.max(l.getMinBuildHeight() + 1, l.getSeaLevel()); return new Vec3(p.getX() + .5, y, p.getZ() + .5);
    }
    private static int sousPlafond(ServerLevel l, BlockPos p) { for (int y = l.getMinBuildHeight() + l.getLogicalHeight() - 6; y > l.getMinBuildHeight() + 2; y--) { BlockPos q = p.atY(y); if (l.getBlockState(q).isAir() && l.getBlockState(q.above()).isAir() && l.getBlockState(q.below()).blocksMotion()) return y; } return 64; }
    /** Toujours le même point pour la même adresse : c'est là qu'est le double, et là que la vue se cale. */
    static Vec3 arrivee(ServerLevel l, Adresse a) { return a.y() <= Adresse.SURFACE + 1 ? surface(l, a.x(), a.z()) : debout(l, new Vec3(a.x(), Mth.clamp(a.y(), l.getMinBuildHeight(), l.getMaxBuildHeight()), a.z())); }
    /** Une place où tenir debout : tel quel si c'est libre, sinon un peu plus haut (une pente, un mur). */
    static Vec3 debout(ServerLevel l, Vec3 v) {
        for (int k = 0; k <= 8; k++) { Vec3 w = k == 0 ? v : new Vec3(v.x, Math.floor(v.y) + k, v.z); if (libre(l, w)) return w; } return v;
    }
    static boolean libre(ServerLevel l, Vec3 v) { return l.noBlockCollision(null, new AABB(v.x - .3, v.y + .05, v.z - .3, v.x + .3, v.y + 1.8, v.z + .3)); }

    /** Un univers avec qui on ne partage rien n'a pas plus de quatre portes ici. Redire qu'une porte tient n'en ouvre pas une autre. */
    static boolean peuEncore(net.minecraft.server.MinecraftServer s, String univers, UUID paire) { if (paire != null && BAUX.containsKey(paire)) return true; int n = 0; for (ServerLevel l : s.getAllLevels()) for (Entity e : l.getAllEntities()) if (e instanceof Porte p && p.vers != null && p.vers.univers().equals(univers)) n++; return n < 4; }
    /** Une porte ouverte vers cet univers, tout près de là. */
    static boolean pres(ServerLevel l, Adresse a, String univers) { return !l.getEntitiesOfClass(Porte.class, AABB.ofSize(new Vec3(a.x(), a.y(), a.z()), 16, 16, 16), p -> p.vers != null && p.vers.univers().equals(univers)).isEmpty(); }
    /** Une porte entre cet univers et nous existe-t-elle vraiment là ? */
    static boolean tenue(UUID paire, ServerLevel l, Adresse a, String univers) { return BAUX.getOrDefault(paire, 0L) > System.currentTimeMillis() || l.hasChunkAt(BlockPos.containing(a.x(), 0, a.z())) && pres(l, new Adresse("", a.dimension(), a.x(), arrivee(l, a).y, a.z(), ""), univers); }
    UUID paire() { return paire; }
    static Vec3 devant(Vec3 v) { return v.add(0, 0, 1.2); }
    /** Vers où regarde la porte. */
    private Vec3 normale() { return Vec3.directionFromRotation(0, getYRot()); }
    /** De quel côté du cadre était chaque joueur proche au tour d'avant, et où. */
    private final Map<UUID, Vec3> avant = new HashMap<>();
    /** Un joueur passe quand il traverse le cadre, pas quand il le frôle. On le devance d'un ou deux tours : c'est le temps que met son jeu à l'apprendre. */
    private boolean traverse(ServerPlayer j) {
        Vec3 n = normale(), o = j.position().subtract(position()), a = avant.put(j.getUUID(), o); if (a == null) return getBoundingBox().intersects(j.getBoundingBox()); // apparu dedans
        Vec3 pas = o.subtract(a), bientot = o.add(pas.scale(1.5)); double d = a.dot(n), e = bientot.dot(n); if (d * e > 0 || d == 0 || pas.lengthSqr() < 1e-8) return false;
        Vec3 c = a.lerp(bientot, d / (d - e)); return Math.abs(c.x * -n.z + c.z * n.x) < (grande() ? 1.4 : .8) && c.y > -1.2 && c.y < (grande() ? 2.9 : 2.2);
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) { tailleAvant = taille; taille += ((ouverte() ? 1 : .25f) - taille) * .18f; return; }
        ServerLevel l = (ServerLevel) level();
        Fermee dit = paire == null ? null : FERMEES.get(paire); if (vers == null || fin > 0 && System.currentTimeMillis() >= fin || dit != null && (dit.de.isEmpty() || dit.de.equals(vers.univers())) || pupitre != null && finie(l)) { eteindre(); return; }
        if (pupitre == null && !libre && sorte().equals(Acces.SIMPLE)) { spawnAtLocation(new ItemStack(Registre.O_PORTE.get())); eteindre(); return; }   // une porte simple d'avant la 0.12 : rendue, à déballer
        if (pupitre != null && tickCount % 5 == 0) { boolean f = origine ? Portail.faiblit(l, pupitre) : vers.ici() && Portail.faiblit(l.getServer().getLevel(vers.cle()), pupitre); if (f != faible()) entityData.set(FAIBLE, f); }
        if (pupitre == null && tickCount == 2) Toile.porte(this);
        // redite par le voisin après un redémarrage : une seule reste
        if (pupitre != null && !origine && tickCount % 20 == 3 && l.getEntitiesOfClass(Porte.class, getBoundingBox(), x -> x != this && paire.equals(x.paire) && !x.origine && x.getId() < getId()).size() > 0) { discard(); return; }
        if (tickCount % 40 == 1) { boolean o = refus(l, sorte(), vers) == null; if (o != ouverte()) entityData.set(OUVERTE, o); }
        // vers une autre machine : ses pièces se préparent chez ceux qui sont près
        if (!vers.ici() && tickCount % 100 == 1 && ouverte()) for (ServerPlayer j : l.players()) if (j.distanceToSqr(this) < 1024 && prets.add(j.getUUID())) Voisins.preparer(vers, m -> { if (!j.hasDisconnected() && j.connection.hasChannel(Reseau.Preparer.T)) m.forEach((k, b) -> net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Reseau.Preparer(k, b))); });
        if (miroir != null) miroir.tour(l.getServer());
        if (Fenetre.POSSIBLE && tickCount % 10 == 5) regarder(l);
        if (!ouverte()) return;
        AABB pres = getBoundingBox().inflate(1.5); avant.keySet().removeIf(u -> !(l.getPlayerByUUID(u) instanceof Player j) || !pres.intersects(j.getBoundingBox()));
        for (ServerPlayer j : l.players().toArray(ServerPlayer[]::new)) {
            if (j.isPassenger() || j.isSpectator() || !j.isAlive() || !pres.intersects(j.getBoundingBox())) continue; boolean oui = traverse(j);
            if (j.isOnPortalCooldown()) { if (getBoundingBox().intersects(j.getBoundingBox())) j.setPortalCooldown(); continue; } if (oui) passer(l, j);
        }
        for (Entity e : l.getEntities(this, getBoundingBox(), x -> !(x instanceof Porte) && !(x instanceof Player) && !x.isPassenger() && x.isAlive())) {
            if (e.isOnPortalCooldown()) { e.setPortalCooldown(); continue; }     // il vient d'arriver : il doit d'abord s'écarter
            if (e instanceof ItemEntity || e instanceof Mob || e.getControllingPassenger() instanceof Player) passer(l, e);
        }
    }
    private void regarder(ServerLevel l) {
        boolean la = !fenetres.isEmpty() && fenetres.stream().noneMatch(Entity::isRemoved), pres = ouverte() && l.hasNearbyAlivePlayer(getX(), getY(), getZ(), la ? Fenetre.LOIN : Fenetre.PRES);
        if (pres && !vers.ici() && miroir == null) miroir = Miroir.ouvrir(vers); if (!pres && miroir != null) { miroir.fermer(); miroir = null; }
        if (pres && !la) { Fenetre.fermer(fenetres); ServerLevel w = vers.ici() ? l.getServer().getLevel(vers.cle()) : miroir != null ? miroir.monde() : null; fenetres = w == null ? List.of() : Fenetre.ouvrir(l, this, w, vers.ici() ? arrivee(w, vers) : miroir.arrivee()); entityData.set(VOIT, !fenetres.isEmpty()); }
        else if (!pres && !fenetres.isEmpty()) { Fenetre.fermer(fenetres); fenetres = List.of(); entityData.set(VOIT, false); }
    }
    @Override public void remove(RemovalReason r) { super.remove(r); if (!level().isClientSide && pupitre == null) Toile.changer(); if (miroir != null) { miroir.fermer(); miroir = null; } Fenetre.fermer(fenetres); fenetres = List.of(); }
    private void passer(ServerLevel l, Entity e) {
        e.setPortalCooldown(40); bruit(l, position());
        if (!vers.ici()) { Voyage.partir(l, e, this); return; }
        ServerLevel la = l.getServer().getLevel(vers.cle()); if (la == null || refus(l, sorte(), vers) != null) return;
        Vec3 v = sortie(la, e), n = e.getDeltaMovement(); Entity a;
        if (la == l) { e.teleportTo(v.x, v.y, v.z); a = e; } else if (voit() && (a = Fenetre.passer(e, la, v)) != null) { } else a = Acces.passer(e, new DimensionTransition(la, v, n, e.getYRot(), e.getXRot(), DimensionTransition.DO_NOTHING));
        if (a != null) { if (la != l) a = Voyage.changer(la, a); a.setPortalCooldown(40); bruit(la, v); }
    }
    /** Le même endroit par rapport au double ; un objet ou un mob ressort de l'autre côté du cadre. */
    private Vec3 sortie(ServerLevel la, Entity e) {
        Vec3 b = arrivee(la, vers), o = e.position().subtract(position()), n = normale();
        if (!(e instanceof Player)) { double d = o.dot(n), m = e.getDeltaMovement().dot(n); o = o.add(n.scale((Math.abs(m) > .01 ? Math.signum(m) : d > 0 ? -1 : 1) * .6 - d)); }
        if (o.y < 0) o = o.with(Direction.Axis.Y, 0); // venu d'un peu plus bas : jamais les pieds dans le sol
        Vec3 v = b.add(o); return la.noBlockCollision(null, e.getBoundingBox().move(v.subtract(e.position())).deflate(.05)) ? v : b;
    }
    private static void bruit(ServerLevel l, Vec3 v) { l.playSound(null, v.x, v.y, v.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, .5f, 1.5f); }
    /** Fermée à la main : son double aussi, ici ou sur l'autre machine. */
    void fermer() { if (pupitre != null) { if (origine) Portail.fermer((ServerLevel) level(), pupitre); else if (vers.ici()) Portail.fermer(level().getServer().getLevel(vers.cle()), pupitre); return; } if (paire != null && vers != null) { fermerPaire(paire, ""); if (!vers.ici()) Voisins.fermerPaire(vers.univers(), paire, fin); } eteindre(); }
    private void eteindre() { level().playSound(null, getX(), getY(), getZ(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, .6f, 1.5f); discard(); }
    /** Clic gauche : celle d'une tablette se referme. Un portail se ferme à son pupitre. */
    @Override public boolean hurt(DamageSource s, float f) {
        if (pupitre != null || grande()) return false; if (level().isClientSide || isRemoved()) return true;
        if (!(s.getEntity() instanceof Player j) || !j.mayBuild()) return false;
        fermer(); return true;
    }
    @Override public boolean isPickable() { return !isRemoved() && !grande(); }
    @Override public Component getName() { return Component.literal(destination().isEmpty() ? "Porte" : destination()); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putString("sorte", sorte()); t.putString("nom", destination()); t.putLong("fin", fin); t.putBoolean("libre", libre); if (pupitre != null) { t.putLong("pupitre", pupitre.asLong()); t.putBoolean("origine", origine); } if (paire != null) t.putUUID("paire", paire); if (vers != null) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, vers).ifSuccess(x -> t.put("vers", x)); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { entityData.set(SORTE, t.getString("sorte").equals(Acces.TABLETTE) ? Acces.TABLETTE : Acces.SIMPLE); entityData.set(NOM, t.getString("nom")); libre = t.getBoolean("libre"); pupitre = t.contains("pupitre") ? BlockPos.of(t.getLong("pupitre")) : null; origine = t.getBoolean("origine"); entityData.set(GRANDE, pupitre != null); fin = t.contains("fin") ? t.getLong("fin") : t.getInt("reste") > 0 ? System.currentTimeMillis() + t.getInt("reste") * 50L : 0; paire = t.hasUUID("paire") ? t.getUUID("paire") : null; vers = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().orElse(null); }
}
