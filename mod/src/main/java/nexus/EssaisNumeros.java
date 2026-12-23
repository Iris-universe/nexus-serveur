package nexus;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** Un numéro par exemplaire : ils suivent les piles dans tout ce que le jeu sait faire, une copie n'en a pas, et l'origine ne se laisse pas prendre deux fois. */
@GameTestHolder("nexus")
@PrefixGameTestTemplate(false)
public class EssaisNumeros {
    private static final KeyPair AUTRE; private static final String CLE; static { try { AUTRE = KeyPairGenerator.getInstance("Ed25519").generateKeyPair(); byte[] x = AUTRE.getPublic().getEncoded(); CLE = HexFormat.of().formatHex(x, x.length - 32, x.length); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    private static long suivant = 1000;
    private static byte[] signer(byte[] b) { try { Signature s = Signature.getInstance("Ed25519"); s.initSign(AUTRE.getPrivate()); s.update(b); return s.sign(); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    /** Une pile venue de « loin », avec de vrais numéros tout neufs. */
    private static ItemStack venu(GameTestHelper h, ItemStack s) { long a = suivant; suivant += s.getCount() + 5; long[] r = {a, a + s.getCount() - 1}; String e = Origine.empreinte((CompoundTag) s.save(h.getLevel().registryAccess())); s.set(Registre.CACHET.get(), new Cachet(CLE, "loin", e, List.of(new Cachet.Lot(r, "", signer(Cachet.dit("loin", e, "", r)), r)), null, 0)); return s; }
    private static ItemStack venu(GameTestHelper h, Item i, int n) { return venu(h, new ItemStack(i, n)); }
    private static long[] n(ItemStack s) { Cachet k = Numeros.de(s); return k == null ? Plages.VIDE : k.n(); }
    /** Autant de numéros que d'objets, jamais deux fois le même ; rend leur nombre. */
    private static long juste(GameTestHelper h, Collection<ItemStack> l, String quand) { long[] v = Plages.VIDE; long t = 0; for (ItemStack s : l) { if (s.isEmpty() || Numeros.de(s) == null) continue; long[] x = n(s); h.assertTrue(Plages.n(x) == s.getCount(), quand + " : " + s + " a " + Plages.n(x) + " numéros"); h.assertTrue(Plages.commun(v, x).length == 0, quand + " : un numéro deux fois, " + l); v = Plages.plus(v, x); t += s.getCount(); } return t; }
    private static ServerPlayer joueur(GameTestHelper h, GameType g) { ServerPlayer j = h.makeMockServerPlayerInLevel(); j.setGameMode(g); j.getInventory().clearContent(); var v = h.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)); j.setPos(v.x, v.y, v.z); return j; }
    private static void partir(ServerPlayer j) { j.getInventory().clearContent(); j.server.getPlayerList().remove(j); }

    @GameTest(template = "vide") public static void les_plages_comptent_juste(GameTestHelper h) {
        Random r = new Random(7); for (int t = 0; t < 4000; t++) {
            TreeSet<Long> a = new TreeSet<>(), b = new TreeSet<>(); long[] x = Plages.VIDE, y = Plages.VIDE; for (int i = r.nextInt(6); i >= 0; i--) { long d = 1 + r.nextInt(40), f = d + r.nextInt(6); x = Plages.plus(x, Plages.de(d, f)); for (long k = d; k <= f; k++) a.add(k); d = 1 + r.nextInt(40); f = d + r.nextInt(6); y = Plages.plus(y, Plages.de(d, f)); for (long k = d; k <= f; k++) b.add(k); }
            int n = r.nextInt(a.size() + 2); TreeSet<Long> m = new TreeSet<>(a), c = new TreeSet<>(a); m.removeAll(b); c.retainAll(b); List<Long> l = List.copyOf(a);
            h.assertTrue(Plages.bonnes(x) && liste(x).equals(l) && liste(Plages.moins(x, y)).equals(List.copyOf(m)) && liste(Plages.commun(x, y)).equals(List.copyOf(c)) && liste(Plages.premiers(x, n)).equals(l.subList(0, Math.min(n, l.size()))) && liste(Plages.derniers(x, n)).equals(l.subList(Math.max(0, l.size() - n), l.size())), "plages : " + a + " " + b + " " + n);
            Plages.Carte<Integer> q = new Plages.Carte<>(); Map<Long, Integer> v = new TreeMap<>(); for (int i = 0; i < 12; i++) { long d = 1 + r.nextInt(40), f = d + r.nextInt(8); int z = r.nextInt(3); long[] p = Plages.de(d, f); if (z == 0) q.oter(p); else q.mettre(p, z); for (long k = d; k <= f; k++) if (z == 0) v.remove(k); else v.put(k, z); }
            Map<Long, Integer> w = new TreeMap<>(); for (var e : q.dans(Plages.de(1, 60))) if (e.v() != null) for (long k = e.a(); k <= e.b(); k++) w.put(k, e.v()); h.assertTrue(w.equals(v), "carte : " + v + " / " + w);
        } h.succeed();
    }
    private static List<Long> liste(long[] p) { List<Long> l = new ArrayList<>(); for (int i = 0; i < p.length; i += 2) for (long k = p[i]; k <= p[i + 1]; k++) l.add(k); return l; }

    @GameTest(template = "vide") public static void un_cachet_ne_se_fabrique_pas(GameTestHelper h) throws Exception {
        var reg = h.getLevel().registryAccess(); ItemStack d = venu(h, Items.DIAMOND, 10); CompoundTag vrai = (CompoundTag) d.save(reg);
        h.assertTrue(garde(vrai), "le vrai est refusé"); CompoundTag c = vrai.copy(); c.putString("id", "minecraft:emerald"); h.assertTrue(!garde(c), "déplacé sur un autre objet");
        c = vrai.copy(); c.getCompound("components").putInt("minecraft:max_stack_size", 99); h.assertTrue(!garde(c), "contenu modifié"); c = vrai.copy(); lot(c).putLongArray("r", new long[]{1, 1_000_000}); h.assertTrue(!garde(c), "numéros inventés"); c = vrai.copy(); lot(c).putLongArray("n", new long[]{1, 3}); h.assertTrue(!garde(c), "un numéro hors du lot"); c = vrai.copy(); c.getCompound("components").getCompound("nexus:cachet").putString("u", "ici"); h.assertTrue(!garde(c), "un autre nom");
        c = vrai.copy(); c.getCompound("components").getCompound("nexus:cachet").putString("o", Origine.publique()); h.assertTrue(!garde(c), "au nom d'un autre"); byte[] s = lot(vrai).getByteArray("s").clone(); s[3] ^= 1; c = vrai.copy(); lot(c).putByteArray("s", s); h.assertTrue(!garde(c), "signature retouchée");
        for (Object x : new Object[]{"n'importe quoi", 3, new CompoundTag()}) { c = vrai.copy(); CompoundTag k = c.getCompound("components"); if (x instanceof String y) k.putString("nexus:cachet", y); else if (x instanceof Integer y) k.putInt("nexus:cachet", y); else k.put("nexus:cachet", new CompoundTag()); ItemStack z = ItemStack.parse(reg, c).orElse(ItemStack.EMPTY); h.assertTrue(!(x instanceof CompoundTag) || z.getCount() == 10, "un cachet illisible a mangé l'objet : " + z); }
        // usée, enchantée, renommée : c'est toujours la même épée
        ItemStack e = venu(h, Items.DIAMOND_SWORD, 1); e.setDamageValue(300); e.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Lame")); e.enchant(h.getLevel().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 3); h.assertTrue(garde((CompoundTag) e.save(reg)), "usée, enchantée et renommée, elle perd son cachet"); h.assertTrue(Origine.change(e, Numeros.de(e), h.getLevel().getServer()), "et rien ne dit qu'elle a changé");
        // une boîte et ce qu'elle contient ont chacune le leur
        ItemStack b = new ItemStack(Items.SHULKER_BOX); b.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(venu(h, Items.GOLD_INGOT, 5)))); b = venu(h, b); CompoundTag t = new CompoundTag(); t.putString("genre", "objet"); t.put("donnees", b.save(reg)); Origine.verifier(t); h.assertTrue(cachets(t) == 2, "boîte et contenu : " + t); b.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.NETHERITE_INGOT, 64), venu(h, Items.GOLD_INGOT, 5)))); t.put("donnees", b.save(reg)); Origine.verifier(t); h.assertTrue(cachets(t) == 2, "ce qu'on y ajoute n'est pas signé : " + t);
        // le jeu du joueur ne voit pas les numéros
        var o = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), reg); ItemStack.STREAM_CODEC.encode(o, d); ItemStack la = ItemStack.STREAM_CODEC.decode(o); h.assertTrue(n(la).length == 0 && ItemStack.matches(la, d) && Origine.ligne(la)[0].equals("✦ De « loin »"), "chez le joueur : " + la); h.succeed();
    }
    private static CompoundTag lot(CompoundTag c) { return c.getCompound("components").getCompound("nexus:cachet").getList("l", Tag.TAG_COMPOUND).getCompound(0); }
    private static boolean garde(CompoundTag c) { CompoundTag t = new CompoundTag(); t.putString("genre", "objet"); t.put("donnees", c.copy()); Origine.verifier(t); return cachets(t) == 1; }
    private static int cachets(CompoundTag t) { return t.toString().split("\"nexus:cachet\"", -1).length - 1; }

    /** Des milliers de clics au hasard dans un coffre : prendre, poser, séparer, glisser, échanger, tout ramasser, jeter. */
    @GameTest(template = "vide", batch = "numeros", timeoutTicks = 600) public static void les_numeros_suivent_les_clics(GameTestHelper h) {
        ServerPlayer j = joueur(h, GameType.SURVIVAL); SimpleContainer c = new SimpleContainer(27); for (int i = 0; i < 5; i++) c.setItem(i, venu(h, Items.DIAMOND, 64 - i * 9)); c.setItem(9, venu(h, Items.ENDER_PEARL, 16)); c.setItem(10, venu(h, Items.IRON_SWORD, 1)); c.setItem(11, new ItemStack(Items.DIAMOND, 40)); ChestMenu m = ChestMenu.threeRows(1, j.getInventory(), c); j.containerMenu = m; int[] fait = new int[ClickType.values().length];
        for (int graine = 0; graine < 6; graine++) { Random r = new Random(graine); for (int k = 0; k < 1500; k++) {
            ClickType t = List.of(ClickType.PICKUP, ClickType.PICKUP, ClickType.PICKUP, ClickType.QUICK_MOVE, ClickType.SWAP, ClickType.QUICK_CRAFT, ClickType.PICKUP_ALL, ClickType.THROW).get(r.nextInt(8)); int s = r.nextInt(m.slots.size()), b = r.nextInt(2); fait[t.ordinal()]++; if (t == ClickType.THROW && r.nextInt(8) > 0) continue;
            if (t == ClickType.QUICK_CRAFT) { if (m.getCarried().isEmpty()) continue; m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, b), t, j); for (int q = 1 + r.nextInt(9); q > 0; q--) m.clicked(r.nextInt(m.slots.size()), AbstractContainerMenu.getQuickcraftMask(1, b), t, j); m.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, b), t, j); }
            else if (t == ClickType.SWAP) m.clicked(s, r.nextInt(10) == 9 ? 40 : r.nextInt(9), t, j); else m.clicked(s, b, t, j); if (r.nextInt(400) == 0) Numeros.tour(j.server); List<ItemStack> l = new ArrayList<>(); for (Slot x : m.slots) l.add(x.getItem()); l.add(j.getOffhandItem()); l.add(m.getCarried()); juste(h, l, "clic " + k + " " + t); } }
        List<ItemStack> l = new ArrayList<>(); for (Slot x : m.slots) l.add(x.getItem()); l.add(j.getOffhandItem()); l.add(m.getCarried()); for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(j.blockPosition()).inflate(8))) { l.add(e.getItem()); e.discard(); } long t = juste(h, l, "à la fin"); h.assertTrue(t == 64 + 55 + 46 + 37 + 28 + 16 + 1, "il reste " + t); m.setCarried(ItemStack.EMPTY); j.containerMenu = j.inventoryMenu; partir(j); h.succeed();
    }

    /** Les coffres et machines des mods, au hasard : entonnoirs, tuyaux, essais à blanc. */
    @GameTest(template = "vide", batch = "numeros") public static void les_numeros_suivent_les_machines(GameTestHelper h) {
        List<IItemHandler> l = List.of(new InvWrapper(new SimpleContainer(6)), new ItemStackHandler(6), new InvWrapper(new SimpleContainer(4)) { @Override public int getSlotLimit(int i) { return 20; } }, new ItemStackHandler(3) { @Override public int getSlotLimit(int i) { return 10; } }); long[] tous = Plages.VIDE; long total = 0;
        for (int i = 0; i < 4; i++) { ItemStack s = venu(h, Items.DIAMOND, 64); total += 64; h.assertTrue(ItemHandlerHelper.insertItem(l.get(i % 2), s, false).isEmpty(), "ça n'entre pas"); } Random r = new Random(3);
        for (int k = 0; k < 6000; k++) { IItemHandler a = l.get(r.nextInt(4)), b = l.get(r.nextInt(4)); int i = r.nextInt(a.getSlots()), n = 1 + r.nextInt(64); ItemStack x = a.extractItem(i, n, true); if (x.isEmpty()) continue; ItemStack reste = r.nextBoolean() ? ItemHandlerHelper.insertItem(b, x, true) : ItemHandlerHelper.insertItemStacked(b, x, true); int va = x.getCount() - reste.getCount(); if (va == 0) continue; ItemStack y = a.extractItem(i, va, false), z = r.nextBoolean() ? ItemHandlerHelper.insertItem(b, y, false) : ItemHandlerHelper.insertItemStacked(b, y, false); if (!z.isEmpty()) z = ItemHandlerHelper.insertItem(a, z, false); h.assertTrue(z.isEmpty(), "reste " + z);
            List<ItemStack> p = new ArrayList<>(); for (IItemHandler q : l) for (int w = 0; w < q.getSlots(); w++) p.add(q.getStackInSlot(w)); h.assertTrue(juste(h, p, "tour " + k) == total, "perdus"); } h.succeed();
    }

    /** Le vrai jeu : une pile jetée par morceaux qui se réunit par terre, un entonnoir qui la ramasse, un coffre, un distributeur, une fournaise. */
    @GameTest(template = "vide", batch = "numeros", timeoutTicks = 500) public static void les_numeros_suivent_les_entonnoirs(GameTestHelper h) {
        BlockPos c = new BlockPos(1, 1, 1), e = c.above(), c2 = e.above(); h.setBlock(c, Blocks.CHEST); h.setBlock(e, Blocks.HOPPER); h.setBlock(c2, Blocks.CHEST); ChestBlockEntity haut = h.getBlockEntity(c2), bas = h.getBlockEntity(c); haut.setItem(0, venu(h, Items.DIAMOND, 7)); haut.setItem(5, venu(h, Items.DIAMOND, 6)); bas.setItem(3, venu(h, Items.DIAMOND, 60)); var l = h.getLevel(); var v = h.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1.2, 3.5)); ItemStack s = venu(h, Items.APPLE, 12); List<ItemEntity> t = new ArrayList<>(); for (int i = 0; i < 4; i++) { ItemEntity x = new ItemEntity(l, v.x, v.y, v.z, s.split(3), 0, 0, 0); x.setNoGravity(true); l.addFreshEntity(x); t.add(x); }
        h.succeedWhen(() -> { List<ItemStack> p = new ArrayList<>(); for (var b : List.of(haut, bas, (HopperBlockEntity) h.getBlockEntity(e))) for (int i = 0; i < b.getContainerSize(); i++) p.add(b.getItem(i)); h.assertTrue(juste(h, p, "entonnoir") == 73 && haut.isEmpty() && ((HopperBlockEntity) h.getBlockEntity(e)).isEmpty(), "pas fini"); var q = t.stream().filter(ItemEntity::isAlive).map(ItemEntity::getItem).toList(); h.assertTrue(q.size() == 1 && juste(h, q, "par terre") == 12, "pas réunis : " + q); });
    }

    @GameTest(template = "vide", batch = "numeros2", timeoutTicks = 200) public static void le_creatif_deplace_mais_ne_copie_pas(GameTestHelper h) {
        ServerPlayer j = joueur(h, GameType.CREATIVE); var m = j.inventoryMenu; ItemStack boite = new ItemStack(Items.SHULKER_BOX); boite.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(venu(h, Items.GOLD_INGOT, 5)))); m.getSlot(36).set(venu(h, Items.DIAMOND, 40)); m.getSlot(37).set(venu(h, Items.APPLE, 9)); m.getSlot(38).set(boite); long[] dia = n(m.getSlot(36).getItem()), pom = n(m.getSlot(37).getItem());
        var env = new Object() { ItemStack vu(int i) { var o = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), j.registryAccess()); ItemStack.OPTIONAL_STREAM_CODEC.encode(o, m.getSlot(i).getItem()); return ItemStack.OPTIONAL_STREAM_CODEC.decode(o); } void met(int i, ItemStack s) { j.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(i, s)); } };
        ItemStack d = env.vu(36), a = env.vu(37), b = env.vu(38); env.met(36, ItemStack.EMPTY); env.met(10, d.copyWithCount(25)); env.met(11, d.copyWithCount(15)); // déplacé, en deux
        env.met(38, ItemStack.EMPTY); env.met(12, b.copy()); ItemStack d2 = d.copyWithCount(25); env.met(37, d2); env.met(10, a.copy()); // échangés : la pose arrive avant la prise
        env.met(20, a.copy()); env.met(21, d.copyWithCount(64)); env.met(22, b.copy()); // copiés
        h.runAfterDelay(8, () -> {
            h.assertTrue(Plages.n(n(m.getSlot(11).getItem())) == 15 && Plages.n(n(m.getSlot(37).getItem())) == 25 && Arrays.equals(Plages.plus(n(m.getSlot(11).getItem()), n(m.getSlot(37).getItem())), dia), "déplacés : " + m.getSlot(11).getItem() + m.getSlot(37).getItem()); h.assertTrue(Arrays.equals(n(m.getSlot(10).getItem()), pom), "échangé : " + m.getSlot(10).getItem());
            h.assertTrue(Plages.n(n(Numeros.dedans(m.getSlot(12).getItem()).get(0))) == 5, "la boîte déplacée"); for (int i : new int[]{20, 21, 22}) h.assertTrue(!Numeros.marque(m.getSlot(i).getItem()) && !m.getSlot(i).getItem().isEmpty(), "une copie signée : " + i + " " + m.getSlot(i).getItem());
            // le clic molette dans un coffre, et la boîte
            SimpleContainer c = new SimpleContainer(27); c.setItem(0, venu(h, Items.DIAMOND, 3)); c.setItem(1, m.getSlot(12).getItem()); ChestMenu q = ChestMenu.threeRows(2, j.getInventory(), c); j.containerMenu = q; for (int i = 0; i < 2; i++) { q.clicked(i, 2, ClickType.CLONE, j); h.assertTrue(!q.getCarried().isEmpty() && !Numeros.marque(q.getCarried()) && Numeros.marque(c.getItem(i)), "clic molette : " + q.getCarried()); q.setCarried(ItemStack.EMPTY); } juste(h, List.of(c.getItem(0)), "l'original"); j.containerMenu = m; partir(j); h.succeed(); });
    }

    @GameTest(template = "vide", batch = "numeros2") public static void les_commandes_copient_sans_cachet(GameTestHelper h) {
        ServerPlayer j = joueur(h, GameType.SURVIVAL); BlockPos a = new BlockPos(1, 1, 3), b = new BlockPos(3, 1, 3); h.setBlock(a, Blocks.CHEST); h.setBlock(b, Blocks.CHEST); ChestBlockEntity c = h.getBlockEntity(a); c.setItem(0, venu(h, Items.DIAMOND, 12)); var src = j.server.createCommandSourceStack().withLevel(h.getLevel()).withSuppressedOutput(); String A = p(h, a), B = p(h, b); CompoundTag brut = c.saveWithoutMetadata(j.registryAccess());
        java.util.function.Consumer<String> cmd = x -> j.server.getCommands().performPrefixedCommand(src, x); java.util.function.Supplier<ItemStack> la = () -> ((ChestBlockEntity) h.getBlockEntity(b)).getItem(0); String moi = j.getStringUUID(), cachet = brut.getList("Items", 10).getCompound(0).getCompound("components").get("nexus:cachet").toString(), items = brut.get("Items").toString();
        String[] l = {"item replace block " + B + " container.0 from block " + A + " container.0", "item replace block " + B + " container.0 with diamond[nexus:cachet=" + cachet + "] 12", "data modify block " + B + " Items set from block " + A + " Items", "data merge block " + B + " {Items:" + items + "}", "clone " + A + " " + A + " " + B, "setblock " + B + " barrel{Items:" + items + "}", "loot replace block " + B + " container.0 1 mine " + A};
        for (String x : l) { h.setBlock(b, Blocks.AIR); h.setBlock(b, Blocks.CHEST); cmd.accept(x); ItemStack s = h.getBlockEntity(b) instanceof RandomizableContainerBlockEntity q ? q.getItem(0) : ItemStack.EMPTY; h.assertTrue(!s.isEmpty(), "n'a rien copié : " + x); h.assertTrue(!Numeros.marque(s), x + " a copié le cachet : " + s); h.assertTrue(juste(h, List.of(c.getItem(0)), x) == 12, "l'original a perdu le sien : " + x + " " + c.getItem(0)); }
        cmd.accept("execute as " + moi + " run give @s diamond[nexus:cachet=" + cachet + "] 5"); h.assertTrue(j.getInventory().countItem(Items.DIAMOND) == 5 && j.getInventory().items.stream().noneMatch(Numeros::marque), "/give avec un cachet : " + j.getInventory().items); cmd.accept("summon item " + B.replace(" ", " ") + " {Item:" + brut.getList("Items", 10).getCompound(0) + ",Tags:[\"copie\"]}"); var e = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(b)).inflate(3), x -> x.getTags().contains("copie")); h.assertTrue(e.size() == 1 && !Numeros.marque(e.get(0).getItem()), "/summon : " + e); e.forEach(ItemEntity::discard);
        // une structure, posée deux fois
        var st = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate(); st.fillFromWorld(h.getLevel(), h.absolutePos(a), new net.minecraft.core.Vec3i(1, 1, 1), true, null); h.setBlock(b, Blocks.AIR); st.placeInWorld(h.getLevel(), h.absolutePos(b), h.absolutePos(b), new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), h.getLevel().random, 2); h.assertTrue(la.get().getCount() == 12 && !Numeros.marque(la.get()), "structure : " + la.get());
        // changer autre chose dans le coffre, ou le déplacer : il garde les siens
        cmd.accept("data merge block " + A + " {CustomName:'\"Coffre\"'}"); h.assertTrue(juste(h, List.of(c.getItem(0)), "/data merge") == 12 && c.getItem(0).getCount() == 12, "/data merge a coûté son cachet : " + c.getItem(0)); h.setBlock(b, Blocks.AIR); cmd.accept("clone " + A + " " + A + " " + B + " replace move"); h.assertTrue(la.get().getCount() == 12 && juste(h, List.of(la.get()), "move") == 12, "/clone … move : " + la.get()); partir(j); h.succeed();
    }
    private static String p(GameTestHelper h, BlockPos b) { BlockPos q = h.absolutePos(b); return q.getX() + " " + q.getY() + " " + q.getZ(); }

    /** Un joueur ici : un numéro déjà dans ce monde, ou deux fois dans son sac, ne vaut qu'une fois ; et rien ne disparaît. */
    @GameTest(template = "vide", batch = "numeros2") public static void le_meme_numero_ne_vaut_qu_une_fois(GameTestHelper h) {
        ServerPlayer j = joueur(h, GameType.SURVIVAL), k = joueur(h, GameType.SURVIVAL); var I = j.getInventory(); ItemStack d = venu(h, Items.DIAMOND, 20); I.setItem(0, d.copy()); I.setItem(1, Numeros.sansCompter(d::copy)); I.setItem(2, venu(h, Items.APPLE, 4)); Numeros.compter(I.getItem(2), 9);
        Sejour.regarder(j, CLE, Sejour.ARRIVE); h.assertTrue(I.countItem(Items.DIAMOND) == 40 && I.countItem(Items.APPLE) == 9, "un objet a disparu"); h.assertTrue(signes(j, Items.DIAMOND) == 20 && signes(j, Items.APPLE) == 4, "signés : " + signes(j, Items.DIAMOND) + " diamants, " + signes(j, Items.APPLE) + " pommes");
        // le même, sur quelqu'un d'autre : premier servi ; puis donné pour de bon : il suit
        k.getInventory().setItem(0, Numeros.sansCompter(d::copy)); Sejour.regarder(k, CLE, Sejour.ARRIVE); h.assertTrue(k.getInventory().countItem(Items.DIAMOND) == 20 && signes(k, Items.DIAMOND) == 0, "l'autre exemplaire est signé"); k.getInventory().clearContent(); ItemStack x = I.getItem(0).split(20); k.getInventory().setItem(3, x); Sejour.regarder(k, "", Sejour.ICI); Sejour.regarder(j, "", Sejour.ICI); h.assertTrue(signes(k, Items.DIAMOND) == 20 && signes(j, Items.DIAMOND) == 0, "un don perd le cachet");
        // jeté par terre, il sort par une porte ; le même ne peut plus sortir ni servir ici, sauf s'il revient
        ItemStack y = k.getInventory().removeItem(3, 20); Sejour.regarder(k, "", Sejour.ICI); h.assertTrue(Sejour.objet(j.server, y, "", Sejour.ICI).isEmpty() && juste(h, List.of(y), "à la porte") == 20, "il ne sort pas entier"); CompoundTag t = new CompoundTag(); t.put("i", y.save(j.registryAccess())); Sejour.partis(j.server, t); ItemStack z = y.copy(), w = y.copy(); Sejour.objet(j.server, z, "", Sejour.ICI); h.assertTrue(!Numeros.marque(z) && z.getCount() == 20, "parti, il sert encore"); Sejour.objet(j.server, w, CLE, Sejour.ARRIVE); h.assertTrue(juste(h, List.of(w), "revenu") == 20 && Numeros.marque(w), "revenu, il ne vaut plus rien"); partir(j); partir(k); h.succeed();
    }
    private static long signes(ServerPlayer j, Item i) { return Passager.piles(j).stream().filter(s -> s.is(i) && Numeros.de(s) != null && (Numeros.de(s).etat & Cachet.FAUX) == 0).mapToInt(ItemStack::getCount).sum(); }

    /** Le registre de l'origine, avec des univers joués par l'essai. */
    @GameTest(template = "vide", batch = "numeros3") public static void l_origine_sait_ou_est_chacun(GameTestHelper h) throws Exception {
        String moi = Origine.publique(), B = "b".repeat(64), C = "c".repeat(64), D = "d".repeat(64); UUID p = UUID.randomUUID(), q = UUID.randomUUID(); long[] n = Sortis.prendre("essai/", p, 10); h.assertTrue(Arrays.equals(n, Sortis.prendre("essai/", p, 10)) && Arrays.equals(Plages.premiers(n, 4), Sortis.prendre("essai/", p, 4)) && Plages.commun(n, Sortis.prendre("essai/", q, 10)).length == 0, "le sac change de numéros");
        h.assertTrue(dit(B, n, p, moi, p) == 0, "de chez nous à B"); h.assertTrue(dit(C, n, p, B, p) == 0, "le même joueur, plus loin"); h.assertTrue(dit(C, n, null, B, p) == 0, "posé là-bas"); h.assertTrue(dit(D, n, q, B, q) == 2, "une copie sortie de B : on attend, puis on tranche"); h.assertTrue(dit(D, n, q, C, q) == 0, "le vrai, passé par C (injoignable, on le croit)"); long[] jamais = {n[1] + 5000, n[1] + 5000}; h.assertTrue(dit(B, new long[]{5, 6}, p, moi, p) == 0, "plus vieux que le registre : jamais un refus");
        var a = Sortis.rentrer(n, q, D, "essai/"); h.assertTrue(a.trop().length + a.attente().length == 0 && Arrays.equals(Sortis.prendre("essai/", q, 20), Plages.plus(Sortis.prendre("essai/", q, 20), n)), "rentré, il est à ce joueur"); long[] v = Sortis.prendre("", null, 3); h.assertTrue(dit(B, v, null, moi, null) == 0 && Sortis.rentrer(v, null, B, "").trop().length == 0, "un objet qui revient par une porte"); h.assertTrue(dit(B, v, null, moi, null) == 1, "rentré, son numéro est clos : le même ailleurs est une copie");
        long[] w = Sortis.prendre("", null, 5); dit(B, w, null, moi, null); CompoundTag l = new CompoundTag(); l.putLongArray("libre", w); Sortis.dire(B, l); h.assertTrue(dit(D, w, p, C, p) == 0, "rendu, au premier qui le montre"); l = new CompoundTag(); l.putLongArray("clos", w); Sortis.dire(D, l); h.assertTrue(dit(C, w, p, D, p) == 1, "mangé, il ne revient pas");
        // dix mille objets sortis, un par un, chez trois univers et vingt joueurs
        String e0 = Sortis.etat(); UUID[] js = new UUID[20]; for (int i = 0; i < 20; i++) js[i] = UUID.randomUUID(); Random r = new Random(1); long t0 = System.nanoTime(); Map<String, List<CompoundTag>> lots = new HashMap<>(); for (int i = 0; i < 10_000; i++) { CompoundTag c = new CompoundTag(); c.putLongArray("r", Sortis.prendre("", null, 1)); c.putString("de", moi); c.putUUID("p", js[r.nextInt(20)]); lots.computeIfAbsent(new String[]{B, C, D}[r.nextInt(3)], k -> new ArrayList<>()).add(c); } lots.forEach((k, x) -> { for (int i = 0; i < x.size(); i += 500) { ListTag z = new ListTag(); z.addAll(x.subList(i, Math.min(x.size(), i + 500))); CompoundTag c = new CompoundTag(); c.put("l", z); Sortis.dire(k, c); } }); com.mojang.logging.LogUtils.getLogger().info("nexus] registre : {} puis {} en {} ms", e0, Sortis.etat(), (System.nanoTime() - t0) / 1_000_000); h.succeed();
    }
    /** 0 : oui · 1 : en trop · 2 : en attente. */
    private static int dit(String qui, long[] r, UUID p, String de, UUID par) { CompoundTag q = new CompoundTag(), d = new CompoundTag(); ListTag l = new ListTag(); d.putLongArray("r", r); d.putString("de", de); if (p != null) d.putUUID("p", p); if (par != null) d.putUUID("par", par); l.add(d); q.put("l", l); CompoundTag o = Sortis.dire(qui, q); return o.getLongArray("trop").length > 0 ? 1 : o.getLongArray("attente").length > 0 ? 2 : 0; }
}
