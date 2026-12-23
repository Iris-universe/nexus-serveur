package nexus;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.util.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.*;

/**
 * Une face qui mine le bloc devant elle. Ce qui tombe va sur le tapis d'à côté, sinon dans un coffre contre son bloc, sinon elle le garde.
 */
public final class Foreuse {
    /** `machine.foreuse` : {"outil": "minecraft:iron_pickaxe", "vitesse": 2}. Ce que cet outil ne sait pas récolter, elle n'y touche pas. */
    record Foret(Item outil, double vitesse) {
        static Foret lire(JsonObject o) {
            if (!o.has("foreuse")) return null; JsonObject f = o.getAsJsonObject("foreuse"); ResourceLocation r = ResourceLocation.tryParse(Univers.texte(f, "outil", "minecraft:iron_pickaxe")); if (r == null || !BuiltInRegistries.ITEM.containsKey(r)) throw new IllegalStateException("foreuse : outil inconnu");
            double v = f.has("vitesse") ? f.get("vitesse").getAsDouble() : 2; if (!(v >= .1 && v <= 100)) throw new IllegalStateException("foreuse : vitesse de 0,1 à 100"); return new Foret(BuiltInRegistries.ITEM.get(r), v);
        }
    }
    private static final int CRANS = 5;
    static List<Posee> dans(CadreBE b) { return Automate.dans(b).stream().filter(p -> Univers.role(p.pose.id()).foreuse() != null).toList(); }
    /** Les dimensions où l'univers interdit de creuser à la machine : `"creuser": {"neant:neant": false}`. */ static volatile Set<String> interdites = Set.of();
    static Set<String> interdites(JsonObject u) { Set<String> s = new HashSet<>(); if (u.has("creuser")) for (var e : u.getAsJsonObject("creuser").entrySet()) if (!e.getValue().getAsBoolean()) s.add(e.getKey()); return s; }

    /** Dans combien de ticks la réveiller ; -1 : quand quelque chose change. */
    static int avancer(ServerLevel l, CadreBE b, Posee p, Automate.Cle k, Automate.Etat x, long t) {
        Foret f = Univers.role(p.pose.id()).foreuse(); boolean courant = Machines.sous(l, k.pos(), p.pose), reste = !ecouler(l, b, p);
        if (Automate.arretee(p) || !courant) { Automate.oublier(l, k, x); Automate.montrer(b, p, Automate.ARRET); return reste && courant ? 10 : -1; }
        if (reste && Automate.soute(p).size() >= Automate.SOUTE) { Automate.oublier(l, k, x); Automate.montrer(b, p, Automate.PLEINE); return 10; }
        BlockPos c = Automate.cible(k.pos(), p.pose); if (!l.isLoaded(c)) { Automate.oublier(l, k, x); return 40; } BlockState s = l.getBlockState(c); int non = libre(b, p) ? refus(l, c, s, f) : Automate.VIDE; if (non != 0) { Automate.oublier(l, k, x); Automate.montrer(b, p, non); return 40; }
        if (x.bloc != s) { x.bloc = s; x.debut = t; x.fin = t + duree(l, c, s, f); x.cran = -1; }
        Automate.montrer(b, p, Automate.MINE); long d = x.fin - x.debut; if (t < x.fin) { int n = (int) ((t - x.debut) * CRANS / d); if (n != x.cran) { x.cran = n; Automate.cran(l, k, n * 10 / CRANS); var q = s.getSoundType(l, c, null); l.playSound(null, c, q.getHitSound(), SoundSource.BLOCKS, .25f, q.getPitch() * .6f); } return (int) Math.max(1, x.debut + (n + 1) * d / CRANS + (((n + 1) * d) % CRANS == 0 ? 0 : 1) - t); }
        // tout ce qui tombe entre dans sa soute au même instant que le bloc disparaît
        List<ItemStack> g = Automate.soute(p); Automate.oublier(l, k, x); int r = casser(l, c, s, f, g); if (r != 0) { Automate.montrer(b, p, r); return 100; } Automate.garder(l, b, p, g); ecouler(l, b, p); return 2;
    }
    static int duree(ServerLevel l, BlockPos c, BlockState s, Foret f) { return Math.max(4, (int) Math.ceil(s.getDestroySpeed(l, c) * 30 / f.vitesse)); }
    /** Le bloc disparaît et ce qui en tombe est dans `butin`. 0 : fait ; sinon ce qui l'empêche. */
    static int casser(ServerLevel l, BlockPos c, BlockState s, Foret f, List<ItemStack> butin) {
        FakePlayer j = Automate.main(l); if (NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, c, s, j)).isCanceled()) return Automate.INTERDIT;
        List<ItemStack> t = Block.getDrops(s, l, c, null, j, new ItemStack(f.outil)); if (!l.destroyBlock(c, false, j)) return Automate.INTERDIT; for (ItemStack i : t) if (!i.isEmpty()) Ligne.ranger(butin, i); return 0;
    }
    /** Rien d'autre dans son bloc entre elle et ce qu'elle creuse. */
    static boolean libre(CadreBE b, Posee p) { AABB a = p.pose.boite().deflate(.02).expandTowards(Vec3.atLowerCornerOf(p.pose.dir().getNormal())); for (Posee o : b.poses()) if (o != p && !(o.pose.cage() && o.pose.contient(p.pose)) && !p.pose.contient(o.pose) && a.intersects(o.pose.boite())) return false; return true; }
    /** Une machine n'a pas le droit de toucher à ce bloc. */
    static boolean ferme(ServerLevel l, BlockPos c, FakePlayer j) { return interdites.contains(Acces.nom(l)) || Envoi.protege(l, c, j) || Deplacement.verrou(l, c) || l.isOutsideBuildHeight(c) || !l.getWorldBorder().isWithinBounds(c); }
    /** 0 : elle peut. Jamais un bloc qui contient quelque chose, ni une pièce, ni un tuyau. */
    static int refus(ServerLevel l, BlockPos c, BlockState s, Foret f) {
        if (s.isAir() || s.getBlock() instanceof LiquidBlock) return Automate.VIDE; if (ferme(l, c, Automate.main(l))) return Automate.INTERDIT;
        if (s.getDestroySpeed(l, c) < 0 || s.hasBlockEntity() || s.getBlock() instanceof CadreBlock || s.getBlock() instanceof TuyauBlock || s.requiresCorrectToolForDrops() && !new ItemStack(f.outil).isCorrectToolForDrops(s)) return Automate.DUR; return 0;
    }

    /** Vide sa soute : le tapis à côté d'elle, ou un coffre contre son bloc, derrière d'abord. Vrai : il n'y a plus rien. */
    private static boolean ecouler(ServerLevel l, CadreBE b, Posee p) {
        if (!p.reglage.contains("soute")) return true; List<ItemStack> s = Automate.soute(p); Vec3 m = Convoi.milieu(b.getBlockPos(), p.pose); Convoi c = Convoi.de(l); Voie.Bande t = c.pres(m, .15); boolean un = false;
        if (t != null) { if (!s.isEmpty() && c.poser(l, t, m, s.get(0), false)) { s.remove(0); un = true; } }
        else for (Direction d : cotes(p.pose.dir())) { BlockPos q = b.getBlockPos().relative(d); if (!l.isLoaded(q) || l.getBlockEntity(q) instanceof CadreBE) continue; IItemHandler h = l.getCapability(Capabilities.ItemHandler.BLOCK, q, d.getOpposite()); if (h == null) continue; for (int i = 0; i < s.size(); i++) { ItemStack r = ItemHandlerHelper.insertItemStacked(h, s.get(i).copy(), false); if (r.getCount() < s.get(i).getCount()) { s.set(i, r); un = true; } } s.removeIf(ItemStack::isEmpty); if (s.isEmpty()) break; }
        if (un) Automate.garder(l, b, p, s); return s.isEmpty();
    }
    static List<Direction> cotes(Direction d) { List<Direction> l = new ArrayList<>(List.of(d.getOpposite())); for (Direction x : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP}) if (x != d && !l.contains(x)) l.add(x); return l; }
    private Foreuse() {}
}
