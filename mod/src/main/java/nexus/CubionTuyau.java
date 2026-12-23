package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.syncher.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/**
 * Le cubion sur tuyau, construit pièce par pièce : une frame autour du tuyau, et deux faces tuyau, une à chaque bout.
 * Comme le vrai : la A et sa miroir B, moteurs en sens inverse, il avance ; dans le même sens, il tourne autour du tuyau. Une seule, ou deux pareilles : rien.
 * Il ne part jamais tout seul : télécommande, redstone sur son tuyau, ou radio dedans. Au bout du tuyau il s'arrête.
 */
public class CubionTuyau extends Entity {
    /** 1 m/s : vingt fois plus vite que le vrai, sinon on s'ennuie. */
    static final double PAS = 0.05, COURBE = 96 / 1024.0;
    private static final EntityDataAccessor<Boolean> ROULE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.BOOLEAN);
    /** Ce qui roule : -1 recule, 0, 1 avance ; autour du tuyau : -1, 0, 1 ; les faces de devant et de derrière : 0 rien, 1 A, 2 B. */
    private static final EntityDataAccessor<Integer> MARCHE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.INT), TOURNE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.INT), DEVANTURE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.INT), ARRIERE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> ANGLE = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.FLOAT);
    /** Ce que la frame contient, comme dans un cubion en main (Paquet), déjà tourné : le tuyau la traverse du nord au sud. */
    private static final EntityDataAccessor<CompoundTag> CONTENU = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Direction> DEVANT = SynchedEntityData.defineId(CubionTuyau.class, EntityDataSerializers.DIRECTION);
    /** Dessin seulement : l'orientation glisse dans les virages. */
    public final org.joml.Quaternionf vue = new org.joml.Quaternionf();
    /** Le tuyau où il est, par où il y est entré, par où il sort (le même côté : cul-de-sac, il repart), et le chemin fait dedans. */
    private BlockPos ici = BlockPos.ZERO;
    private Direction entree = Direction.SOUTH, sortie = Direction.NORTH;
    private double fait = 0.5;
    /** 1 : il va vers son devant. Et ce qu'il refera au prochain signal. */ private int sens = 1, dernier = 1, dernierTour; private boolean signal;
    /** 9 degrés par tick : un tour en 2 s. */ static final float DEGRES = 9; private float angle, angleAvant; private List<Posee> dedans = List.of();
    private int lx; private double cx, cy, cz;
    /** Tic dedans : son réseau donne des ordres courts (100 = une seconde à fond) ; un joueur qui tient la télécommande passe avant, 10 s. */
    private int finMarche, finTour, main, ditMarche, ditTour; private double parMarche, parTour;
    void tic(int m, int t) { if (level().isClientSide || !roule() || tickCount < main || isVehicle()) { ditMarche = ditTour = 0; return; } ditMarche = m; ditTour = t; finMarche = tickCount + Math.abs(m) / 5; finTour = tickCount + Math.abs(t) / 5; aller(Math.abs(m) < 5 ? 0 : Integer.signum(m), Math.abs(t) < 5 ? 0 : Integer.signum(t)); }
    /** Ce qui s'est vraiment passé depuis la dernière fois : avancé, repoussé, tourné, repoussé. */
    int[] ticFait() { int a = (int) Math.round(parMarche), b = (int) Math.round(parTour); parMarche = parTour = 0; return new int[]{a, a - ditMarche, b, b - ditTour}; }
    @Override public void onAddedToLevel() { super.onAddedToLevel(); if (!level().isClientSide) { Nid.roulant(this, true); Imprimante.charge(this); } }
    @Override public void onRemovedFromLevel() { if (!level().isClientSide) taupe.oublier(); super.onRemovedFromLevel(); if (!level().isClientSide) Nid.roulant(this, false); }

    public CubionTuyau(EntityType<? extends CubionTuyau> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); blocksBuilding = true; }
    void poserSur(BlockPos p) { poserSur(p, null); }
    BlockPos sur() { return ici; }
    /** vers : son devant, si le tuyau continue par là, ou s'il finit là. */
    void poserSur(BlockPos p, Direction vers) {
        ici = p.immutable(); fait = 0.5; int n = 0; for (Direction d : Direction.values()) if (relie(d)) n++;
        // au bout du tuyau, ou sur un tuyau tout seul : il regarde dehors
        if (n == 0 || n == 1 && vers != null && relie(vers.getOpposite())) { Direction v = vers == null ? Direction.NORTH : vers; entree = sortie = v.getOpposite(); entityData.set(DEVANT, v); signal = level().hasNeighborSignal(ici); placer(); return; }
        if (vers != null && relie(vers)) sortie = vers; else for (Direction d : Direction.values()) if (relie(d)) { sortie = d; break; }
        entree = relie(sortie.getOpposite()) ? sortie.getOpposite() : sortie; entityData.set(DEVANT, sortie); signal = level().hasNeighborSignal(ici); placer();
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(ROULE, false); b.define(MARCHE, 0); b.define(TOURNE, 0); b.define(DEVANTURE, 0); b.define(ARRIERE, 0); b.define(ANGLE, 0f); b.define(CONTENU, new CompoundTag()); b.define(DEVANT, Direction.NORTH); }
    // --- les pièces ------------------------------------------------------------------------------------------------------------
    static int type(String id) { return id.equals("face_tuyau_a") ? 1 : id.equals("face_tuyau_b") ? 2 : 0; }
    private static ItemStack objetFace(int t) { return CadreBE.objet(t == 1 ? "face_tuyau_a" : "face_tuyau_b"); }
    /** 0 devant, 1 derrière. */
    public int face(int bout) { return entityData.get(bout == 0 ? DEVANTURE : ARRIERE); }
    void garnir(int a, int b) { entityData.set(DEVANTURE, a); entityData.set(ARRIERE, b); entityData.set(ROULE, a + b == 3 && a != 0 && b != 0); if (!roule()) stop(); }
    /** Il a ses deux faces, la A et la B. */
    public boolean roule() { return entityData.get(ROULE); }
    public int marche() { return entityData.get(MARCHE); }
    public int tourne() { return entityData.get(TOURNE); }
    public float angle(float p) { return net.minecraft.util.Mth.rotLerp(p, angleAvant, angle); }
    public List<Posee> contenu() { return dedans; }
    boolean radio() { for (Posee p : dedans) if (p.pose.id().equals("bion_radio")) return true; return false; }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> k) { super.onSyncedDataUpdated(k); if (CONTENU.equals(k)) { dedans = List.copyOf(Paquet.contenu(CustomData.of(entityData.get(CONTENU)))); if (level() != null && level().isClientSide) nexus.client.Projecteurs.suivre(this); } if (ANGLE.equals(k)) angle = entityData.get(ANGLE); }
    void contenir(List<Posee> l) { ListTag t = new ListTag(); for (Posee p : l) t.add(p.ecrire()); CompoundTag c = new CompoundTag(); if (!t.isEmpty()) c.put("dedans", t); entityData.set(CONTENU, c); dedans = List.copyOf(l); }
    /** Le passage du tuyau dans la frame, en mm : rien ne doit y être. */
    static boolean gene(Pose p) { return p.mm(Direction.Axis.X) < 84 && p.mmMax(Direction.Axis.X) > 44 && p.mm(Direction.Axis.Y) < 84 && p.mmMax(Direction.Axis.Y) > 44; }
    /** Une frame autour d'un tuyau déjà posé. Elle garde ce qu'elle contient, du côté qui laisse passer le tuyau. */
    static InteractionResult poser(Level l, BlockPos p, Player j, ItemStack s) {
        if (l.isClientSide) return InteractionResult.SUCCESS; if (!l.mayInteract(j, p) || !l.getEntitiesOfClass(CubionTuyau.class, new AABB(p).deflate(.4)).isEmpty()) return InteractionResult.FAIL;
        List<Posee> mieux = null; int[] faces = new int[2], cube = {128, 128, 128}; int note = -1; boolean creuse = false;
        for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.UP, Direction.SOUTH, Direction.WEST, Direction.DOWN}) {
            List<Posee> reste = new ArrayList<>(); int[] f = new int[2]; boolean ok = true, fore = false;
            for (Posee o : Paquet.contenu(Paquet.de(s))) {
                Pose q = Rot.tourner(o.pose, Rot.de(d), cube, cube); int t = type(q.id());
                if (t != 0 && q.dir() == Direction.NORTH) f[0] = t; else if (t != 0 && q.dir() == Direction.SOUTH) f[1] = t; else if (Taupe.est(q) && q.dir() == Direction.NORTH) { fore = true; reste.add(new Posee(q, o.reglage)); } else if (gene(q)) ok = false; else reste.add(new Posee(q, o.reglage));
            }
            int n = (f[0] > 0 ? 1 : 0) + (f[1] > 0 ? 1 : 0) + (fore ? 1 : 0); if (ok && n > note) { note = n; mieux = reste; faces = f; creuse = fore; }
        }
        if (mieux == null) { j.displayClientMessage(net.minecraft.network.chat.Component.literal("Le tuyau passe au milieu : la frame doit y être vide").withColor(0xFF9A3D), true); return InteractionResult.FAIL; }
        CubionTuyau e = new CubionTuyau(Registre.CUBION_TUYAU.get(), l); e.poserSur(p, creuse || TuyauBlock.masque(l.getBlockState(p), false) == 0 ? Direction.getNearest(j.getLookAngle()) : null); e.contenir(mieux); e.garnir(faces[0], faces[1]); l.addFreshEntity(e); s.consume(1, j); e.bruit(SoundEvents.COPPER_TRAPDOOR_CLOSE, 1.3f); return InteractionResult.CONSUME;
    }
    private void bruit(SoundEvent s, float h) { level().playSound(null, getX(), getY(), getZ(), s, SoundSource.BLOCKS, .7f, h); }
    /** La frame et ce qu'elle porte, comme un cubion en main. */
    private ItemStack frame() { ItemStack s = CadreBE.objet("cubion"); CompoundTag t = entityData.get(CONTENU).copy(); if (!t.isEmpty()) s.set(Registre.DONNEES.get(), CustomData.of(t)); return s; }
    private int bout(Vec3 v) { return v.dot(Vec3.atLowerCornerOf(devant().getNormal())) >= 0 ? 0 : 1; }

    // --- imprimer (Imprimante) ---------------------------------------------------------------------------------------------------
    /** Comment ses pièces sont tournées dans le monde, pour cet angle autour du tuyau. */
    public org.joml.Quaternionf tournee(float a) { return Rot.q(Rot.de(devant())).rotateZ(a * net.minecraft.util.Mth.DEG_TO_RAD); }
    /** L'angle où cette pièce a le bas en bas ; NaN : jamais (tuyau debout, ou virage). */
    private float versLeBas(Pose t) { if (devant().getAxis() == Direction.Axis.Y || coude()) return Float.NaN; for (int a = 0; a < 360; a += 90) if (Rot.q(t.rot()).premul(tournee(a)).transform(new org.joml.Vector3f(0, -1, 0)).y < -.9f) return a; return Float.NaN; }
    /** Le milieu d'une de ses pièces, dans le monde. */
    public Vec3 milieu(Pose t, float a) { Vec3 c = t.boite().getCenter(); var v = tournee(a).transform(new org.joml.Vector3f((float) c.x - .0625f, (float) c.y - .0625f, (float) c.z - .0625f)); return position().add(v.x, getBbHeight() / 2 + v.y, v.z); }
    Vec3 buse(Pose t) { float a = versLeBas(t); return Float.isNaN(a) ? null : milieu(t, a).add(0, -t.bion().enMm()[1] / 2048.0, 0); }
    void viser(Pose t) { stop(); float a = versLeBas(t); if (!Float.isNaN(a)) { angle = angleAvant = net.minecraft.util.Mth.wrapDegrees(a); entityData.set(ANGLE, angle); } }

    // --- les ordres ------------------------------------------------------------------------------------------------------------
    void stop() { if (marche() != 0 || tourne() != 0) { dernier = marche(); dernierTour = tourne(); } entityData.set(MARCHE, 0); entityData.set(TOURNE, 0); entityData.set(ANGLE, angle); }
    void aller(int m, int t) {
        if (!roule() || Imprimante.occupe(dedans)) return; entityData.set(ANGLE, angle); entityData.set(TOURNE, t); entityData.set(MARCHE, m); if (m != 0 && m != sens) { Direction d = entree; entree = sortie; sortie = d; fait = longueur() - fait; sens = m; }
        // au milieu d'un bout de tuyau : si on en a ajouté devant, il continue
        if (m != 0 && Math.abs(fait - .5) < 1e-6 && entree == sortie) { if (relie(vers())) { sortie = vers(); if (relie(sortie.getOpposite())) entree = sortie.getOpposite(); } }
    }
    /** Son capteur voit quelque chose : il s'arrête, et repart quand c'est libre, sauf si on lui a donné un ordre entre-temps. */
    private boolean bouche, attend; void obstacle(boolean v) { if (v == bouche) return; bouche = v; if (v) { attend = marche() != 0 || tourne() != 0; if (attend) stop(); } else if (attend) { attend = false; aller(dernier, dernierTour); } }
    private Direction vers() { return sens > 0 ? devant() : devant().getOpposite(); }
    /** Un signal : il part comme la dernière fois, ou il s'arrête. */
    void basculer() { attend = false; main = tickCount + 200; finMarche = finTour = 0; if (marche() != 0 || tourne() != 0) stop(); else aller(dernier == 0 && dernierTour == 0 ? 1 : dernier, dernierTour); }
    /** Un joystick ou des flèches le tiennent : ce sens-là, tant qu'on ne lâche pas. */
    void manette(int m, int t) { attend = false; main = tickCount + 200; finMarche = finTour = 0; if (m == 0 && t == 0) stop(); else if (m != marche() || t != tourne()) aller(m, t); }
    void ordre(net.minecraft.server.level.ServerPlayer j, char q) {
        attend = false; main = tickCount + 200; finMarche = finTour = 0; switch (q) { case 'a' -> aller(marche() > 0 ? 0 : 1, tourne()); case 'r' -> aller(marche() < 0 ? 0 : -1, tourne()); case 'g' -> aller(marche(), tourne() < 0 ? 0 : -1); case 'd' -> aller(marche(), tourne() > 0 ? 0 : 1); case 's' -> stop(); case 'm' -> { if (!j.isPassenger()) j.startRiding(this); } default -> { } }
    }
    public Direction devant() { return entityData.get(DEVANT); }
    private boolean relie(Direction d) { return TuyauBlock.lien(level().getBlockState(ici), d) == TuyauBlock.Lien.RELIE; }
    private boolean coude() { return entree.getAxis() != sortie.getAxis(); }
    private double longueur() { return coude() ? 1 - 2 * COURBE + COURBE * Math.PI / 2 : 1; }
    /** Où il est après `x` de chemin dans ce tuyau : tout droit, ou le long du cintrage. */
    private Vec3 chemin(double x) {
        Vec3 c = Vec3.atCenterOf(ici), e = Vec3.atLowerCornerOf(entree.getNormal()), s = Vec3.atLowerCornerOf(sortie.getNormal()); double droit = 0.5 - COURBE;
        if (!coude()) return x < 0.5 ? c.add(e.scale(0.5 - x)) : c.add(s.scale(x - 0.5));
        if (x < droit) return c.add(e.scale(0.5 - x));
        double t = (x - droit) / COURBE;
        if (t < Math.PI / 2) return c.add(e.add(s).scale(COURBE)).subtract(s.scale(COURBE * Math.cos(t))).subtract(e.scale(COURBE * Math.sin(t)));
        return c.add(s.scale(0.5 - (longueur() - x)));
    }
    /** Dessin seulement : les tiges de la foreuse, en mm ; 76 passe juste devant le moteur, 440 touche le bloc d'après. */
    private float tiges = 76, tigesAvant = 76; public float tiges(float p) { return net.minecraft.util.Mth.lerp(p, tigesAvant, tiges); }
    private void etendre() { boolean m = false; for (Posee p : dedans) m |= Taupe.est(p.pose) && p.reglage.getInt("fore") == Automate.MINE; tigesAvant = tiges; tiges += ((m ? 440 : 76) - tiges) * .35f; }
    // --- la foreuse devant (Taupe) -------------------------------------------------------------------------------------------------
    private final Taupe taupe = new Taupe(this); boolean avance() { return sens > 0; } Direction devantLui() { return entree.getOpposite(); }
    /** Son devant passe de l'autre côté, s'il ne porte que des batteries. */
    void retourner() { for (Posee p : dedans) if (!p.pose.id().equals("face_batterie")) return; stop(); if (sens > 0) { Direction d = entree; entree = sortie; sortie = d; fait = longueur() - fait; } sens = 1; entityData.set(DEVANT, devant().getOpposite()); garnir(face(1), face(0)); }
    /** Un tuyau vient d'être posé devant : il continue. */
    void suivre(Direction d) { sortie = d; }
    private void placer() { Vec3 v = chemin(fait); setPos(v.x, v.y - getBbHeight() / 2, v.z); }
    @Override public void tick() {
        super.tick(); angleAvant = angle; if (tourne() != 0) angle = net.minecraft.util.Mth.wrapDegrees(angle + DEGRES * tourne());
        if (level().isClientSide) {
            etendre(); if (lx > 0) { setPos(getX() + (cx - getX()) / lx, getY() + (cy - getY()) / lx, getZ() + (cz - getZ()) / lx); lx--; }
            return;
        }
        if (!level().isLoaded(ici)) return;
        if (!(level().getBlockState(ici).getBlock() instanceof TuyauBlock)) { casser(); return; }
        if (tickCount % 2 == 0) { boolean g = signale(); if (g != signal) { signal = g; if (g) basculer(); } }
        if (finMarche > 0 && tickCount >= finMarche) { finMarche = 0; if (marche() != 0) aller(0, tourne()); } if (finTour > 0 && tickCount >= finTour) { finTour = 0; if (tourne() != 0) aller(marche(), 0); }
        Capteurs.rouler(this); parTour += 5 * tourne(); if (marche() == 0 || !taupe.roule((net.minecraft.server.level.ServerLevel) level())) return;
        // au bout du tuyau, il s'arrête au milieu : le vrai en tomberait
        if (entree == sortie && fait < .5 + 1e-6 && fait + PAS > .5 && (vers() != sortie || !relie(sortie))) { fait = .5; if (traverser()) return; placer(); if (!taupe.bout((net.minecraft.server.level.ServerLevel) level())) stop(); return; }
        // la sortie prévue a été coupée ou enlevée pendant qu'il arrivait
        if (fait <= 0.5 - COURBE && entree != sortie && !relie(sortie)) choisir();
        fait += PAS;
        if (fait >= longueur()) {
            fait -= longueur();
            if (relie(sortie)) { ici = ici.relative(sortie); entree = sortie.getOpposite(); choisir(); taupe.pas(sens > 0); } else { fait = longueur(); placer(); stop(); return; }
        }
        // le moteur reste du même côté : en marche arrière, il ne fait pas demi-tour
        if (coude() && fait >= 0.5 - COURBE && devant().getAxis() != sortie.getAxis()) entityData.set(DEVANT, devant() == entree ? sortie.getOpposite() : sortie);
        placer(); parMarche += 5 * marche();
    }
    /** La redstone sur son tuyau. Avec une foreuse, pas celle des machines de son quai : une trieuse qui clignote l'arrêterait. */
    private boolean signale() { if (!taupe.la()) return level().hasNeighborSignal(ici); for (Direction d : Direction.values()) { BlockPos q = ici.relative(d); if (!(level().getBlockState(q).getBlock() instanceof CadreBlock) && level().getSignal(q, d) > 0) return true; } return false; }
    /** Le tuyau s'arrête devant un portail et reprend derrière : il passe, sans s'arrêter. */
    private boolean traverser() {
        var s = Porte.derriere(level(), ici, vers()); if (s == null) return false; Direction d = vers(); int m = marche(), t = tourne(); Vec3 v = Vec3.atCenterOf(s.pos());
        CubionTuyau n = s.monde() == level() ? this : Acces.passer(this, new net.minecraft.world.level.portal.DimensionTransition(s.monde(), v, Vec3.ZERO, getYRot(), getXRot(), net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING)) instanceof CubionTuyau c ? c : null; if (n == null) return true;
        n.ici = s.pos(); n.entree = d.getOpposite(); n.fait = .5; n.sens = sens; n.dernier = dernier; n.dernierTour = dernierTour; n.entityData.set(DEVANT, devant()); n.choisir(); n.entityData.set(MARCHE, m); n.entityData.set(TOURNE, t); n.placer(); return true;
    }
    private void choisir() {
        List<Direction> l = new ArrayList<>(); Direction droit = entree.getOpposite();
        for (Direction d : Direction.values()) if (d != entree && relie(d)) l.add(d);
        sortie = l.isEmpty() ? entree : l.contains(droit) && random.nextInt(3) != 0 ? droit : l.get(random.nextInt(l.size()));
    }
    /** Le tuyau a disparu : tout tombe, pièce par pièce. */
    private void casser() { ejectPassengers(); Imprimante.avant(this); for (int b = 0; b < 2; b++) if (face(b) != 0) spawnAtLocation(objetFace(face(b))); taupe.vider(); spawnAtLocation(frame()); discard(); }
    @Override public void lerpTo(double x, double y, double z, float a, float b, int n) { cx = x; cy = y; cz = z; lx = Math.max(n, 1); }
    /** Une face tuyau en main se clipse au bout visé ; sinon, la télécommande. */
    @Override public InteractionResult interactAt(Player j, Vec3 v, InteractionHand h) {
        ItemStack s = j.getItemInHand(h); int t = s.getItem() instanceof BionItem b ? type(b.id(s)) : 0;
        if (t == 0 && h == InteractionHand.MAIN_HAND && taupe.clic(j, s, bout(v.subtract(0, getBbHeight() / 2, 0)))) return InteractionResult.sidedSuccess(level().isClientSide);
        if (t == 0) { if (h == InteractionHand.MAIN_HAND && level().isClientSide && !j.isPassenger()) nexus.client.Voyages.telecommande(this); return h == InteractionHand.MAIN_HAND ? InteractionResult.sidedSuccess(level().isClientSide) : InteractionResult.PASS; }
        if (!j.mayBuild() || Imprimante.occupe(dedans)) return InteractionResult.FAIL; int b = bout(v.subtract(0, getBbHeight() / 2, 0)); if (face(b) != 0) b = 1 - b; if (face(b) != 0) return InteractionResult.FAIL; if (level().isClientSide) return InteractionResult.SUCCESS;
        garnir(b == 0 ? t : face(0), b == 1 ? t : face(1)); s.consume(1, j); bruit(SoundEvents.COPPER_TRAPDOOR_CLOSE, 1.9f); return InteractionResult.CONSUME;
    }
    /** Clic gauche : une pièce à la fois. La face du bout visé, puis la frame avec ce qu'elle porte. */
    @Override public boolean hurt(DamageSource s, float f) {
        if (level().isClientSide || isRemoved()) return true;
        if (!(s.getEntity() instanceof Player j) || !j.mayBuild()) return false;
        Vec3 o = j.getEyePosition(), c = position().add(0, getBbHeight() / 2, 0), v = new AABB(c, c).inflate(.125).clip(o, o.add(j.getViewVector(1).scale(8))).orElse(o).subtract(c); int b = bout(v); if (face(b) == 0) b = 1 - b; Imprimante.avant(this); ItemStack r;
        if (face(b) != 0) { r = objetFace(face(b)); garnir(b == 0 ? 0 : face(0), b == 1 ? 0 : face(1)); } else { taupe.vider(); r = frame(); ejectPassengers(); discard(); }
        bruit(SoundEvents.COPPER_BREAK, 1.5f); if (!j.hasInfiniteMaterials()) Registre.donner(j, r); return true;
    }
    @Override protected Vec3 getPassengerAttachmentPoint(Entity e, EntityDimensions d, float s) { return new Vec3(0, d.height(), 0); }
    @Override public float getPickRadius() { return 0.06f; }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public ItemStack getPickResult() { return CadreBE.objet("cubion"); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putLong("ici", ici.asLong()); t.putInt("e", entree.get3DDataValue()); t.putInt("s", sortie.get3DDataValue()); t.putInt("d", devant().get3DDataValue()); t.putDouble("fait", fait); t.putInt("m", marche()); t.putInt("t", tourne()); t.putFloat("angle", angle); t.putInt("sens", sens); t.putInt("dernier", dernier); t.putInt("dernierTour", dernierTour); t.putBoolean("signal", signal); t.putByteArray("faces", new byte[]{(byte) face(0), (byte) face(1)}); t.put("contenu", entityData.get(CONTENU).copy()); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        ici = BlockPos.of(t.getLong("ici"));
        if (t.contains("e")) { entree = Direction.from3DDataValue(t.getInt("e")); sortie = Direction.from3DDataValue(t.getInt("s")); fait = t.getDouble("fait"); entityData.set(DEVANT, Direction.from3DDataValue(t.getInt("d"))); }
        else { sortie = Direction.from3DDataValue(t.getInt("vers")); entree = sortie.getOpposite(); entityData.set(DEVANT, sortie); }
        // avant la 0.13 il était d'une pièce, et partait tout seul : il a maintenant sa frame et ses deux faces, et roule encore s'il roulait
        if (t.contains("faces")) { byte[] f = t.getByteArray("faces"); if (f.length == 2) garnir(f[0], f[1]); sens = t.getInt("sens") < 0 ? -1 : 1; dernier = t.getInt("dernier"); dernierTour = t.getInt("dernierTour"); signal = t.getBoolean("signal"); entityData.set(CONTENU, t.getCompound("contenu")); dedans = List.copyOf(Paquet.contenu(CustomData.of(entityData.get(CONTENU)))); angle = angleAvant = t.getFloat("angle"); entityData.set(ANGLE, angle); if (roule()) { entityData.set(MARCHE, t.getInt("m")); entityData.set(TOURNE, t.getInt("t")); } }
        else { garnir(1, 2); sens = devant() == entree && entree != sortie || entree == sortie && fait > .5 && devant() != sortie ? -1 : 1; entityData.set(MARCHE, t.getBoolean("marche") ? sens : 0); }
    }
}
