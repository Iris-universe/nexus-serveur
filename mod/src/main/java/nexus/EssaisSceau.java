package nexus;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.*;
import net.neoforged.neoforge.gametest.*;

/** Le sceau : sa recette lit l'origine d'un objet, puis il ne tient que posé, engagé et sous tension. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisSceau {
    private static final BlockPos A = new BlockPos(1, 1, 1); private static final int NORD = Rot.de(Direction.NORTH);
    private static final KeyPair AUTRE; static { try { AUTRE = KeyPairGenerator.getInstance("Ed25519").generateKeyPair(); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    private static final String CLE; static { byte[] x = AUTRE.getPublic().getEncoded(); CLE = HexFormat.of().formatHex(x, x.length - 32, x.length); }
    /** Un diamant venu de « loin ». */
    private static ItemStack venu(boolean vrai) {
        try { String e = "0".repeat(32); Signature s = Signature.getInstance("Ed25519"); s.initSign(AUTRE.getPrivate()); s.update(("nexus/objet/1\nloin_12345678\n" + e).getBytes(StandardCharsets.UTF_8)); CompoundTag k = new CompoundTag(); k.putString("o", CLE); k.putString("u", vrai ? "loin_12345678" : "innocent"); k.putString("e", e); k.putString("s", HexFormat.of().formatHex(s.sign()));
            ItemStack d = new ItemStack(Items.DIAMOND); d.set(Registre.CACHET.get(), CustomData.of(k)); return d; } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    private static ItemStack n(String id) { return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Registre.id(id))); }
    private static ItemStack fabriquer(GameTestHelper h, ItemStack... l) { var g = CraftingInput.of(3, 3, java.util.stream.IntStream.range(0, 9).mapToObj(i -> i < l.length ? l[i] : ItemStack.EMPTY).toList()); return h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, g, h.getLevel()).map(r -> r.value().assemble(g, h.getLevel().registryAccess())).orElse(ItemStack.EMPTY); }

    @GameTest(template = "vide") public static void un_objet_venu_d_ailleurs_grave_le_sceau(GameTestHelper h) {
        ItemStack vierge = fabriquer(h, n("pico"), n("coque"), n("pogo"), new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.CRYING_OBSIDIAN), new ItemStack(Items.GOLD_INGOT));
        h.assertTrue(Sceau.ID.equals(vierge.get(Registre.ID_PIECE.get())), "pas de sceau vierge : " + vierge); ItemStack g = fabriquer(h, venu(true), vierge); CompoundTag s = Paquet.de(g).copyTag().getCompound("r").getCompound("sceau"); h.assertTrue(s.getString("o").equals(CLE) && s.getString("u").equals("loin_12345678"), "pas gravé : " + g);
        h.assertTrue(fabriquer(h, vierge, new ItemStack(Items.DIAMOND)).isEmpty() && fabriquer(h, vierge, venu(false)).isEmpty() && fabriquer(h, g, venu(true)).isEmpty() && fabriquer(h, vierge, venu(true), venu(true)).isEmpty(), "gravé avec un objet d'ici, un faux, deux fois, ou deux objets"); h.succeed();
    }
    @GameTest(template = "vide", timeoutTicks = 400, batch = "sceau") public static void il_ne_tient_que_pose_engage_et_sous_tension(GameTestHelper h) {
        Pose sceau = new Pose(Sceau.ID, 30, 0, 30, NORD), accus = new Pose("essai:batterie", 24, 0, 30, NORD); h.setBlock(A, Registre.CADRE.get()); CadreBE b = h.getBlockEntity(A); CompoundTag c = new CompoundTag(), r = new CompoundTag(); r.putInt("J", 50_000); c.put("r", r); var s = h.getLevel().getServer();
        h.assertTrue(b.ajouter(sceau, Paquet.de(fabriquer(h, venu(true), CadreBE.objet(Sceau.ID)))), "ne se pose pas"); var j = h.makeMockServerPlayerInLevel(); var v = new Voisins.Voisin("loin", "http://127.0.0.1:1", new byte[32], CLE); BlockPos p = h.absolutePos(A);
        h.startSequence().thenExecuteAfter(110, () -> { Sceau.toucher(j, p, b, b.trouver(sceau)); Sceau.revoir(s); h.assertTrue(Sceau.engage(p, b.trouver(sceau)) == null && !Sceau.banni(v), "un simple joueur l'engage"); s.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(j.getGameProfile(), 4, true)); Sceau.toucher(j, p, b, b.trouver(sceau)); })
        .thenExecuteAfter(4, () -> { Sceau.revoir(s); h.assertTrue(Sceau.engage(p, b.trouver(sceau)) != null, "un admin ne l'engage pas"); h.assertFalse(Sceau.banni(v), "sans courant, il scelle"); h.assertTrue(b.ajouter(accus, CustomData.of(c)), "batterie"); })
        .thenExecuteAfter(4, () -> { Sceau.revoir(s); h.assertTrue(Sceau.banni(v) && !v.passe() && b.trouver(sceau).on, "sous tension, il ne scelle pas"); h.assertTrue(Voisins.trop(v, new Adresse(Univers.id(), "minecraft:overworld", 0, 0, 0, ""), false) != null && Voisins.trop(v, new Adresse(Univers.id(), "minecraft:overworld", 0, 0, 0, ""), true) == null, "les nôtres doivent rentrer, eux seuls");
            Machines m = Machines.lire(Machines.de(h.getLevel()).save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess()); h.assertTrue(m.machines.stream().anyMatch(x -> x.sceaux.contains(new Sceau.Cible(CLE, "loin_12345678"))), "oublié au redémarrage"); b.retirerSeule(b.trouver(accus)); })
        .thenExecuteAfter(4, () -> { Sceau.revoir(s); h.assertFalse(Sceau.banni(v), "débranché, il scelle encore"); h.assertTrue(b.ajouter(accus, CustomData.of(c)), "batterie remise"); })
        .thenExecuteAfter(4, () -> { Sceau.revoir(s); h.assertTrue(Sceau.banni(v), "rebranché"); ItemStack q = b.retirerSeule(b.trouver(sceau)); h.assertTrue(b.ajouter(sceau, Paquet.de(q)), "reposé"); })
        .thenExecuteAfter(4, () -> { Sceau.revoir(s); h.assertFalse(Sceau.banni(v), "repris puis reposé, il faut le réengager"); Sceau.toucher(j, p, b, b.trouver(sceau)); })
        .thenExecuteAfter(4, () -> { Sceau.revoir(s); h.assertTrue(Sceau.banni(v), "réengagé"); h.getLevel().destroyBlock(p, false); })
        .thenExecuteAfter(4, () -> { Sceau.revoir(s); h.assertFalse(Sceau.banni(v), "cassé, il scelle encore"); s.getPlayerList().deop(j.getGameProfile()); s.getPlayerList().remove(j); h.succeed(); });
    }
}
