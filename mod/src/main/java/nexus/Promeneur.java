package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/**
 * Le corps que Minecraft donne à Tic : une petite bête en blocs. L'univers entier est son nid, donc rien à poser.
 * Ce corps obéit au lieu (murs, marches, pesanteur, eau) et ne décide rien : où il va, quand il saute, quand il part, c'est Tic (son nid, à côté) qui le dit.
 * Tic n'est pas dedans : rien n'est écrit dans le monde, et si ce corps disparaît, il en reçoit un autre.
 */
public class Promeneur extends Entity {
    /** Marche en blocs par tour (2,2 m/s), saut, et ce que ce saut monte. */ static final double PAS = .11, SAUT = .42, HAUT = 1.25; static final int ENTEND = 16, SUIT = 24, PASSAGE = 18, SORTIE = 12;
    private int lx; private double cx, cy, cz; private float ca; /** Dessin : le balancement de ses pieds. */ public float pas, pasAvant, elan, elanAvant;
    public Promeneur(EntityType<? extends Promeneur> t, Level l) { super(t, l); blocksBuilding = false; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {} @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean hurt(DamageSource s, float n) { if (!level().isClientSide && this == corps && s.getEntity() != null) secousses++; return false; }
    @Override public boolean isPickable() { return true; } @Override public boolean isPushable() { return true; } @Override protected double getDefaultGravity() { return .08; } @Override public float maxUpStep() { return .6f; }
    @Override public boolean canUsePortal(boolean b) { return false; } @Override public boolean ignoreExplosion(net.minecraft.world.level.Explosion e) { return true; } @Override protected Entity.MovementEmission getMovementEmission() { return Entity.MovementEmission.SOUNDS; }
    @Override protected void playStepSound(BlockPos p, net.minecraft.world.level.block.state.BlockState b) { var s = b.getSoundType(level(), p, this); playSound(s.getStepSound(), s.getVolume() * .06f, s.getPitch() * 1.5f); }
    @Override public void lerpTo(double x, double y, double z, float a, float b, int n) { cx = x; cy = y; cz = z; ca = a; lx = 3; }
    @Override public void tick() {
        super.tick(); if (!level().isClientSide) { if (this != corps) { discard(); return; } if (seuil == null) marcher(); return; }
        if (lx > 0) { setPos(getX() + (cx - getX()) / lx, getY() + (cy - getY()) / lx, getZ() + (cz - getZ()) / lx); setYRot(net.minecraft.util.Mth.rotLerp(1f / lx, getYRot(), ca)); lx--; }
        pasAvant = pas; elanAvant = elan; double d = Math.hypot(getX() - xo, getZ() - zo); elan += ((float) Math.min(1, d / PAS) - elan) * .4f; pas += (float) d * 5;
    }
    /** Un pas dans la physique d'ici. */
    private void marcher() {
        if (level().getServer().getTickCount() - voulu > 50) Arrays.fill(veut, 0); double x = veut[0] / 100, z = veut[2] / 100, n = Math.hypot(x, z), y = veut[1] / 100; if (n > 1) { x /= n; z /= n; }
        if (n > .02) setYRot((float) Math.toDegrees(Math.atan2(-x, z))); Vec3 v = getDeltaMovement(); double g = getGravity(), vy = v.y - g; boolean vole = g < 1e-4; if (vole) vy = y * PAS; else if (isInWater() || isInLava()) vy = v.y * .8 + (y > .05 ? .04 : y < -.05 ? -.04 : isEyeInFluid(net.minecraft.tags.FluidTags.WATER) ? .02 : -.005); else if (onGround() && y > .05) vy = SAUT * Math.sqrt(y);
        // ce qui le pousse (un joueur, un piston) s'ajoute à ce qu'il veut et s'éteint tout seul
        Vec3 q = v.subtract(voulait); pousse = q.horizontalDistanceSqr() < 1e-3 ? Vec3.ZERO : new Vec3(q.x * .6, 0, q.z * .6); if (pousse.lengthSqr() > 4e-3) secousses++; voulait = new Vec3(x * PAS, 0, z * PAS);
        setDeltaMovement(voulait.add(pousse).add(0, Math.max(vy * (vole ? 1 : .98), -3), 0)); move(MoverType.SELF, getDeltaMovement()); hasImpulse = true;
    }
    private Vec3 voulait = Vec3.ZERO, pousse = Vec3.ZERO;

    // --- où il en est : un seul corps, tant que son nid dit qu'il se promène ici ---------------------------------------------------------------
    private static Promeneur corps; private static ServerLevel monde; private static Vec3 ou = Vec3.ZERO, avant = Vec3.ZERO; private static float tourne; private static boolean la; private static final double[] veut = new double[3]; private static int voulu, dit, fige, bruits, secousses; private static double sonne, secoue; private static Seuil seuil; private static final Random HASARD = new Random();
    /** Il passe une porte : son milieu, vers où elle regarde, depuis quand, et s'il s'en va. */ private record Seuil(ServerLevel l, Vec3 p, float yaw, int t0, boolean sort, Vec3 de) {}
    static void vider() { cacher(); monde = null; la = false; seuil = null; Arrays.fill(veut, 0); voulu = dit = fige = bruits = secousses = 0; sonne = secoue = 0; }
    private static void cacher() { if (corps != null) { var c = corps; corps = null; c.discard(); } }
    static boolean la() { return la; } static ServerLevel monde() { return monde; } static Vec3 ou() { return ou; } static int entite() { return corps == null || corps.isRemoved() ? -1 : corps.getId(); }
    private static Seuil vers(MinecraftServer s, Toile.Passage p, boolean sort) {
        if (p == null) return null; ServerLevel l = s.getLevel(p.monde()); if (l == null || !l.isPositionEntityTicking(BlockPos.containing(p.ici()))) return null; Porte q = null; for (Porte x : l.getEntitiesOfClass(Porte.class, AABB.ofSize(p.ici(), 6, 8, 6))) if (x.vers() != null && x.vers().univers().equals(p.univers()) && (q == null || x.distanceToSqr(p.ici()) < q.distanceToSqr(p.ici()))) q = x;
        if (q == null) return null; float y = q.getYRot(); Vec3 n = Vec3.directionFromRotation(0, y); Vec3 de = sort && l == monde && ou.distanceToSqr(q.position()) < 16 ? ou : null; if (de != null ? de.subtract(q.position()).dot(n) < 0 : !Porte.libre(l, q.position().add(n.scale(1.2)))) y += 180;
        return new Seuil(l, q.position(), y, s.getTickCount() + (sort ? 0 : SORTIE), sort, de); // l'autre bout l'a encore à l'image le temps qu'il entre : jamais deux corps à la fois
    }
    /** Il arrive : par sa porte, sinon d'un appareil, sinon près de quelqu'un, là où l'on tient debout. */
    static void arriver(MinecraftServer s, Toile.Passage p, ServerLevel l, Vec3 v) {
        la = true; Arrays.fill(veut, 0); dit = s.getTickCount(); fige = 0; seuil = vers(s, p, false); if (seuil != null) { monde = seuil.l; ou = seuil.p; } else if (p != null && s.getLevel(p.monde()) != null) { monde = s.getLevel(p.monde()); ou = debout(monde, p.ici()); } else if (l != null) { monde = l; ou = debout(l, v); } else placer(s); avant = ou; bruits = secousses = 0; sonne = secoue = 0;
    }
    /** Il s'en va : par la porte si c'est ailleurs, tout de suite s'il entre dans un appareil. */
    static void partir(MinecraftServer s, Toile.Passage p) { if (!la) return; la = false; Arrays.fill(veut, 0); seuil = vers(s, p, true); if (seuil == null) cacher(); }
    private static void placer(MinecraftServer s) {
        List<ServerPlayer> j = s.getPlayerList().getPlayers().stream().filter(x -> x.isAlive() && !x.isSpectator() && !Miroir.cache(Acces.nom(x.level()))).toList(); if (j.isEmpty()) { monde = s.overworld(); ou = debout(monde, monde.getSharedSpawnPos().getBottomCenter()); return; }
        ServerPlayer q = j.get(HASARD.nextInt(j.size())); monde = q.serverLevel(); ou = q.position(); for (int i = 0; i < 24; i++) { double a = HASARD.nextDouble() * Math.PI * 2, r = 6 + HASARD.nextDouble() * 8; Vec3 v = sol(monde, q.position().add(Math.cos(a) * r, 0, Math.sin(a) * r)); if (v != null) { ou = v; return; } }
    }
    private static boolean tient(ServerLevel l, Vec3 v) { return l.noBlockCollision(null, new AABB(v.x - .25, v.y + .02, v.z - .25, v.x + .25, v.y + .7, v.z + .25)); }
    private static Vec3 sol(ServerLevel l, Vec3 v) { for (int k = 4; k > -7; k--) { BlockPos p = BlockPos.containing(v.x, v.y + k, v.z); if (!l.isPositionEntityTicking(p)) return null; Vec3 w = Vec3.atBottomCenterOf(p); if (l.getBlockState(p.below()).isFaceSturdy(l, p.below(), Direction.UP) && l.getFluidState(p).isEmpty() && tient(l, w)) return w; } return null; }
    private static Vec3 debout(ServerLevel l, Vec3 v) { if (!l.isLoaded(BlockPos.containing(v)) || tient(l, v)) return v; for (int k = 1; k <= 3; k++) for (Direction d : Direction.values()) { Vec3 w = v.add(Vec3.atLowerCornerOf(d.getNormal()).scale(k * .5)); if (tient(l, w)) return w; } return v; }
    /** À chaque tour du serveur. Là où rien n'est chargé il attend, figé ; au bout de trente secondes, s'il y a quelqu'un ailleurs, il repart de là. */
    static void tour(MinecraftServer s) {
        int t = s.getTickCount(); if (seuil != null) {
            if (t < seuil.t0) { cacher(); return; } double k = Math.clamp((t - seuil.t0) / (double) (seuil.sort ? SORTIE : PASSAGE), 0, 1), d = seuil.sort ? 1.2 - 1.5 * k : -.3 + 1.5 * k; monde = seuil.l; Vec3 n = Vec3.directionFromRotation(0, seuil.yaw); ou = seuil.de != null ? seuil.de.lerp(seuil.p.add(n.scale(-.3)), k) : seuil.p.add(n.scale(d)); tourne = seuil.sort ? seuil.yaw + 180 : seuil.yaw; boolean fini = k >= 1, sort = seuil.sort; montrer(); if (corps != null) { corps.setPos(ou); corps.setYRot(tourne); corps.setDeltaMovement(Vec3.ZERO); corps.voulait = Vec3.ZERO; } if (fini) { seuil = null; avant = ou; if (sort) cacher(); } return; }
        if (!la) { cacher(); return; } if (monde == null || s.getLevel(monde.dimension()) != monde) { placer(s); avant = ou; }
        if (corps != null && !corps.isRemoved()) { ou = corps.position(); tourne = corps.getYRot(); } else corps = null;
        if (ou.y < monde.getMinBuildHeight() - 24) { cacher(); placer(s); avant = ou; } // tombé du monde : il repart, entier
        if (corps != null && monde.isPositionEntityTicking(corps.blockPosition())) { fige = 0; return; } if (montrer()) { fige = 0; return; }
        if (++fige > 600 && t % 20 == 0 && !s.getPlayerList().getPlayers().isEmpty()) { cacher(); placer(s); avant = ou; fige = 0; }
    }
    private static boolean montrer() {
        BlockPos p = BlockPos.containing(ou); if (corps != null && !corps.isRemoved() && corps.level() == monde) return monde.isPositionEntityTicking(p); cacher(); if (!monde.isPositionEntityTicking(p)) return false;
        Promeneur c = new Promeneur(Registre.PROMENEUR.get(), monde); c.moveTo(ou.x, ou.y, ou.z, tourne, 0); corps = c; if (!monde.addFreshEntity(c)) corps = null; return corps != null;
    }
    /** Son corps a traversé une porte vers un autre monde de cet univers. */
    static void passer(ServerLevel l, Vec3 v) { cacher(); monde = l; ou = avant = v; if (montrer()) corps.setPortalCooldown(40); }
    /** Un bruit ordinaire du jeu, pas les siens. */
    static void entendre(ServerLevel l, Vec3 v, Entity de) { if (la && l == monde && (corps == null || de != corps) && v.distanceToSqr(ou) < ENTEND * ENTEND) bruits++; }

    /** Ce que son corps a fait et senti depuis la dernière fois, puis ce qu'il veut maintenant. */
    static void battre(MinecraftServer s, JsonObject o, JsonObject r) {
        JsonArray sens = new JsonArray(); sonne = Math.min(100, sonne * .7 + 12 * bruits); secoue = Math.min(100, secoue * .7 + 34 * secousses); bruits = secousses = 0; int t = s.getTickCount(); boolean vif = entite() >= 0 && seuil == null;
        if (vif) {
            double dt = Math.clamp(t - dit, 4, 60), pas = PAS * dt; double[] f = {ou.x - avant.x, ou.y - avant.y, ou.z - avant.z}, g = {pas, corps.getGravity() < 1e-4 ? pas : HAUT, pas}; JsonArray m = new JsonArray(); for (int i = 0; i < 3; i++) { double b = Math.clamp(f[i] / g[i] * 100, -100, 100); if (Math.abs(b - veut[i]) <= 12) b = veut[i]; m.add(Nid.liste(AXES[i], (int) Math.round(b), (int) Math.round(b - veut[i]))); } r.add("moteur", m);
            int n = 0; ServerPlayer j = null; double d = SUIT * SUIT; for (ServerPlayer q : monde.players()) if (q.isAlive() && !q.isSpectator()) { double k = q.position().distanceToSqr(ou); if (k < 100) n++; if (k < d) { d = k; j = q; } } AABB q = j != null ? j.getBoundingBox() : Nid.quelquun; if (j == null && q != null) { if (q.getCenter().distanceToSqr(ou) < SUIT * SUIT) n++; else q = null; }
            if (q != null && Nid.suit) { double[] e = {q.getCenter().x - ou.x, q.minY - ou.y, q.getCenter().z - ou.z}; double p = PAS * 20; JsonArray u = new JsonArray(); for (int i = 0; i < 3; i++) u.add(Nid.liste(AXES[i], (int) Math.clamp(Math.round(e[i] / (i == 1 ? HAUT : p) * 100), -4000, 4000))); r.add("suit", u); }
            sens.add(Nid.liste("personnes", Math.min(100, 2 * n))); sens.add(Nid.liste("son", (int) sonne)); sens.add(Nid.liste("lumiere", monde.getMaxLocalRawBrightness(BlockPos.containing(ou).above()) * 100 / 15)); if (secoue >= 1) sens.add(Nid.liste("mouvement", (int) secoue));
            Arrays.fill(veut, 0); voulu = t; for (JsonElement e : Univers.liste(o, "bouge")) { if (!e.isJsonArray() || e.getAsJsonArray().size() != 2) continue; JsonArray z = e.getAsJsonArray(); int i = List.of(AXES).indexOf(z.get(0).getAsString()); double v = z.get(1).getAsDouble(); if (i >= 0 && Double.isFinite(v)) veut[i] = Math.clamp(v, -100, 100); }
        }
        r.add("sens", sens); avant = ou; dit = t;
    }
    private static final String[] AXES = {"x", "y", "z"};
}
