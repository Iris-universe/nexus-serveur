package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.world.level.levelgen.Heightmap;

/** Le magasin stellaire : on commande des pièces, un vaisseau les pose là où on a dit. */
public final class Magasin {
    public static final int DELAI = 20 * 60, /** Il attend ta machine : il n'est pas loin. */ PRESSE = 20 * 10, PAR_LIGNE = 64, EN_ROUTE_MAX = 5, LOIN = 30_000_000;
    /** Ce que le magasin rachète (crédits par objet). */
    public static final Map<String, Integer> RACHAT = new LinkedHashMap<>();
    static {
        RACHAT.put("copper_ingot", 1); RACHAT.put("redstone", 1); RACHAT.put("lapis_lazuli", 1); RACHAT.put("quartz", 1); RACHAT.put("iron_ingot", 2); RACHAT.put("amethyst_shard", 2);
        RACHAT.put("gold_ingot", 5); RACHAT.put("emerald", 20); RACHAT.put("diamond", 40);
        RACHAT.put("nexus:lingot_etain", 2); RACHAT.put("nexus:silicium", 2); RACHAT.put("nexus:lingot_lithium", 4); RACHAT.put("nexus:lingot_neodyme", 6);
    }
    /** Vaisseaux en l'air (perdus à l'arrêt du serveur, pas la commande : elle reste dans la banque). */
    private static final Set<UUID> EN_VOL = new HashSet<>();

    public static long prix(Map<String, Integer> panier) { long t = 0; for (var e : panier.entrySet()) t += (long) Catalogue.prix(e.getKey()) * e.getValue(); return t; }

    /** null = commande passée ; sinon la raison du refus. Tout est revérifié ici : le client ne décide de rien. */
    public static String commander(ServerPlayer j, Map<String, Integer> panier, int x, int z) { return commander(j, panier, x, z, Contrats.actifs() && Contrats.de(j.server).choisi(j.getUUID()) != null ? Math.min(DELAI, PRESSE) : DELAI); }
    public static String commander(ServerPlayer j, Map<String, Integer> panier, int x, int z, int delai) {
        if (panier.isEmpty()) return "Panier vide";
        for (var e : panier.entrySet()) if (Catalogue.prix(e.getKey()) < 1 || Ensembles.est(e.getKey()) && Ensembles.objet(e.getKey()).isEmpty() || e.getValue() < 1 || e.getValue() > PAR_LIGNE) return "Commande refusée";
        Set<Famille> f = Contrats.de(j.server).fermes(j); for (String k : panier.keySet()) if (Contrats.ferme(f, k) instanceof Famille r) return "Rayon fermé : " + r.nom;
        ServerLevel l = j.serverLevel();
        if (Math.abs((long) x) > LOIN || Math.abs((long) z) > LOIN || !l.getWorldBorder().isWithinBounds(new BlockPos(x, 64, z))) return "Hors du monde";
        if (l.dimensionType().hasCeiling()) return "Un vaisseau ne descend pas sous un plafond";
        Banque b = Banque.de(j.server);
        if (b.commandes.stream().filter(c -> c.a().equals(j.getUUID())).count() >= EN_ROUTE_MAX) return EN_ROUTE_MAX + " commandes déjà en route";
        if (!b.prendre(j.getUUID(), prix(panier))) return "Pas assez de crédits";
        b.commandes.add(new Banque.Commande(UUID.randomUUID(), j.getUUID(), l.dimension(), new BlockPos(x, 0, z), j.server.overworld().getGameTime() + delai, new LinkedHashMap<>(panier)));
        b.setDirty(); Progres.fait(j, "commander"); Contrats.achete(j, panier.keySet());
        return null;
    }
    /** Le nom court pour un objet du jeu, le nom complet pour un autre. */
    public static Item rachete(String id) { return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)); }
    static Integer rachat(net.minecraft.resources.ResourceLocation id) { return RACHAT.get(id.getNamespace().equals("minecraft") ? id.getPath() : id.toString()); }
    public static String vendre(ServerPlayer j, String id) {
        Integer p = RACHAT.get(id);
        if (p == null) return "Pas racheté ici";
        Item it = rachete(id);
        Banque b = Banque.de(j.server);
        long jour = j.server.overworld().getDayTime() / 24000;
        int max = (int) Math.min(64, b.resteAVendre(j.getUUID(), jour) / p);
        if (max <= 0) return "Assez vendu pour aujourd'hui";
        Inventory inv = j.getInventory();
        int n = inv.clearOrCountMatchingItems(s -> s.is(it) && s.getComponentsPatch().isEmpty(), max, j.inventoryMenu.getCraftSlots());
        if (n == 0) return "Tu n'en as pas";
        b.vendu(j.getUUID(), jour, (long) n * p);
        j.containerMenu.broadcastChanges();
        return null;
    }

    /** Où il se pose : par terre. Avec une hauteur (celle du joueur), au plus près d'elle : sur le feuillage s'il est debout dessus, sur le toit s'il est dessus. */
    static BlockPos sol(ServerLevel l, BlockPos ou) {
        if (ou.getY() != 0) for (int n = 0; n < 24; n++) { BlockPos p = ou.above(n % 2 == 0 ? -n / 2 : n / 2 + 1); if (l.getBlockState(p).canBeReplaced() && l.getFluidState(p).isEmpty() && !l.getBlockState(p.below()).getCollisionShape(l, p.below()).isEmpty() && (n < 3 || !l.getBlockState(p.below()).is(net.minecraft.tags.BlockTags.LEAVES)) /* du feuillage plus haut qu'un pas : perché là, personne ne l'atteint */ && l.getBlockState(p.above()).canBeReplaced()) return p; }
        return l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ou);
    }
    /** Une fois par seconde : les commandes prêtes dont l'endroit est chargé. Rien n'est chargé exprès. */
    static void tour(MinecraftServer s) {
        if (s.getTickCount() % 20 != 0) return;
        Banque b = Banque.de(s);
        long t = s.overworld().getGameTime();
        for (Banque.Commande c : List.copyOf(b.commandes)) {
            if (t < c.prete() || EN_VOL.contains(c.id())) continue;
            ServerLevel l = s.getLevel(c.monde());
            if (l == null || !l.isPositionEntityTicking(c.ou())) continue;
            int y = sol(l, c.ou()).getY();
            Vaisseau v = new Vaisseau(Registre.VAISSEAU.get(), l);
            v.partir(c.id(), c.ou().getX() + 0.5, y, c.ou().getZ() + 0.5);
            if (l.addFreshEntity(v)) EN_VOL.add(c.id());
        }
    }
    /** Le vaisseau touche le sol : le colis est posé, et seulement là la commande est rayée. */
    static boolean deposer(ServerLevel l, UUID id) {
        Banque b = Banque.de(l.getServer());
        Banque.Commande c = b.commandes.stream().filter(k -> k.id().equals(id)).findFirst().orElse(null);
        if (c == null) return true;
        BlockPos p = sol(l, c.ou());
        while (p.getY() < l.getMaxBuildHeight() && !l.getBlockState(p).canBeReplaced()) p = p.above();
        if (p.getY() >= l.getMaxBuildHeight() || !l.setBlockAndUpdate(p, Registre.COLIS.get().defaultBlockState())) return false;
        if (l.getBlockEntity(p) instanceof ColisBE k) k.remplir(c.a(), c.panier());
        b.commandes.remove(c); b.setDirty();
        ServerPlayer j = l.getServer().getPlayerList().getPlayer(c.a());
        if (j != null) j.displayClientMessage(Component.literal("Colis posé en " + p.getX() + " " + p.getY() + " " + p.getZ()), true);
        return true;
    }
    /** Ce qui sort du colis : des accus pleins, comme dans un ensemble. Vides, on ne sait pas pourquoi rien ne marche. */
    static ItemStack livre(String id) {
        ItemStack s = CadreBE.objet(id); if (s.getItem() instanceof BionItem && Univers.role(id) instanceof Machines.Role r && r.reserve() != null && !Monture.reglage(s).contains("J")) { var t = Monture.reglage(s); t.putInt("J", r.reserve()[0]); Monture.noter(s, t); } return s;
    }
    static void atterri(UUID id) { EN_VOL.remove(id); }
    static void vider() { EN_VOL.clear(); }
    private Magasin() {}
}
