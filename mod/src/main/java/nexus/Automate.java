package nexus;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.*;

/**
 * Une face qui travaille toute seule : foreuse (Foreuse), pince (Pince), poseuse (Poseuse). Ce qu'elles ont en commun : se réveiller, obéir, garder, montrer.
 * Elle ne se réveille qu'à ses rendez-vous (un cran, un bloc fini) ou quand quelque chose change : rien par tick pour celle qui attend.
 * Ce qu'elle tient est dans `reglage.soute`, sauvé avec son bloc, et la suit si on la reprend.
 */
public final class Automate {
    /** Piles qu'elle garde quand rien ne les prend. */ static final int SOUTE = 4;
    /** Ce qu'elle montre (`reglage.fore`) : arrêtée, au travail, rien à faire, pleine ou place prise, trop dur, interdit. */ public static final int ARRET = 0, MINE = 1, VIDE = 2, PLEINE = 3, DUR = 4, INTERDIT = 5, /** Il lui faut du 12 V. */ TENSION = 6;
    record Cle(BlockPos pos, Pose pose) {}
    static final class Etat { long prochain; BlockState bloc; long debut, fin; int cran; }
    private static final Map<ServerLevel, Map<Cle, Etat>> TOUTES = new WeakHashMap<>();
    static void vider() { TOUTES.clear(); }
    static boolean est(Pose p) { var r = Univers.role(p.id()); return r != null && r.seule(); }
    static List<Posee> dans(CadreBE b) { List<Posee> l = List.of(); for (Posee p : b.poses()) if (est(p.pose)) { if (l.isEmpty()) l = new ArrayList<>(); l.add(p); } return l; }
    static boolean tapis(Pose p) { var r = Univers.role(p.id()); return r != null && r.tapis() != null; }
    static boolean arretee(Posee p) { return p.reglage.getBoolean("arret"); }
    static int nombre(ServerLevel l) { return TOUTES.getOrDefault(l, Map.of()).size(); }

    // --- réveiller, commander ------------------------------------------------------------------------------------------------------------------
    /** Ce bloc a changé, ou autour de lui, ou son courant. */
    static void reveiller(CadreBE b) { if (!(b.getLevel() instanceof ServerLevel l) || Miroir.cache(Acces.nom(l))) return; for (Posee p : dans(b)) TOUTES.computeIfAbsent(l, k -> new HashMap<>()).computeIfAbsent(new Cle(b.getBlockPos().immutable(), p.pose), k -> new Etat()).prochain = 0; }
    static void regler(CadreBE b, Posee p, boolean marche) {
        if (arretee(p) != marche || !(b.getLevel() instanceof ServerLevel l)) return; if (marche) p.reglage.remove("arret"); else p.reglage.putBoolean("arret", true); b.setChanged(); Machines.change(b); if (Projection.Lampe.de(p.pose) != null) b.courant(); reveiller(b);
        l.playSound(null, b.getBlockPos(), net.minecraft.sounds.SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .4f, marche ? .8f : .6f);
    }
    /** Un signal de redstone la fait déjà suivre son niveau : l'impulsion qui l'accompagne ne la bascule pas. */ static boolean sourde;
    /** Un signal arrive dans ces pièces. null : l'inverse de ce qu'elle fait ; deux signaux à la fois n'en font qu'un. */
    static void commander(List<CadreBE.Noeud> l, Boolean marche) { if (sourde) return; Robot.signal(l, marche); for (var n : List.copyOf(l)) if (Univers.role(n.p().pose.id()) instanceof Machines.Role r && r.nature().telecommande() && r.interrupteur() && n.be().getLevel() instanceof ServerLevel m) { long t = m.getGameTime(); if (marche == null) { if (n.p().recu > t) continue; n.p().recu = t + 5; } Machines.basculer(n.be(), n.p(), marche == null ? !n.p().reglage.getBoolean("ouvert") : !marche); } else if (Univers.role(n.p().pose.id()) instanceof Machines.Role r && r.commandee() && n.be().getLevel() instanceof ServerLevel m) { long t = m.getGameTime(); if (marche == null) { if (n.p().recu > t) continue; n.p().recu = t + 5; } regler(n.be(), n.p(), marche == null ? arretee(n.p()) : marche); } }

    // --- travailler ------------------------------------------------------------------------------------------------------------------------------
    static void tour(ServerLevel l) {
        var m = TOUTES.get(l); if (m == null || m.isEmpty()) return; long t = l.getGameTime(); List<Map.Entry<Cle, Etat>> q = null; for (var e : m.entrySet()) if (e.getValue().prochain <= t) { if (q == null) q = new ArrayList<>(); q.add(e); }
        if (q != null) for (var e : q) { Cle k = e.getKey(); if (!l.isLoaded(k.pos) || !(l.getBlockEntity(k.pos) instanceof CadreBE b) || !(b.trouver(k.pose) instanceof Posee p) || !est(k.pose)) { cran(l, k, -1); m.remove(k); continue; } Etat x = e.getValue(); var r = Univers.role(k.pose.id()); int d = !r.nature().geste().isEmpty() ? Actionneur.avancer(l, b, p, k, x, t) : r.foreuse() != null ? Foreuse.avancer(l, b, p, k, x, t) : r.pince() ? Pince.avancer(l, b, p, t) : r.comptoir() ? Comptoir.avancer(l, b, p, t) : Poseuse.avancer(l, b, p); x.prochain = d < 0 ? Long.MAX_VALUE : t + d; }
    }
    private static final GameProfile MAIN = new GameProfile(UUID.nameUUIDFromBytes("nexus:foreuse".getBytes(StandardCharsets.UTF_8)), "[Foreuse]");
    static FakePlayer main(ServerLevel l) { return FakePlayerFactory.get(l, MAIN); }
    static void oublier(ServerLevel l, Cle k, Etat x) { if (x.bloc != null) { x.bloc = null; cran(l, k, -1); } }
    static void cran(ServerLevel l, Cle k, int n) { l.destroyBlockProgress(k.hashCode() | 1 << 30, cible(k.pos, k.pose), n); }
    static BlockPos cible(BlockPos p, Pose q) { return p.relative(q.dir()); }
    static void montrer(CadreBE b, Posee p, int e) { if (p.reglage.getInt("fore") == e && p.reglage.contains("fore")) return; p.reglage.putInt("fore", e); if (e == MINE && Univers.role(p.pose.id()).foreuse() != null) p.reglage.putBoolean("bouge", true); else p.reglage.remove("bouge"); b.rafraichir(); }

    // --- ce qu'elle tient ------------------------------------------------------------------------------------------------------------------------------
    static List<ItemStack> soute(Posee p) { return p.reglage.contains("soute") ? new ArrayList<>(Ligne.objets(p.reglage.getList("soute", Tag.TAG_COMPOUND), Univers.serveur().registryAccess())) : new ArrayList<>(); }
    static void garder(ServerLevel l, CadreBE b, Posee p, List<ItemStack> s) { s.removeIf(ItemStack::isEmpty); if (s.isEmpty()) p.reglage.remove("soute"); else p.reglage.put("soute", Ligne.objets(s, l.registryAccess())); b.setChanged(); }
    static ItemStack soute(ServerLevel l, Posee p, int i) { var s = soute(p); return i < s.size() ? s.get(i) : ItemStack.EMPTY; }
    static ItemStack retirer(ServerLevel l, CadreBE b, Posee p, int i, int n, boolean essai) { var s = soute(p); if (i >= s.size()) return ItemStack.EMPTY; int k = Math.min(n, s.get(i).getCount()); ItemStack r = s.get(i).copyWithCount(k); if (!essai) { s.get(i).shrink(k); garder(l, b, p, s); reveiller(b); } return r; }
    private Automate() {}
}
