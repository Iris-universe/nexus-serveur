package nexus;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/** Un bion en main : il se pose sur la grille, dans une cage, sur un tuyau ou en bloc selon ce qu'il est. */
public class BionItem extends Item {
    private final String id;
    /** id null : l'objet générique des univers, son nom est dans la donnée. */
    public BionItem(String id, Properties p) { super(p); this.id = id; }
    public String id(ItemStack s) { return id != null ? id : s.getOrDefault(Registre.ID_PIECE.get(), ""); }
    /** null : une pièce qu'aucun univers connu ne décrit. */
    public Catalogue.Bion bion(ItemStack s) { return Catalogue.bion(id(s)); }

    /** Un outil d'univers agit avant le bloc visé : pas de coffre qui s'ouvre sous le bâton. */
    @Override public InteractionResult onItemUseFirst(ItemStack s, UseOnContext c) { if (!Envoi.outil(s) || c.getPlayer() == null || c.getLevel() instanceof net.minecraft.server.level.ServerLevel l && Serrure.laisse(l, c.getClickedPos(), id(s))) return InteractionResult.PASS; if (c.getPlayer() instanceof ServerPlayer j && c.getHand() == InteractionHand.MAIN_HAND) Envoi.viser(j); return InteractionResult.sidedSuccess(c.getLevel().isClientSide); }
    @Override public InteractionResult useOn(UseOnContext c) {
        Player j = c.getPlayer(); Level l = c.getLevel();
        if (j == null || !j.mayBuild()) return InteractionResult.FAIL;
        // sur la grille : le joueur envoie ce qu'il a vu (Reseau.Poser), le serveur n'a rien à deviner ici
        var b = bion(c.getItemInHand()); if (b == null) return InteractionResult.FAIL;
        if (b.id().equals("cubion") && l.getBlockState(c.getClickedPos()).is(Registre.TUYAU.get())) return CubionTuyau.poser(l, c.getClickedPos(), j, c.getItemInHand());
        if (b.surGrille()) return l.isClientSide && c.getHand() == InteractionHand.MAIN_HAND ? nexus.client.NexusClient.poser() : InteractionResult.PASS;
        BlockPos p = c.getClickedPos();
        if (!l.getBlockState(p).is(Registre.TUYAU.get())) return InteractionResult.FAIL;
        if (!l.isClientSide) { CubionTuyau e = new CubionTuyau(Registre.CUBION_TUYAU.get(), l); e.poserSur(p); e.garnir(1, 2); l.addFreshEntity(e); }
        l.playSound(j, p, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.8f, 1.3f);
        c.getItemInHand().consume(1, j);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    /** Côté serveur : tout est revérifié, puis posé d'un coup. */
    static boolean poser(ServerPlayer j, BlockPos pos, Pose p) {
        Level l = j.level(); ItemStack m = j.getMainHandItem();
        if (!(m.getItem() instanceof BionItem b) || !b.id(m).equals(p.id()) || !j.mayBuild() || !j.canInteractWithBlock(pos, 1) || Deplacement.verrou(l, pos) || !Grille.possible(l, pos, p, j, m)) return false;
        if (!(l.getBlockEntity(pos) instanceof CadreBE) && !l.setBlock(pos, Registre.CADRE.get().defaultBlockState(), 11)) return false;
        if (!(l.getBlockEntity(pos) instanceof CadreBE c) || !c.ajouter(p, Paquet.de(m))) return false;
        if (Serrure.garde(j, c, c.trouver(p))) { c.retirer(c.trouver(p)); return false; }
        if (p.montee() || Connecteur.accroche(l, pos, p, Monture.reglage(m))) { c.fondre(p); if (!p.cage()) Progres.fait(j, "aimanter"); l.playSound(null, pos, SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.7f, 1.9f); } else l.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.8f, 1.3f);
        Comptoir.signer(c, j); Serrure.signer(c, j); l.gameEvent(j, GameEvent.BLOCK_PLACE, pos);
        for (Posee k : c.poses()) if (k.pose.id().equals("cubion") && !Montage.portees(c.poses(), k).isEmpty()) { Progres.fait(j, "cubion"); break; }
        m.consume(1, j);
        return true;
    }
    @Override public Component getName(ItemStack s) { var b = bion(s); return Component.literal(b != null ? b.nom() : id(s).isEmpty() ? "Pièce" : id(s)); }
    /** En l'air avec une pièce d'univers : elle fait ce que l'univers d'ici a décidé. */
    @Override public InteractionResultHolder<ItemStack> use(Level l, Player j, InteractionHand h) {
        ItemStack s = j.getItemInHand(h); var b = bion(s); if (Tenue.place(s) >= 0) return Tenue.enfiler(l, j, h);
        if (b != null && b.outil()) { if (j instanceof ServerPlayer p && h == InteractionHand.MAIN_HAND) Envoi.viser(p); return InteractionResultHolder.sidedSuccess(s, l.isClientSide); }
        if (b == null || !b.venue() || !b.bouton()) return InteractionResultHolder.pass(s);
        if (l instanceof net.minecraft.server.level.ServerLevel m) { Univers.faire("utiliser", b.id(), m, j.getEyePosition().add(j.getLookAngle()), j, null, null); j.getCooldowns().addCooldown(this, 10); }
        return InteractionResultHolder.sidedSuccess(s, l.isClientSide);
    }
    /** Un vêtement va dans sa case d'armure. */
    @Override public net.minecraft.world.entity.EquipmentSlot getEquipmentSlot(ItemStack s) { int p = Tenue.place(s); return p < 0 ? null : Tenue.place(p); }
    @Override public boolean canEquip(ItemStack s, net.minecraft.world.entity.EquipmentSlot c, net.minecraft.world.entity.LivingEntity e) { return Tenue.place(s) >= 0 ? Tenue.place(Tenue.place(s)) == c : super.canEquip(s, c, e); }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> l, TooltipFlag f) { if (bion(s) == null) { l.add(Component.literal("Souvenir d'un univers inconnu ici").withStyle(ChatFormatting.GRAY)); return; } infos(bion(s), l); CompoundTag r = Paquet.de(s).copyTag().getCompound("r"); if (r.contains("g")) l.add(Component.literal("● ").withColor(Math.max(0, Imprimante.teinte(r))).append(Component.literal(r.getInt("g") + " g de filament").withStyle(ChatFormatting.GRAY))); if (r.contains("J")) l.add(Component.literal(Machines.energie(Machines.joules(r)) + (b(s) ? " de combustible" : " en réserve")).withStyle(ChatFormatting.GRAY)); if (r.contains("soute")) { int n = 0; for (var x : r.getList("soute", 10)) n += Math.max(1, ((CompoundTag) x).getInt("count")); l.add(Component.literal(n + " objets dedans").withStyle(ChatFormatting.GRAY)); } if (r.getBoolean("use")) l.add(Component.literal("Usée").withColor(0xD6A24E)); if (r.contains("disque")) l.add(Component.literal("Des fichiers dessus").withStyle(ChatFormatting.GRAY)); if (r.contains("sceau")) l.add(Component.literal("Scelle « " + Origine.court(r.getCompound("sceau").getString("u")) + " »").withColor(0xB7A6FF)); if (r.contains("etain")) l.add(Component.literal(r.getInt("etain") / 10 + "," + r.getInt("etain") % 10 + " g d'étain").withStyle(ChatFormatting.GRAY)); var bra = r.contains("bra") ? Brasage.sur(r.getCompound("bra")) : null; if (bra != null) l.add(Component.literal("En cours : " + Electronique.texte(bra.ids)).withStyle(ChatFormatting.GRAY)); if (bion(s).venue()) l.add(Component.literal(id(s)).withStyle(ChatFormatting.DARK_GRAY)); int[] mo = Monture.compte(s); if (mo[1] > 0) l.add(Component.literal("Connecteurs montés : " + mo[0] + " sur " + mo[1] + " · regarde-le pour les monter").withColor(0xFF9A3D)); int n = Paquet.contenu(Paquet.de(s)).size(); if (n > 0) l.add(Component.literal(n + (n > 1 ? " pièces dedans" : " pièce dedans")).withStyle(ChatFormatting.GRAY)); }
    private boolean b(ItemStack s) { return bion(s).foyer(); }
    /** Une phrase d'infobulle, en lignes courtes : elle ne barre pas l'écran. */
    public static List<Component> lignes(String s) {
        List<Component> l = new java.util.ArrayList<>(); StringBuilder b = new StringBuilder(); for (String m : s.split(" ")) { if (b.length() > 0 && b.length() + m.length() > 44) { l.add(Component.literal(b.toString()).withStyle(ChatFormatting.GRAY)); b.setLength(0); } b.append(b.length() == 0 ? "" : " ").append(m); }
        if (b.length() > 0) l.add(Component.literal(b.toString()).withStyle(ChatFormatting.GRAY)); return l;
    }
    static void infos(Catalogue.Bion b, List<Component> l) {
        l.add(Component.literal("● " + b.etatEnClair()).withColor(b.couleur()).append(Component.literal(" · " + b.mm() + " mm").withStyle(ChatFormatting.DARK_GRAY)));
        l.addAll(lignes(b.effet()));
    }
}
