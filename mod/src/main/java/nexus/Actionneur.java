package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.*;

/**
 * Les gestes d'un bion sur le vrai monde, juste devant lui : souffler, geler, chauffer, tourner, pousser un levier, secouer, sentir une main, attirer le fer.
 * Même vie que les autres faces autonomes (Automate) : des rendez-vous, un interrupteur, les mêmes protections que la foreuse.
 */
final class Actionneur {
    static final Set<String> GESTES = Set.of("souffle", "froid", "chaud", "servo", "moteur", "roue", "vibreur", "air", "aimant", "bras", "eau", "scan", "laser");
    /** Ils font une chose quand on les met en marche, puis se rendorment ; posés, ils attendent. */ private static final Set<String> COUPS = Set.of("moteur", "roue", "scan", "laser");
    static final TagKey<Item> FER = TagKey.create(Registries.ITEM, Registre.id("aimante"));
    static final int PORTEE = 5;

    /** Dans combien de ticks la réveiller ; -1 : quand quelque chose change. */
    static int avancer(ServerLevel l, CadreBE b, Posee p, Automate.Cle k, Automate.Etat x, long t) {
        var r = Univers.role(p.pose.id()); String g = r.nature().geste(); if (g.equals("aimant")) return aimant(l, b, p, k); if (g.equals("bras")) return Bras.avancer(l, b, p, k, x, t);
        // au premier réveil, un servo ou un moteur ne bouge pas : il attend qu'on le lui dise
        if ((COUPS.contains(g) || g.equals("servo")) && !p.reglage.contains("vu")) { p.reglage.putBoolean("vu", false); dormir(b, p); Automate.montrer(b, p, Automate.ARRET); return -1; }
        boolean marche = !Automate.arretee(p); if (!marche && !(g.equals("servo") && p.reglage.getBoolean("vu"))) { x.fin = 0; if (!COUPS.contains(g) || p.reglage.getInt("fore") == Automate.MINE) Automate.montrer(b, p, Automate.ARRET); return -1; }
        if (!Machines.sous(l, k.pos(), p.pose)) { x.fin = 0; Automate.montrer(b, p, Nature.manque(b, p) != null ? Automate.TENSION : Automate.ARRET); return -1; }
        if (g.equals("scan") || g.equals("laser")) return Scan.avancer(l, b, p, x, t);
        BlockPos c = Automate.cible(k.pos(), p.pose); if (!g.equals("roue") && (!l.isLoaded(c) || !Foreuse.libre(b, p))) { Automate.montrer(b, p, Automate.VIDE); return 40; }
        return switch (g) {
            case "souffle" -> { Automate.montrer(b, p, Automate.MINE); yield souffler(l, k.pos(), p.pose, t); }
            case "air" -> { Automate.montrer(b, p, Automate.MINE); yield sentir(l, b, p, c, x, t); }
            case "vibreur" -> { Automate.montrer(b, p, Automate.MINE); secouer(l, c, milieu(k.pos(), p.pose)); yield 40; }
            case "eau" -> { if (!puise(l, k.pos())) { Automate.montrer(b, p, Automate.VIDE); yield 40; } Automate.montrer(b, p, arroser(l, k.pos(), p.pose) ? Automate.MINE : Automate.VIDE); yield 10; }
            case "froid" -> temps(b, p, x, t, 200, gelable(l, c) || fondable(l, k.pos().relative(p.pose.dir().getOpposite())), () -> { geler(l, c); fondre(l, k.pos().relative(p.pose.dir().getOpposite())); });
            case "chaud" -> { rechauffer(l, c); boolean cuit = !cuire(l, c, true).isEmpty(), fond = fondable(l, c); yield Math.min(40, Math.max(1, temps(b, p, x, t, fond ? 100 : 400, fond || cuit, () -> { if (!fondre(l, c)) cuire(l, c, false); }))); }
            // le temps d'un demi-geste, puis il est fait
            case "servo" -> { if (p.reglage.getBoolean("vu") == marche) { Automate.montrer(b, p, Automate.MINE); yield 40; } if (x.fin == 0) { x.fin = t + 6; yield 6; } if (t < x.fin) yield (int) (x.fin - t); x.fin = 0; int e = pousser(l, c, marche, p.pose.dir()); p.reglage.putBoolean("vu", marche); b.setChanged(); Automate.montrer(b, p, e != 0 ? e : marche ? Automate.MINE : Automate.ARRET); yield marche ? 40 : -1; }
            default -> { Automate.montrer(b, p, Automate.MINE); if (x.fin == 0) { x.fin = t + 12; yield 12; } if (t < x.fin) yield (int) (x.fin - t); x.fin = 0; dormir(b, p); int e = g.equals("moteur") ? quart(l, c, p.pose.dir()) : cubion(l, b, p); if (e >= 0) Automate.montrer(b, p, e); yield -1; }
        };
    }
    private static void dormir(CadreBE b, Posee p) { p.reglage.putBoolean("arret", true); b.setChanged(); Machines.change(b); }
    private static Vec3 milieu(BlockPos p, Pose q) { return q.boite().getCenter().add(Vec3.atLowerCornerOf(p)); }
    private static boolean interdit(ServerLevel l, BlockPos c) { return !l.isLoaded(c) || Foreuse.ferme(l, c, Automate.main(l)); }
    /** Un travail qui prend du temps et recommence tant qu'il y a de quoi. */
    private static int temps(CadreBE b, Posee p, Automate.Etat x, long t, int dure, boolean utile, Runnable fait) {
        if (!utile) { x.fin = 0; Automate.montrer(b, p, Automate.VIDE); return 40; } Automate.montrer(b, p, Automate.MINE); if (x.fin == 0) x.fin = t + dure; if (t >= x.fin) { x.fin = 0; fait.run(); return 2; } return (int) Math.min(40, x.fin - t);
    }

    // --- souffler -------------------------------------------------------------------------------------------------------------------
    /** L'air libre devant, en blocs. */
    private static int libre(ServerLevel l, BlockPos p, Direction d, int max) { for (int i = 1; i <= max; i++) { BlockPos q = p.relative(d, i); if (!l.isLoaded(q) || l.getBlockState(q).isFaceSturdy(l, q, d.getOpposite())) return i - 1; } return max; }
    /** Devant il pousse, derrière il aspire : ce qui traîne par terre, l'expérience, rien de plus lourd. */
    private static int souffler(ServerLevel l, BlockPos p, Pose q, long t) {
        Direction d = q.dir(); Vec3 v = Vec3.atLowerCornerOf(d.getNormal()); int n = libre(l, p, d, PORTEE), m = libre(l, p, d.getOpposite(), 3); boolean un = false;
        AABB a = new AABB(p).expandTowards(v.scale(n)).expandTowards(v.scale(-m)).inflate(d.getAxis() == Direction.Axis.X ? 0 : .3, 0, d.getAxis() == Direction.Axis.Z ? 0 : .3);
        for (Entity e : l.getEntitiesOfClass(Entity.class, a, e -> e instanceof ItemEntity || e instanceof ExperienceOrb)) { Vec3 u = e.getDeltaMovement(); if (u.dot(v) < .35) { e.setDeltaMovement(u.add(v.scale(d == Direction.UP ? .13 : .07))); e.hasImpulse = true; e.hurtMarked = true; } un = true; }
        if (n > 0 && t % 10 < 2) { Vec3 o = milieu(p, q).add(v.scale(.3)); l.sendParticles(ParticleTypes.CLOUD, o.x, o.y, o.z, 0, v.x, v.y, v.z, .18); } return un ? 2 : 10;
    }

    // --- arroser ------------------------------------------------------------------------------------------------------------------------
    static final int JET = 6, LARGE = 3;
    /** Son tuyau trempe dans une source, sous elle ou à côté. */
    private static boolean puise(ServerLevel l, BlockPos p) { for (Direction d : Direction.values()) if (l.isLoaded(p.relative(d)) && l.getFluidState(p.relative(d)).isSource() && l.getFluidState(p.relative(d)).is(net.minecraft.tags.FluidTags.WATER)) return true; return false; }
    /** La terre labourée devant boit peu à peu : six blocs de long, sept de large, à sa hauteur ou un bloc plus bas. */
    private static boolean arroser(ServerLevel l, BlockPos p, Pose q) {
        Direction d = q.dir(); if (d.getAxis() == Direction.Axis.Y) return false; Direction w = d.getClockWise(); boolean un = false; int n = 0; Vec3 o = milieu(p, q).add(Vec3.atLowerCornerOf(d.getNormal()).scale(.1)); l.sendParticles(ParticleTypes.SPLASH, o.x, o.y, o.z, 4, .05, .05, .05, .1);
        for (int i = 1; i <= JET; i++) for (int k = -LARGE; k <= LARGE; k++) for (int y = 0; y >= -1; y--) { BlockPos c = p.relative(d, i).relative(w, k).above(y); if (!l.isLoaded(c)) continue; BlockState s = l.getBlockState(c); if (!(s.getBlock() instanceof FarmBlock)) continue; un = true; int m = s.getValue(FarmBlock.MOISTURE); if (m < FarmBlock.MAX_MOISTURE && !interdit(l, c)) l.setBlock(c, s.setValue(FarmBlock.MOISTURE, m + 1), 2); if (n++ % 3 == 0) l.sendParticles(ParticleTypes.SPLASH, c.getX() + .5, c.getY() + 1.1, c.getZ() + .5, 2, .3, 0, .3, 0); }
        if (un) l.playSound(null, p, SoundEvents.WEATHER_RAIN, SoundSource.BLOCKS, .06f, 1.6f); return un;
    }

    // --- geler, chauffer --------------------------------------------------------------------------------------------------------------
    private static boolean source(BlockState s) { return s.is(Blocks.WATER) && s.getFluidState().isSource(); }
    private static boolean gelable(ServerLevel l, BlockPos c) { return !interdit(l, c) && source(l.getBlockState(c)); }
    private static void geler(ServerLevel l, BlockPos c) { if (gelable(l, c)) { l.setBlockAndUpdate(c, Blocks.ICE.defaultBlockState()); l.playSound(null, c, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.BLOCKS, .3f, 1.4f); } }
    private static BlockState fondu(BlockState s) { return s.is(Blocks.ICE) || s.is(Blocks.FROSTED_ICE) ? Blocks.WATER.defaultBlockState() : s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW) ? Blocks.AIR.defaultBlockState() : s.is(Blocks.WET_SPONGE) ? Blocks.SPONGE.defaultBlockState() : null; }
    private static boolean fondable(ServerLevel l, BlockPos c) { return !interdit(l, c) && fondu(l.getBlockState(c)) != null; }
    private static boolean fondre(ServerLevel l, BlockPos c) {
        if (!fondable(l, c)) return false; BlockState n = fondu(l.getBlockState(c)); if (n.is(Blocks.WATER) && l.dimensionType().ultraWarm()) n = Blocks.AIR.defaultBlockState(); l.setBlockAndUpdate(c, n); l.playSound(null, c, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, .15f, 1.8f); return true;
    }
    private static void rechauffer(ServerLevel l, BlockPos c) { for (LivingEntity e : l.getEntitiesOfClass(LivingEntity.class, new AABB(c).inflate(1))) if (e.getTicksFrozen() > 0) e.setTicksFrozen(Math.max(0, e.getTicksFrozen() - 80)); }
    /** La nourriture posée devant cuit, une à la fois, comme sur un feu de camp. */
    private static ItemStack cuire(ServerLevel l, BlockPos c, boolean essai) {
        for (ItemEntity i : l.getEntitiesOfClass(ItemEntity.class, new AABB(c))) {
            if (!i.getItem().has(net.minecraft.core.component.DataComponents.FOOD) && !i.getItem().is(Items.POTATO)) continue; var in = new SingleRecipeInput(i.getItem()); var q = l.getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, in, l); if (q.isEmpty()) continue; ItemStack s = q.get().value().assemble(in, l.registryAccess()); if (essai || s.isEmpty()) return s;
            ItemStack reste = i.getItem().copy(); reste.shrink(1); if (reste.isEmpty()) i.discard(); else i.setItem(reste); ItemEntity n = new ItemEntity(l, i.getX(), i.getY(), i.getZ(), s, 0, 0, 0); n.setDefaultPickUpDelay(); l.addFreshEntity(n); l.playSound(null, c, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .15f, 1.6f); return s;
        } return ItemStack.EMPTY;
    }

    // --- pousser, tourner ---------------------------------------------------------------------------------------------------------------
    /** Le palonnier d'un servo : une porte, une trappe, un portillon, un levier, un bouton. Le fer est trop lourd pour lui. */
    private static int pousser(ServerLevel l, BlockPos c, boolean ouvrir, Direction d) {
        if (interdit(l, c)) return Automate.INTERDIT; BlockState s = l.getBlockState(c); Block k = s.getBlock(); if (s.isAir()) return Automate.VIDE;
        if (k instanceof DoorBlock p) { if (!p.type().canOpenByHand()) return Automate.DUR; p.setOpen(null, l, s, c, ouvrir); return 0; }
        if (k instanceof TrapDoorBlock && !s.is(Blocks.IRON_TRAPDOOR) || k instanceof FenceGateBlock) { if (s.getValue(BlockStateProperties.OPEN) != ouvrir) { l.setBlock(c, s.setValue(BlockStateProperties.OPEN, ouvrir), 10); l.playSound(null, c, ouvrir ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .7f, 1); l.gameEvent(null, ouvrir ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, c); } return 0; }
        if (k instanceof LeverBlock v) { if (s.getValue(LeverBlock.POWERED) != ouvrir) v.pull(s, l, c, null); l.playSound(null, c, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .4f, ouvrir ? .6f : .5f); return 0; }
        if (k instanceof ButtonBlock v) { if (ouvrir && !s.getValue(ButtonBlock.POWERED)) v.press(s, l, c, null); return 0; } return Automate.DUR;
    }
    /** Le bloc devant l'arbre tourne d'un quart, autour de l'arbre. */
    private static int quart(ServerLevel l, BlockPos c, Direction d) {
        if (interdit(l, c)) return Automate.INTERDIT; BlockState s = l.getBlockState(c); if (s.isAir()) return Automate.VIDE; BlockState n = tourne(s, d.getAxis());
        if (n == null || n == s || s.getDestroySpeed(l, c) < 0 || !n.canSurvive(l, c)) return Automate.DUR; l.setBlockAndUpdate(c, n); l.playSound(null, c, SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .6f, .8f); l.gameEvent(null, GameEvent.BLOCK_CHANGE, c); return 0;
    }
    static BlockState tourne(BlockState s, Direction.Axis a) {
        // ce qui tient sur deux blocs, ou un piston sorti, se déchirerait
        if (s.getBlock() instanceof CadreBlock || s.getBlock() instanceof TuyauBlock || s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || s.hasProperty(BlockStateProperties.BED_PART) || s.hasProperty(BlockStateProperties.CHEST_TYPE) && s.getValue(BlockStateProperties.CHEST_TYPE) != ChestType.SINGLE || s.hasProperty(BlockStateProperties.EXTENDED) && s.getValue(BlockStateProperties.EXTENDED) || s.is(Blocks.PISTON_HEAD) || s.is(Blocks.MOVING_PISTON)) return null;
        if (a == Direction.Axis.Y) return s.rotate(Rotation.CLOCKWISE_90);
        for (Property<?> q : s.getProperties()) if (q instanceof DirectionProperty f && q.getName().equals("facing")) { Direction v = s.getValue(f); if (v.getAxis() == a) return s; for (int i = 0; i < 3; i++) { v = v.getClockWise(a); if (f.getPossibleValues().contains(v)) return s.setValue(f, v); } return null; }
        if (s.hasProperty(BlockStateProperties.AXIS)) { var v = s.getValue(BlockStateProperties.AXIS); if (v == a) return s; for (var w : Direction.Axis.values()) if (w != a && w != v) return s.setValue(BlockStateProperties.AXIS, w); } return null;
    }

    /** La roue de réaction : tout le cubion tourne d'un quart sur lui-même. Il doit être libre : rien autour, aucun câble. */
    private static int cubion(ServerLevel l, CadreBE b, Posee p) {
        Posee cage = null; for (Posee o : b.poses()) if (o.pose.cubion() && o.pose.contient(p.pose)) cage = o; if (cage == null) return Automate.VIDE;
        List<Posee> g = new ArrayList<>(); for (var n : b.relies(p)) { if (n.be() != b || !cage.pose.contient(n.p().pose) && n.p() != cage || n.p().pose.montee()) return Automate.DUR; g.add(n.p()); }
        return b.pivoter(g, cage.pose) ? -1 : Automate.DUR;
    }

    // --- secouer, sentir, attirer -----------------------------------------------------------------------------------------------------------
    /** Il vibre : les capteurs sculk et les micros l'entendent, et les fruits mûrs devant lui tombent. */
    private static void secouer(ServerLevel l, BlockPos c, Vec3 ou) {
        l.gameEvent(null, GameEvent.BLOCK_ACTIVATE, ou); l.playSound(null, ou.x, ou.y, ou.z, SoundEvents.BEE_LOOP, SoundSource.BLOCKS, .12f, .6f); if (interdit(l, c)) return; BlockState s = l.getBlockState(c);
        if (s.is(Blocks.SWEET_BERRY_BUSH) && s.getValue(SweetBerryBushBlock.AGE) > 1) { int n = s.getValue(SweetBerryBushBlock.AGE) - 1 + l.random.nextInt(2); l.setBlock(c, s.setValue(SweetBerryBushBlock.AGE, 1), 2); Block.popResource(l, c, new ItemStack(Items.SWEET_BERRIES, n)); }
        else if (CaveVines.hasGlowBerries(s)) CaveVines.use(null, s, l, c); else if (s.is(Blocks.COCOA) && s.getValue(CocoaBlock.AGE) == 2) { l.setBlock(c, s.setValue(CocoaBlock.AGE, 0), 2); Block.popResource(l, c, new ItemStack(Items.COCOA_BEANS, 2)); }
    }
    /** Un bouton dans l'air : quelqu'un entre dans le bloc devant lui, sa machine reçoit un signal d'une seconde. */
    private static int sentir(ServerLevel l, CadreBE b, Posee p, BlockPos c, Automate.Etat x, long t) {
        boolean la = !l.getEntitiesOfClass(LivingEntity.class, new AABB(c), e -> !e.isSpectator()).isEmpty(), avant = x.cran == 1; x.cran = la ? 1 : 0; if (!la || avant) return 4;
        Vec3 o = milieu(b.getBlockPos(), p.pose).add(Vec3.atLowerCornerOf(p.pose.dir().getNormal()).scale(.4)); l.sendParticles(ParticleTypes.ELECTRIC_SPARK, o.x, o.y, o.z, 6, .12, .12, .12, .01); l.playSound(null, o.x, o.y, o.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .4f, 1.6f); p.recu = t + 5; b.impulsion(p, 20); return 4;
    }
    /** Un vrai aimant ne prend que le fer. Pas de courant ; ce qu'il attrape part comme ce que mine une foreuse. */
    private static int aimant(ServerLevel l, CadreBE b, Posee p, Automate.Cle k) {
        boolean vide = Foreuse.ecouler(l, b, p); if (!vide && Automate.soute(p).size() >= Automate.SOUTE) { Automate.montrer(b, p, Automate.PLEINE); return 10; } Direction d = p.pose.dir(); Vec3 v = Vec3.atLowerCornerOf(d.getNormal()), m = milieu(k.pos(), p.pose); int n = libre(l, k.pos(), d, 3); boolean un = false;
        for (ItemEntity i : l.getEntitiesOfClass(ItemEntity.class, new AABB(k.pos()).expandTowards(v.scale(n)).inflate(.6).expandTowards(0, -1, 0), i -> i.getItem().is(FER))) {   // et ce qui est tombé un bloc plus bas : il saute
            Vec3 u = m.subtract(i.position()); if (u.length() < 1.1) { List<ItemStack> s = Automate.soute(p); Ligne.ranger(s, i.getItem().copy()); i.discard(); Automate.garder(l, b, p, s); l.playSound(null, m.x, m.y, m.z, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .4f, 1.5f); un = true; Foreuse.ecouler(l, b, p); if (Automate.soute(p).size() >= Automate.SOUTE) break; continue; }
            i.setDeltaMovement(i.getDeltaMovement().scale(.6).add(u.normalize().scale(.16)).add(0, u.y > .7 ? .18 : 0, 0)); i.hasImpulse = true; i.hurtMarked = true; un = true;
        }
        Automate.montrer(b, p, un ? Automate.MINE : Automate.VIDE); return un ? 4 : 10;
    }
    private Actionneur() {}
}
