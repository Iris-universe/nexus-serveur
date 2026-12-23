package nexus;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/** Un ensemble en main se pose d'un clic ; son plan, lui, ne se pose pas : il dit comment le monter. En l'air, les deux s'ouvrent. */
public class EnsembleItem extends Item {
    private final boolean plan;
    public EnsembleItem(boolean plan, Properties p) { super(p); this.plan = plan; }
    @Override public InteractionResult useOn(UseOnContext c) {
        Player j = c.getPlayer(); ItemStack s = c.getItemInHand(); if (j == null) return InteractionResult.PASS; if (plan) return InteractionResult.PASS; if (!j.mayBuild() || c.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.FAIL;
        var h = new BlockHitResult(c.getClickLocation(), c.getClickedFace(), c.getClickedPos(), c.isInside());
        if (c.getLevel().isClientSide) { var t = Ensemble.viser(c.getLevel(), j, s, h); return t == null || !t.ok() ? InteractionResult.FAIL : InteractionResult.SUCCESS; }
        if (!Ensemble.poser((ServerPlayer) j, s, h)) return InteractionResult.FAIL; Progres.fait((ServerPlayer) j, "ensemble"); return InteractionResult.CONSUME;
    }
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand h) { ItemStack s = j.getItemInHand(h); if (h != InteractionHand.MAIN_HAND || Ensemble.de(s) == null) return InteractionResultHolder.pass(s); if (l.isClientSide) nexus.client.EnsembleEcran.ouvrir(s); return InteractionResultHolder.sidedSuccess(s, l.isClientSide); }
    @Override public Component getName(ItemStack s) { Ensemble e = Ensemble.de(s); String n = e != null ? e.nom() : Paquet.de(s).copyTag().getCompound("ensemble").getString("nom"); return Component.literal(plan ? n.isEmpty() ? "Plan d'ensemble" : "Plan : " + n : n.isEmpty() ? "Ensemble" : n); }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> l, TooltipFlag f) {
        Ensemble e = Ensemble.de(s); if (e == null) { l.add(Component.literal("Une de ses pièces est inconnue ici").withStyle(ChatFormatting.GRAY)); return; } l.addAll(BionItem.lignes(e.effet()));
        int k = 0; var m = e.materiaux(); for (var x : m.entrySet()) { if (k++ == 9 && m.size() > 10) { l.add(Component.literal("… et " + (m.size() - 9) + " autres sortes").withStyle(ChatFormatting.DARK_GRAY)); break; } l.add(Component.literal((x.getValue() > 1 ? x.getValue() + " × " : "") + Ensemble.nomDe(x.getKey())).withStyle(ChatFormatting.DARK_GRAY)); }
        if (!e.mots().isEmpty()) l.add(Component.literal(e.mots()).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));   // on le trouve en tapant un de ces mots
        int[] t = e.taille(); l.add(Component.literal((plan ? "Clic : le monter avec tes pièces" : "Accroupi + molette : tourner") + " · " + t[0] + " × " + t[1] + " × " + t[2]).withStyle(ChatFormatting.DARK_GRAY));
    }
}
