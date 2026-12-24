package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Ce qu'on tient, et ce que ça ouvre. Trois sortes de pièces : `"serrure": true` (son pêne touche un coffre ou une porte : fermé tant que son cubion est éteint),
 * `"carte": true` (un badge à un seul numéro, que le bion NFC apprend) et `"telecommande": true` (elle apprend quatre cubions à œil infrarouge, et les bascule de loin).
 */
public final class Serrure {
    private static boolean a(String id, String cle) { var d = id.indexOf(':') < 0 || !Univers.ici(id) ? null : Univers.connue(id); return d != null && d.brut().has(cle); }
    static boolean est(Posee p) { return a(p.pose.id(), "serrure"); }

    // --- le cadenas ----------------------------------------------------------------------------------------------------------------------
    static void brancher(IEventBus jeu) {
        jeu.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> { if (e.getLevel() instanceof ServerLevel l && !e.getEntity().isSpectator() && ouvrable(l, e.getPos()) && ferme(l, e.getPos()) != null) { e.setCanceled(true); non(l, e.getPos(), e.getEntity() instanceof ServerPlayer j ? j : null, "Fermé"); } });
        jeu.addListener(EventPriority.HIGHEST, (BlockEvent.BreakEvent e) -> { if (e.getLevel() instanceof ServerLevel l && ferme(l, e.getPos()) instanceof Posee s && !maitre(s, e.getPlayer())) { e.setCanceled(true); non(l, e.getPos(), e.getPlayer() instanceof ServerPlayer j ? j : null, "Fermé"); } });
    }
    private static void non(ServerLevel l, BlockPos p, ServerPlayer j, String mot) { l.playSound(null, p, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, .6f, 1.2f); if (j != null) j.displayClientMessage(Component.literal(mot).withColor(0xE65C5C), true); }
    private static boolean ouvrable(ServerLevel l, BlockPos p) { BlockState s = l.getBlockState(p); return !(s.getBlock() instanceof CadreBlock) && (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof TrapDoorBlock || s.getBlock() instanceof FenceGateBlock || l.getBlockEntity(p) instanceof net.minecraft.world.Container); }
    /** Le cadenas fermé qui tient ce bloc, ou son autre moitié ; null : il s'ouvre. */
    static Posee ferme(ServerLevel l, BlockPos p) {
        if (!ouvrable(l, p)) return null; BlockState s = l.getBlockState(p); List<BlockPos> tout = new ArrayList<>(List.of(p)); if (s.getBlock() instanceof DoorBlock) tout.add(s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? p.above() : p.below()); if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) tout.add(p.relative(ChestBlock.getConnectedDirection(s)));
        for (BlockPos q : tout) for (Direction d : Direction.values()) if (l.isLoaded(q.relative(d)) && l.getBlockEntity(q.relative(d)) instanceof CadreBE b) for (Posee x : b.poses()) if (!x.on && est(x) && x.pose.dir() == d.getOpposite() && (x.pose.dir().getAxisDirection() == Direction.AxisDirection.POSITIVE ? x.pose.max(d.getAxis()) == Pose.N : x.pose.min(d.getAxis()) == 0)) return x;
        return null;
    }
    static void signer(CadreBE b, ServerPlayer j) { for (Posee p : b.poses()) if (est(p) && !p.reglage.hasUUID("maitre")) { p.reglage.putUUID("maitre", j.getUUID()); b.setChanged(); } }
    private static boolean maitre(Posee p, net.minecraft.world.entity.player.Player j) { return !p.reglage.hasUUID("maitre") || j != null && (p.reglage.getUUID("maitre").equals(j.getUUID()) || j.hasPermissions(2)); }
    /** Une machine fermée ne change pas sous d'autres mains : ni pièce décrochée, ni bouton ajouté. */
    static boolean garde(ServerPlayer j, CadreBE b, Posee v) { for (var n : b.relies(v)) if (!n.p().on && est(n.p()) && !maitre(n.p(), j)) { non(j.serverLevel(), b.getBlockPos(), j, "Fermé"); return true; } return false; }
    /** Fermé, seul celui qui l'a posé le décroche, ou touche à sa machine. */
    static boolean tient(ServerPlayer j, CadreBE b, Posee v) { if (v == null) return false; if (garde(j, b, v)) return true; List<Posee> l = new ArrayList<>(List.of(v)); if (v.pose.cage()) l.addAll(Montage.portees(b.poses(), v)); for (Posee x : l) if (!x.on && est(x) && !maitre(x, j)) { non(j.serverLevel(), b.getBlockPos(), j, "Fermé"); return true; } return false; }

    // --- en main ----------------------------------------------------------------------------------------------------------------------------
    /** Carte ou télécommande en main, un coffre ou une porte s'ouvrent quand même. */
    static boolean laisse(ServerLevel l, BlockPos p, String id) { return (a(id, "carte") || a(id, "telecommande") || a(id, "manette")) && ouvrable(l, p); }
    /** Vrai : c'était une carte ou une télécommande, l'objet a déjà servi. */
    static boolean utiliser(ServerPlayer j, ItemStack s) {
        if (!(s.getItem() instanceof BionItem i)) return false; String id = i.id(s); boolean carte = a(id, "carte"), tele = !carte && a(id, "telecommande"), man = !carte && !tele && a(id, "manette"); if (!carte && !tele && !man) return false; if (j.getCooldowns().isOnCooldown(s.getItem()) || j.isSpectator()) return true; j.getCooldowns().addCooldown(s.getItem(), 8);
        if (carte) presenter(j, s); else if (man) Robot.manette(j, s); else zapper(j, s); return true;
    }
    record Vise(CadreBE be, Posee p) {}
    static Vise viser(ServerPlayer j, double n) { ServerLevel l = j.serverLevel(); Vec3 a = j.getEyePosition(), d = j.getViewVector(1); var h = l.clip(new net.minecraft.world.level.ClipContext(a, a.add(d.scale(n)), net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, j)); return h.getType() == HitResult.Type.BLOCK && l.getBlockEntity(h.getBlockPos()) instanceof CadreBE b && b.vise(h.getLocation().subtract(Vec3.atLowerCornerOf(h.getBlockPos())), false) instanceof Posee p ? new Vise(b, p) : null; }
    private static CompoundTag donnees(ItemStack s) { return Paquet.de(s).copyTag(); }
    static void garder(ItemStack s, CompoundTag t) { s.set(Registre.DONNEES.get(), CustomData.of(t)); }
    static void dire(ServerPlayer j, String s) { j.displayClientMessage(Component.literal(s), true); }

    // --- la carte ---------------------------------------------------------------------------------------------------------------------------
    static final int CARTES = 32;
    /** Le numéro de cette carte, tiré à son premier usage. Une pile n'en garde qu'une : pas deux cartes du même numéro. */
    static long numero(ServerPlayer j, ItemStack s) {
        CompoundTag t = donnees(s); if (t.contains("carte") && s.getCount() == 1) return t.getLong("carte");
        ItemStack r = s.getCount() > 1 ? s.split(s.getCount() - 1) : ItemStack.EMPTY; long n = t.contains("carte") ? t.getLong("carte") : j.getRandom().nextLong(); t.putLong("carte", n); garder(s, t);
        if (!r.isEmpty()) { CompoundTag u = donnees(r); u.remove("carte"); if (u.isEmpty()) r.remove(Registre.DONNEES.get()); else garder(r, u); Registre.donner(j, r); }   // après : sans numéro, le reste se recollerait à celle en main
        return n;
    }
    /** Le bion NFC n'a appris aucune carte : tout badge l'allume, une main aussi. Sinon, les siennes seulement. */
    static boolean libre(Posee lecteur) { return lecteur.reglage.getLongArray("cartes").length == 0; }
    /** La première carte apprise est la maîtresse : elle ouvre dix secondes pendant lesquelles, accroupi, on en apprend ou on en oublie d'autres. */
    private static void presenter(ServerPlayer j, ItemStack s) {
        Vise v = viser(j, 5); if (v == null || !v.p.pose.id().equals("bion_nfc") || !j.serverLevel().mayInteract(j, v.be.getBlockPos())) return; Posee p = v.p; long n = numero(j, s), t = j.level().getGameTime(); long[] l = p.reglage.getLongArray("cartes"); int k = -1; for (int i = 0; i < l.length; i++) if (l[i] == n) k = i;
        if (j.isShiftKeyDown() && (l.length == 0 || k == 0 || p.presse > t)) {
            if (k == 0 && l.length == 1) { p.reglage.remove("cartes"); dire(j, "Oubliée : tout le monde peut l'allumer"); } else if (k == 0) { dire(j, "Carte maîtresse : oublie d'abord les autres"); return; } else if (k > 0) { long[] r = new long[l.length - 1]; for (int i = 0, q = 0; i < l.length; i++) if (i != k) r[q++] = l[i]; p.reglage.putLongArray("cartes", r); dire(j, "Carte oubliée"); }
            else if (l.length >= CARTES) { dire(j, "Il est plein"); return; } else { l = Arrays.copyOf(l, l.length + 1); l[l.length - 1] = n; p.reglage.putLongArray("cartes", l); if (l.length == 1) p.presse = t + 200; dire(j, l.length == 1 ? "Carte maîtresse apprise" : "Carte apprise"); }
            v.be.setChanged(); bip(j, v.be, 1.6f); return;
        }
        if (l.length > 0 && k < 0) { non(j.serverLevel(), v.be.getBlockPos(), j, "Carte inconnue"); return; } if (k == 0) p.presse = t + 200; bip(j, v.be, 2f); v.be.impulsion(p, 60);
    }
    private static void bip(ServerPlayer j, CadreBE b, float h) { j.level().playSound(null, b.getBlockPos(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, .4f, h); }

    // --- la télécommande ----------------------------------------------------------------------------------------------------------------------
    private static final String[] FLECHES = {"↑", "→", "↓", "←"};
    /** Accroupi sur un cubion à œil infrarouge : apprend. Accroupi dans le vide : la flèche suivante. Debout : envoie. */
    private static void zapper(ServerPlayer j, ItemStack s) {
        ServerLevel l = j.serverLevel(); CompoundTag t = donnees(s); int k = Math.floorMod(t.getInt("fleche"), 4); String cle = "f" + k;
        if (j.isShiftKeyDown()) {
            Vise v = viser(j, 5); if (v == null) { k = (k + 1) % 4; t.putInt("fleche", k); garder(s, t); dire(j, FLECHES[k] + (t.contains("f" + k) ? " " + t.getCompound("f" + k).getString("nom") : " libre")); return; } if (!l.mayInteract(j, v.be.getBlockPos())) return;
            CadreBE.Noeud oeil = null; String nom = ""; for (var n : v.be.relies(v.p)) { if (n.p().pose.id().equals("bion_ir")) { if (oeil == null) oeil = n; } else if (!n.p().pose.cage() && nom.isEmpty()) nom = n.p().pose.bion().nom(); } if (oeil == null) { dire(j, "Il lui faut un bion infrarouge"); return; }
            CompoundTag f = new CompoundTag(); f.putString("ou", l.dimension().location().toString()); f.putLong("p", oeil.be().getBlockPos().asLong()); f.putInt("n", Borne.de(oeil.be().getBlockPos(), oeil.p().pose).n()); f.putString("nom", nom.isEmpty() ? "Cubion" : nom); t.put(cle, f); garder(s, t); bip(j, oeil.be(), 1.6f); dire(j, FLECHES[k] + " " + f.getString("nom")); return;
        }
        if (!t.contains(cle)) { dire(j, FLECHES[k] + " n'a rien appris : accroupis-toi et clique sur un cubion"); return; } CompoundTag f = t.getCompound(cle); BlockPos p = BlockPos.of(f.getLong("p")); if (!f.getString("ou").equals(l.dimension().location().toString()) || !l.isLoaded(p) || !p.closerToCenterThan(j.getEyePosition(), Radio.VUE + 1) || !(l.getBlockEntity(p) instanceof CadreBE b) || !(b.trouver(new Borne(p, f.getInt("n"))) instanceof Posee x) || !x.pose.id().equals("bion_ir")) { dire(j, FLECHES[k] + " hors de portée"); return; }
        Vec3 a = j.getEyePosition(), d = Capteurs.milieu(p, x).subtract(a); double n = d.length(); if (n > Radio.VUE || Capteurs.rayon(l, a, d.scale(1 / n), n, Capteurs.Onde.LASER, List.of()).d() < n - .2) { dire(j, "Un mur l'arrête"); return; }
        b.basculer(x); l.playSound(null, j.blockPosition(), SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.PLAYERS, .3f, 2f);
    }
    private Serrure() {}
}
