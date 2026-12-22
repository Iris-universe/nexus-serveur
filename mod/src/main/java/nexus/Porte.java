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

/** Une porte vers une adresse. « simple » : elle reste. « tablette » : elle se referme, et ouvre son double à l'arrivée. */
public class Porte extends Entity {
    private static final EntityDataAccessor<String> SORTE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING), NOM = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> OUVERTE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN), VOIT = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN);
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
    static void oublier() { FERMEES.clear(); }
    /** `de` : l'univers qui le demande ; il ne ferme que les portes qui mènent chez lui. */
    static void fermerPaire(UUID p, String de) { long t = System.currentTimeMillis(); FERMEES.values().removeIf(x -> x.fin < t); if (FERMEES.size() < 4096) FERMEES.putIfAbsent(p, new Fermee(de, t + DUREE * 50L + 10_000)); }
    /** Dessin : grandit à l'ouverture. */
    public float taille, tailleAvant;

    public Porte(EntityType<? extends Porte> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SORTE, Acces.SIMPLE); b.define(NOM, ""); b.define(OUVERTE, true); b.define(VOIT, false); }
    public String sorte() { return entityData.get(SORTE); }
    public String destination() { return entityData.get(NOM); }
    public boolean ouverte() { return entityData.get(OUVERTE); }
    /** On voit l'autre monde dans l'anneau (Fenetre). */
    public boolean voit() { return entityData.get(VOIT); }
    public Adresse vers() { return vers; }

    /** null si l'accès est refusé : une porte simple dans le Néant ne s'allume pas. */
    static Porte ouvrir(ServerLevel l, Vec3 ou, float yaw, String sorte, Adresse vers) { return ouvrir(l, ou, yaw, sorte, vers, null, DUREE * 50L); }
    static Porte ouvrir(ServerLevel l, Vec3 ou, float yaw, String sorte, Adresse vers, UUID paire, long ms) {
        if (refus(l, sorte, vers) != null) return null;
        Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.moveTo(ou.x, ou.y, ou.z, yaw, 0);
        p.entityData.set(SORTE, sorte); p.entityData.set(NOM, Voisins.nom(vers)); if (sorte.equals(Acces.TABLETTE)) { p.paire = paire; p.fin = System.currentTimeMillis() + Math.clamp(ms, 0, DUREE * 50L); }
        if (!l.addFreshEntity(p)) return null;
        l.playSound(null, ou.x, ou.y, ou.z, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, .8f, 1.4f); return p;
    }
    /** La porte et son double à l'arrivée, pour pouvoir revenir. */
    static Porte ouvrirPaire(ServerLevel l, Vec3 ou, float yaw, Adresse vers, Adresse retour) {
        UUID n = UUID.randomUUID(); Porte p = ouvrir(l, ou, yaw, Acces.TABLETTE, vers, n, DUREE * 50L); if (p == null) return null;
        if (!vers.ici()) Voisins.doubler(vers, retour, n, p.fin); else { ServerLevel w = l.getServer().getLevel(vers.cle()); ouvrir(w, derriere(arrivee(w, vers)), 0, Acces.TABLETTE, retour, n, DUREE * 50L); } return p;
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
    static Vec3 arrivee(ServerLevel l, Adresse a) { return a.y() <= Adresse.SURFACE + 1 ? surface(l, a.x(), a.z()) : new Vec3(a.x(), Mth.clamp(a.y(), l.getMinBuildHeight(), l.getMaxBuildHeight()), a.z()); }

    /** Le double d'une porte est un pas derrière l'arrivée : on ne repart pas en arrivant. */
    static Vec3 derriere(Vec3 v) { return v.add(0, 0, -1.6); }
    static Vec3 devant(Vec3 v) { return v.add(0, 0, 1.2); }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) { tailleAvant = taille; taille += ((ouverte() ? 1 : .25f) - taille) * .18f; return; }
        ServerLevel l = (ServerLevel) level();
        Fermee dit = paire == null ? null : FERMEES.get(paire); if (vers == null || fin > 0 && System.currentTimeMillis() >= fin || dit != null && (dit.de.isEmpty() || dit.de.equals(vers.univers()))) { eteindre(); return; }
        if (tickCount % 40 == 1) { boolean o = refus(l, sorte(), vers) == null; if (o != ouverte()) entityData.set(OUVERTE, o); }
        // vers une autre machine : ses pièces se préparent chez ceux qui sont près
        if (!vers.ici() && tickCount % 100 == 1 && ouverte()) for (ServerPlayer j : l.players()) if (j.distanceToSqr(this) < 1024 && prets.add(j.getUUID())) Voisins.preparer(vers, m -> { if (!j.hasDisconnected() && j.connection.hasChannel(Reseau.Preparer.T)) m.forEach((k, b) -> net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Reseau.Preparer(k, b))); });
        if (miroir != null) miroir.tour(l.getServer());
        if (Fenetre.POSSIBLE && tickCount % 10 == 5) regarder(l);
        if (!ouverte()) return;
        for (Entity e : l.getEntities(this, getBoundingBox(), x -> !(x instanceof Porte) && !x.isPassenger() && x.isAlive())) {
            if (e.isOnPortalCooldown()) { e.setPortalCooldown(); continue; }     // il vient d'arriver : il doit d'abord s'écarter
            if (e instanceof ItemEntity || e instanceof Mob || e instanceof Player || e.getControllingPassenger() instanceof Player) passer(l, e);
        }
    }
    private void regarder(ServerLevel l) {
        boolean la = !fenetres.isEmpty() && fenetres.stream().noneMatch(Entity::isRemoved), pres = ouverte() && l.hasNearbyAlivePlayer(getX(), getY(), getZ(), la ? Fenetre.LOIN : Fenetre.PRES);
        if (pres && !vers.ici() && miroir == null) miroir = Miroir.ouvrir(vers); if (!pres && miroir != null) { miroir.fermer(); miroir = null; }
        if (pres && !la) { Fenetre.fermer(fenetres); ServerLevel w = vers.ici() ? l.getServer().getLevel(vers.cle()) : miroir != null ? miroir.monde() : null; fenetres = w == null ? List.of() : Fenetre.ouvrir(l, this, w, vers.ici() ? arrivee(w, vers) : miroir.arrivee()); entityData.set(VOIT, !fenetres.isEmpty()); }
        else if (!pres && !fenetres.isEmpty()) { Fenetre.fermer(fenetres); fenetres = List.of(); entityData.set(VOIT, false); }
    }
    @Override public void remove(RemovalReason r) { super.remove(r); if (miroir != null) { miroir.fermer(); miroir = null; } Fenetre.fermer(fenetres); fenetres = List.of(); }
    private void passer(ServerLevel l, Entity e) {
        e.setPortalCooldown(40); bruit(l, position());
        if (!vers.ici()) { Voyage.partir(l, e, this); return; }
        ServerLevel la = l.getServer().getLevel(vers.cle()); if (la == null || refus(l, sorte(), vers) != null) return;
        Vec3 v = arrivee(la, vers), n = e.getDeltaMovement(); Entity a;
        if (la == l) { e.teleportTo(v.x, v.y, v.z); a = e; } else if (voit() && (a = Fenetre.passer(e, la, v)) != null) { } else a = Acces.passer(e, new DimensionTransition(la, v, n, e.getYRot(), e.getXRot(), DimensionTransition.DO_NOTHING));
        if (a != null) { if (la != l) a = Voyage.changer(la, a); a.setPortalCooldown(40); bruit(la, v); }
    }
    private static void bruit(ServerLevel l, Vec3 v) { l.playSound(null, v.x, v.y, v.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, .5f, 1.5f); }
    /** Fermée à la main : son double aussi, ici ou sur l'autre machine. */
    void fermer() { if (paire != null && vers != null) { fermerPaire(paire, ""); if (!vers.ici()) Voisins.fermerPaire(vers.univers(), paire, fin); } eteindre(); }
    private void eteindre() { level().playSound(null, getX(), getY(), getZ(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, .6f, 1.5f); discard(); }
    /** Clic gauche : une porte simple se reprend, celle d'une tablette se referme. */
    @Override public boolean hurt(DamageSource s, float f) {
        if (level().isClientSide || isRemoved()) return true;
        if (!(s.getEntity() instanceof Player j) || !j.mayBuild()) return false;
        if (sorte().equals(Acces.SIMPLE) && !j.hasInfiniteMaterials()) spawnAtLocation(new ItemStack(Registre.O_PORTE.get()));
        fermer(); return true;
    }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public Component getName() { return Component.literal(destination().isEmpty() ? "Porte" : destination()); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putString("sorte", sorte()); t.putString("nom", destination()); t.putLong("fin", fin); if (paire != null) t.putUUID("paire", paire); if (vers != null) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, vers).ifSuccess(x -> t.put("vers", x)); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { entityData.set(SORTE, t.getString("sorte").equals(Acces.TABLETTE) ? Acces.TABLETTE : Acces.SIMPLE); entityData.set(NOM, t.getString("nom")); fin = t.contains("fin") ? t.getLong("fin") : t.getInt("reste") > 0 ? System.currentTimeMillis() + t.getInt("reste") * 50L : 0; paire = t.hasUUID("paire") ? t.getUUID("paire") : null; vers = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().orElse(null); }
}
