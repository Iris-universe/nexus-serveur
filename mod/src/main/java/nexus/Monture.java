package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Monter un connecteur à la main : la plaque sur la face, quatre aimants, quatre vis, trois fils à souder.
 * L'état est dans le réglage du bion (`mon` : un entier par connecteur, un bit par pièce). Pas de `mon` : tout est monté, comme avant.
 */
public final class Monture {
    /** Les bits : la plaque, les aimants (1 à 4), les vis (5 à 8), les fils +5V, DATA et GND (9 à 11). */
    public static final int PLAQUE = 1, AIMANTS = 0x1E, VIS = 0x1E0, FILS = 0xE00, TOUT = 0xFFF, BITS = 12;
    private static final String CLE = "nexus_montes"; private static final int RETENUS = 64;

    public static int etat(CompoundTag r, int n) { if (!r.contains("mon")) return TOUT; int[] m = r.getIntArray("mon"); return n < m.length ? m[n] & TOUT : TOUT; }
    /** Combien d'aimants et de vis il lui manque. */
    static int manque(int e) { return 8 - Integer.bitCount(e & (AIMANTS | VIS)); }
    /** Il tient sur un autre : la plaque est là, et la moitié au moins de ses aimants et de ses vis. */
    static boolean tient(int e) { return (e & PLAQUE) != 0 && manque(e) < 4; }
    /** Il tient mal : une secousse le détache. */ static boolean mou(int e) { return tient(e) && manque(e) > 0; }
    static boolean soude(int e) { return (e & FILS) == FILS; }
    public static String nom(int bit) { return bit == 0 ? "plaque" : bit < 5 ? "aimant" : bit < 9 ? "vis" : new String[]{"fil +5V", "fil DATA", "fil GND"}[bit - 9]; }
    /** Ce que ce geste prend dans le sac ; null : rien (un fil). */
    private static Item piece(int bit) { return bit > 8 ? null : Registre.PIECES.get(bit == 0 ? "connecteur" : bit < 5 ? "aimant_5" : "vis_m2").get(); }

    /** Un bion neuf : tous ses connecteurs à plaque restent à monter. Les petits de 16 viennent avec leur coque. */
    static CompoundTag neuf(Catalogue.Bion b) {
        CompoundTag r = new CompoundTag(); int[] m = new int[b.connecteurs().size()]; boolean un = false; for (int i = 0; i < m.length; i++) { boolean p = b.connecteurs().get(i).plaque(); m[i] = p ? 0 : TOUT; un |= p; } if (un) r.putIntArray("mon", m); return r;
    }
    static void noter(ItemStack s, CompoundTag r) { CompoundTag t = Paquet.de(s).copyTag(); if (r.isEmpty()) t.remove("r"); else t.put("r", r); if (t.isEmpty()) s.remove(Registre.DONNEES.get()); else s.set(Registre.DONNEES.get(), CustomData.of(t)); }
    public static CompoundTag reglage(ItemStack s) { return Paquet.de(s).copyTag().getCompound("r"); }
    /** Combien de ses connecteurs sont finis, et combien il en a ; {0, 0} : rien à monter. */
    public static int[] compte(ItemStack s) { CompoundTag r = reglage(s); if (!r.contains("mon") || !(s.getItem() instanceof BionItem i) || i.bion(s) == null) return new int[2]; int n = i.bion(s).connecteurs().size(), k = 0; for (int c = 0; c < n; c++) if (etat(r, c) == TOUT) k++; return new int[]{k, n}; }

    // --- les gestes -----------------------------------------------------------------------------------------------------------------------
    /** bit : 0 à 11, la pièce à mettre ou à enlever ; 12 : tout poser ; -1 : rien, dis-moi seulement où j'en suis. */
    static void geste(ServerPlayer j, Reseau.Monter g) {
        ItemStack s = j.getMainHandItem(); if (j.isSpectator() || !(s.getItem() instanceof BionItem i) || i.bion(s) == null) return; String mot = "";
        if (g.bit() >= 0) { mot = g.bit() == BITS ? tout(j, s, i.bion(s)) : un(j, s, i.bion(s), g.n(), g.bit(), g.met()); if (mot == null) mot = ""; }
        PacketDistributor.sendToPlayer(j, new Reseau.MonterVu(connu(j, i.id(s)), fer(j) == null, mot));
    }
    /** Une pièce, sur toute la pile tenue. null : c'est fait. */
    static String un(ServerPlayer j, ItemStack s, Catalogue.Bion b, int n, int bit, boolean met) {
        CompoundTag r = reglage(s); if (n < 0 || n >= b.connecteurs().size() || bit < 0 || bit >= BITS || !b.connecteurs().get(n).plaque()) return "Rien à monter là"; int e = etat(r, n), v = 1 << bit; if ((e & v) != 0 == met) return "";
        if (met && bit > 0 && (e & PLAQUE) == 0) return "La plaque d'abord"; if (!met && bit == 0 && e != PLAQUE) return "Enlève d'abord ce qui la tient"; if (bit > 8) { String non = fer(j); if (non != null) return non; }
        Item o = piece(bit); if (o != null && !j.hasInfiniteMaterials()) { if (!met) Registre.donner(j, new ItemStack(o, s.getCount())); else if (!Etabli.prendre(j, Map.of(o, s.getCount()))) return "Il te faut " + (s.getCount() > 1 ? s.getCount() + " x " : "") + Catalogue.PIECES.get(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(o).getPath()).nom(); }
        poser(r, b, n, met ? e | v : e & ~v); noter(s, r); if (met && (e | v) == TOUT) { Progres.fait(j, "monter"); creer(j, s); } if (met && (e | v) == TOUT) retenir(j, ((BionItem) s.getItem()).id(s)); j.level().playSound(null, j.blockPosition(), bit == 0 ? SoundEvents.COPPER_PLACE : bit < 5 ? SoundEvents.CHAIN_PLACE : bit < 9 ? SoundEvents.COPPER_TRAPDOOR_CLOSE : SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, bit > 8 ? .12f : .5f, bit > 8 ? 1.9f : 1.7f); return null;
    }
    /** Un bion dessiné à l'établi, qui réagit à quelque chose, et plus rien à y monter : le geste « creer ». Un kit du magasin n'en est pas un. */
    static void creer(ServerPlayer j, ItemStack s) { if (!reglage(s).contains("mon") && s.getItem() instanceof BionItem i && Univers.connue(i.id(s)) instanceof Univers.Def d && Plans.est(d) && !Etabli.prototype(i.id(s)) && Programme.de(i.id(s)) instanceof Programme.Bion p && Programme.agit(p.plan())) Progres.fait(j, "creer"); }
    private static void poser(CompoundTag r, Catalogue.Bion b, int n, int e) { int[] m = new int[b.connecteurs().size()]; boolean plein = true; for (int i = 0; i < m.length; i++) { m[i] = i == n ? e : etat(r, i); plein &= m[i] == TOUT; } if (plein) r.remove("mon"); else r.putIntArray("mon", m); }
    /** Tout ce qui manque d'un coup, si on a déjà monté le même. Ce qu'on n'a pas, ou les fils loin d'un fer, reste à faire. */
    static String tout(ServerPlayer j, ItemStack s, Catalogue.Bion b) {
        if (!connu(j, ((BionItem) s.getItem()).id(s))) return "Monte d'abord un connecteur à la main"; String non = null;
        for (int n = 0; n < b.connecteurs().size(); n++) for (int bit = 0; bit < BITS; bit++) if (b.connecteurs().get(n).plaque() && (etat(reglage(s), n) >> bit & 1) == 0) { String k = un(j, s, b, n, bit, true); if (k != null && !k.isEmpty() && (non == null || !k.equals("La plaque d'abord") && non.equals("La plaque d'abord"))) non = k; }
        return non;
    }

    // --- avoir déjà monté le même ---------------------------------------------------------------------------------------------------------
    /** Le même bion, quels que soient sa couleur et son auteur. */
    private static String cle(String id) { var d = Univers.connue(id); return d != null && Plans.est(d) ? Plan.lire(d.brut().getAsJsonObject("plan")).cle() : id; }
    private static ListTag retenus(Player j) { return j.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getList(CLE, Tag.TAG_STRING); }
    static boolean connu(ServerPlayer j, String id) { return j.hasInfiniteMaterials() || retenus(j).contains(StringTag.valueOf(cle(id))); }
    private static void retenir(ServerPlayer j, String id) { ListTag l = retenus(j); var k = StringTag.valueOf(cle(id)); if (l.contains(k)) return; l = l.copy(); l.add(k); while (l.size() > RETENUS) l.remove(0); CompoundTag p = j.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG); p.put(CLE, l); j.getPersistentData().put(Player.PERSISTED_NBT_TAG, p); }
    /** Les fils se soudent près d'un fer alimenté. null : il y en a un. */
    private static String fer(ServerPlayer j) { return j.hasInfiniteMaterials() ? null : Brasage.pret(j); }

    // --- une secousse ------------------------------------------------------------------------------------------------------------------------
    static boolean mou(Posee p) { if (!p.reglage.contains("mon")) return false; for (int e : p.reglage.getIntArray("mon")) if (mou(e)) return true; return false; }
    /** Une pièce qui ne tient que par des connecteurs mal montés, et sous laquelle il n'y a rien, tombe. */
    static void secouer(ServerLevel l, CadreBE b) {
        List<Posee> p = new ArrayList<>(b.poses()); p.sort(Comparator.comparingInt(x -> x.pose.volume()));
        for (Posee x : p) { if (x.pose.cage() || x.pose.bion() == null || !b.poses().contains(x) || !Connecteur.pendue(b, x) || assise(l, b, x)) continue; ItemStack o = b.retirer(x); if (o.isEmpty()) continue; Vec3 v = x.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos())); var e = new ItemEntity(l, v.x, v.y, v.z, o, 0, 0, 0); e.setDefaultPickUpDelay(); l.addFreshEntity(e); l.playSound(null, b.getBlockPos(), SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, .6f, 1.4f); }
    }
    /** Posée sur le sol : elle ne tombe pas. */
    private static boolean assise(ServerLevel l, CadreBE b, Posee x) { BlockPos q = b.getBlockPos().below(); return x.pose.mm(net.minecraft.core.Direction.Axis.Y) <= 2 && l.getBlockState(q).isFaceSturdy(l, q, net.minecraft.core.Direction.UP); }
    private Monture() {}
}
