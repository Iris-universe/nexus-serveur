package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * L'établi : une pièce où l'on dessine un bion, où on l'essaie, et qui le fabrique avec de vrais composants.
 * Le brouillon est gardé dans la pièce (il la suit). Le joueur envoie un plan entier ; le serveur le relit, valeur par valeur, à chaque fois.
 * Pour brancher une autre machine (imprimante, poste à braser, PCB) : `Plan.besoin`, `Plan.plastique`, et `Plans.inscrire` qui rend la pièce à donner.
 */
public final class Etabli {
    static final String ESSAI = ":essai-"; static final int DUREE = 12000, ESSAIS_MAX = 64;
    /** Un prototype : il existe sur un établi, pas dans un sac. */
    public static boolean prototype(String id) { return id.contains(ESSAI); }
    /** {"montage": {"64": {"accroches": […], "prises": […]}}} : comment se montent ici les bions de cette taille. */
    static JsonObject verifier(JsonObject o) { if (o.has("montage")) for (var e : o.getAsJsonObject("montage").entrySet()) { int t = Integer.parseInt(e.getKey()); if (!Plan.TAILLES.contains(t)) throw new IllegalStateException("etabli : taille " + t); Montage.lire(e.getValue().getAsJsonObject(), List.of(t, t, t)); } return o; }

    private record Essai(ServerLevel l, BlockPos etabli, Pose sur, BlockPos pos, Pose pose, long fin) {}
    private static final List<Essai> ESSAIS = new ArrayList<>();
    static void vider() { ESSAIS.clear(); }

    // --- ouvrir ------------------------------------------------------------------------------------------------------------------------
    static byte[] brouillon(Posee e) { byte[] b = e.reglage.getByteArray("plan"); return b.length > 0 && Plan.deballer(b) != null ? b : new byte[0]; }
    static void ouvrir(ServerPlayer j, CadreBE b, Posee e) {
        // un plan en main : c'est lui qu'on ouvre
        byte[] p = PlanItem.octets(j.getMainHandItem()); montrer(j, b, e, p.length > 0 ? p : brouillon(e), "", true);
    }
    private static void montrer(ServerPlayer j, CadreBE b, Posee e, byte[] plan, String mot, boolean ouvre) { if (j.connection.hasChannel(Reseau.EtabliVu.T)) PacketDistributor.sendToPlayer(j, new Reseau.EtabliVu(b.getBlockPos(), e.pose, plan, mot, ouvre, ESSAIS.stream().anyMatch(x -> x.l == b.getLevel() && x.etabli.equals(b.getBlockPos()) && x.sur.equals(e.pose)))); }

    /** quoi : 0 garder le brouillon, 1 essayer, 2 ranger le prototype, 3 en faire un plan à garder, 4 fabriquer n fois, 5 commander ce qui manque pour n. */
    static String geste(ServerPlayer j, Reseau.EtabliGeste g) {
        var l = j.serverLevel(); if (!j.mayBuild() || j.isSpectator() || !l.isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 4) || !l.mayInteract(j, g.pos()) || Deplacement.verrou(l, g.pos()) || !(l.getBlockEntity(g.pos()) instanceof CadreBE b)) return "Trop loin";
        Posee e = b.trouver(g.pose()); var role = e == null ? null : Univers.role(e.pose.id()); if (role == null || role.etabli() == null) return "Pas un établi";
        if (g.quoi() == 2) { ranger(l, g.pos(), e.pose); montrer(j, b, e, new byte[0], "", false); return null; }
        Plan lu = Plan.deballer(g.plan()); if (lu == null) return dire(j, b, e, "Plan illisible");
        // la forme se calcule à côté ; le geste revient quand elle est là
        if (g.quoi() != 0 && !lu.prevoir(l.getServer(), () -> { if (!j.hasDisconnected() && lu.pret()) geste(j, g); })) return lu.enCours() || lu.pret() ? null : dire(j, b, e, Plan.ATTENDS); Plan p = signer(lu, j, e, g.base(), role.etabli()); String faux = p.relire(); if (faux != null && g.quoi() != 0) return dire(j, b, e, faux); byte[] z = p.emballer(); if (z.length > Plan.OCTETS_MAX) return dire(j, b, e, "Plan trop gros"); String non = null;
        if (g.quoi() != 0) {
            if (e.note > l.getGameTime()) return null; e.note = l.getGameTime() + 5; non = Plan.refus(p); if (non == null) non = switch (g.quoi()) { case 1 -> essayer(j, l, b, e, p); case 3 -> garder(j, p, z); case 4 -> fabriquer(j, p, g.n()); case 5 -> commander(j, p, g.n()); default -> "?"; };
        }
        // le brouillon reste sur l'établi, relu et signé
        e.reglage.putByteArray("plan", z); b.setChanged(); if (g.quoi() != 0) montrer(j, b, e, z, non == null ? switch (g.quoi()) { case 3 -> "Plan rangé dans ton sac"; case 4 -> "Fabriqué"; case 5 -> "Commandé : ça descend à ta droite"; default -> ""; } : non, false); return non;
    }
    private static String dire(ServerPlayer j, CadreBE b, Posee e, String mot) { montrer(j, b, e, new byte[0], mot, false); return mot; }

    /** Qui l'a fait, et sa version : jamais ce que dit le jeu du joueur. `base` est l'empreinte du plan d'où il est parti ; il faut l'avoir, sur l'établi ou dans son sac. */
    private static Plan signer(Plan lu, ServerPlayer j, Posee e, String base, JsonObject etabli) {
        Plan p = lu.copie(), de = null; List<byte[]> l = new ArrayList<>(); l.add(brouillon(e)); for (ItemStack s : j.getInventory().items) l.add(PlanItem.octets(s)); for (byte[] o : l) if (o.length > 0) { Plan q = Plan.deballer(o); if (q != null && q.empreinteContenu().equals(base)) { de = q; break; } }
        String moi = Plan.propre(j.getScoreboardName(), 32); p.auteurs.clear(); if (de != null) p.auteurs.addAll(de.auteurs); p.version = de == null ? 1 : de.version;
        boolean change = de == null || !de.empreinteContenu().equals(p.empreinteContenu()); if (change || p.auteurs.isEmpty()) { if (de != null && !de.auteurs.isEmpty()) p.version = Math.min(9999, de.version + 1); if (p.auteurs.isEmpty() || !p.auteurs.get(p.auteurs.size() - 1).equals(moi)) { if (p.auteurs.size() >= 8) p.auteurs.remove(1); p.auteurs.add(moi); } }
        JsonObject m = etabli.has("montage") ? etabli.getAsJsonObject("montage") : new JsonObject(); p.montage = m.has("" + p.mm) ? m.getAsJsonObject("" + p.mm).deepCopy() : null; return p;
    }

    // --- essayer -----------------------------------------------------------------------------------------------------------------------
    private static String essayer(ServerPlayer j, ServerLevel l, CadreBE b, Posee e, Plan p) {
        ranger(l, b.getBlockPos(), e.pose); if (ESSAIS.size() >= ESSAIS_MAX) return "Trop d'essais en cours sur ce serveur"; String k = Plans.inscrire(p, true); int[] d = Catalogue.bion(k).cases();
        // au milieu de l'établi, juste au-dessus, tourné vers le joueur
        int r = Rot.de(j.getDirection().getOpposite()); int dx = Rot.dim(r, d, Direction.Axis.X), dy = Rot.dim(r, d, Direction.Axis.Y), dz = Rot.dim(r, d, Direction.Axis.Z), haut = e.pose.max(Direction.Axis.Y); BlockPos pos = b.getBlockPos();
        if (haut + dy > Pose.N) { if (haut < Pose.N) { oublier(k); return "Pas la place au-dessus : pose l'établi plus bas"; } pos = pos.above(); haut = 0; }
        Pose q = new Pose(k, Math.clamp((e.pose.min(Direction.Axis.X) + e.pose.max(Direction.Axis.X) - dx) / 2, 0, Pose.N - dx), haut, Math.clamp((e.pose.min(Direction.Axis.Z) + e.pose.max(Direction.Axis.Z) - dz) / 2, 0, Pose.N - dz), r);
        boolean libre = q.valide() && l.isInWorldBounds(pos) && l.getEntitiesOfClass(LivingEntity.class, q.boite().move(pos).deflate(1e-3), x -> x.isAlive() && !x.isSpectator()).isEmpty() && (l.getBlockEntity(pos) instanceof CadreBE c ? c.libre(q) : l.getBlockState(pos).canBeReplaced() && l.getFluidState(pos).isEmpty());
        if (!libre) { oublier(k); return "Il y a déjà quelque chose sur l'établi"; }
        if (!(l.getBlockEntity(pos) instanceof CadreBE)) l.setBlock(pos, Registre.CADRE.get().defaultBlockState(), 11); if (!(l.getBlockEntity(pos) instanceof CadreBE c) || !c.ajouter(q)) { oublier(k); return "Il y a déjà quelque chose sur l'établi"; }
        ESSAIS.add(new Essai(l, b.getBlockPos().immutable(), e.pose, pos.immutable(), q, l.getGameTime() + DUREE)); Chaine.connaitre(p); l.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, .8f, 1.6f); return null;
    }
    private static void oublier(String k) { if (ESSAIS.stream().noneMatch(x -> x.pose.id().equals(k))) Univers.oublier(k); }
    private static void ranger(ServerLevel l, BlockPos p, Pose sur) { for (Essai x : List.copyOf(ESSAIS)) if (x.l == l && x.etabli.equals(p) && x.sur.equals(sur)) finir(x); }
    private static void finir(Essai x) { ESSAIS.remove(x); if (x.l.isLoaded(x.pos) && x.l.getBlockEntity(x.pos) instanceof CadreBE c) { Posee q = c.trouver(x.pose); if (q != null) c.retirerSeule(q); } oublier(x.pose.id()); }
    /** Un prototype vit dix minutes, sur son établi. */
    static void tour(MinecraftServer s) {
        if (ESSAIS.isEmpty() || s.getTickCount() % 20 != 0) return;
        for (Essai x : List.copyOf(ESSAIS)) if (x.l.getGameTime() > x.fin || x.l.isLoaded(x.pos) && x.l.isLoaded(x.etabli) && !(x.l.getBlockEntity(x.etabli) instanceof CadreBE b && b.trouver(x.sur) != null && x.l.getBlockEntity(x.pos) instanceof CadreBE c && c.trouver(x.pose) != null)) finir(x);
    }

    // --- garder, fabriquer ------------------------------------------------------------------------------------------------------------------
    private static String garder(ServerPlayer j, Plan p, byte[] z) {
        if (!j.hasInfiniteMaterials() && !prendre(j, Map.of(Items.PAPER, 1))) return "Il faut une feuille de papier"; Registre.donner(j, PlanItem.de(p, z)); return null;
    }
    static String fabriquer(ServerPlayer j, Plan p, int n) {
        if (n < 1 || n > 64) return "De 1 à 64"; if (Plans.regle.fabriquer().equals("personne") || Plans.regle.fabriquer().equals("admins") && !j.hasPermissions(2)) return "Cet univers ne laisse pas fabriquer";
        // une coque sortie de l'imprimante sert d'abord, et donne sa couleur au bion
        String carte = ""; ItemStack coques = ItemStack.EMPTY; for (ItemStack s : j.getInventory().items) if (s.getCount() >= n && coqueDe(s).equals(p.forme()) && Univers.connue(s.getOrDefault(Registre.ID_PIECE.get(), "")) instanceof Univers.Def d && Plans.est(d)) { Plan q = p.dans(Plan.lire(d.brut().getAsJsonObject("plan"))); if (q != null) { p = q; coques = s; break; } }
        String non = Plan.refus(p); if (non == null) non = Plans.plein(j, p); if (non != null) return non;
        if (!j.hasInfiniteMaterials()) { ItemStack elec = brasee(j, p, n); if (Circuit.brasee(elec.getOrDefault(Registre.ID_PIECE.get(), ""))) carte = elec.get(Registre.ID_PIECE.get()); if (p.libre() && elec.isEmpty()) return "Il te faut le circuit « " + p.dessin.carte.nom() + " »" + (n > 1 ? " en " + n + " exemplaires" : ""); Map<Item, Integer> m = new LinkedHashMap<>(); reste(p, elec).forEach((k, v) -> { if (v > 0) m.put(Registre.PIECES.get(k).get(), v * n); }); if (!coques.isEmpty()) m.remove(Registre.PIECES.get("coque").get()); if (!prendre(j, m)) return "Il manque des composants"; coques.shrink(n); elec.shrink(n); }
        ItemStack s = CadreBE.objet(Plans.inscrire(p, false)); { var b = Catalogue.bion(((BionItem) s.getItem()).id(s)); if (b != null) Monture.noter(s, Monture.neuf(b)); } if (carte.isEmpty() && p.libre()) carte = p.dessin.carte.cle(); if (!carte.isEmpty()) CarteRecette.noter(s, carte); Chaine.connaitre(p); s.setCount(n); Monture.creer(j, s); Registre.donner(j, s); Progres.fait(j, "inventer"); j.level().playSound(null, j.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, .6f, 1.5f); return null;
    }
    /** Ce qui manque dans le sac pour en faire n et les monter : composants, coque, et par connecteur sa plaque, quatre aimants, quatre vis. `m` : pour un seul, électronique brasée déjà ôtée. */
    public static Map<String, Integer> manque(Player j, Map<String, Integer> m, List<Connecteur> clips, int n, String forme) {
        Map<String, Integer> r = new LinkedHashMap<>(m); if (j.getInventory().items.stream().anyMatch(s -> s.getCount() >= n && coqueDe(s).equals(forme))) r.remove("coque");
        int c = (int) clips.stream().filter(Connecteur::plaque).count(); if (c > 0) { r.merge("connecteur", c, Integer::sum); r.merge("aimant_5", 4 * c, Integer::sum); r.merge("vis_m2", 4 * c, Integer::sum); }
        r.replaceAll((k, v) -> v * n - compter(j, Registre.PIECES.get(k).get())); r.values().removeIf(v -> v < 1); return r;
    }
    /** Le magasin d'à côté livre tout ce qui manque, d'un coup, à la droite du joueur. */
    static String commander(ServerPlayer j, Plan p, int n) {
        if (n < 1 || n > 64) return "De 1 à 64"; if (!Reseau.pres(j)) return "Il faut un magasin à côté"; ItemStack elec = brasee(j, p, n); if (p.libre() && elec.isEmpty()) return "Il te faut le circuit « " + p.dessin.carte.nom() + " »";
        var m = manque(j, reste(p, elec), p.connecteurs(), n, p.forme()); if (m.isEmpty()) return "Il ne manque rien"; if (Banque.de(j.server).commandes.stream().anyMatch(c -> c.a().equals(j.getUUID()) && c.panier().equals(m))) return "C'est déjà en route";
        BlockPos o = j.blockPosition().relative(j.getDirection().getClockWise(), 3); return Magasin.commander(j, m, o.getX(), o.getZ());
    }
    /** La forme de cette coque imprimée, ou rien. */
    public static String coqueDe(ItemStack s) { return s.is(Registre.PIECE.get()) ? Paquet.de(s).copyTag().getCompound("r").getString("coque") : ""; }
    /** n exemplaires de ce circuit-là, dans une pile du sac. */ public static ItemStack libre(Player j, String cle, int n) { for (ItemStack s : j.getInventory().items) if (s.getCount() >= n && s.is(Registre.PIECE.get()) && !s.has(Registre.ORIGINE.get()) && cle.equals(s.get(Registre.ID_PIECE.get()))) return s; return ItemStack.EMPTY; }
    /** L'électronique brasée du sac qui sert à ce plan, la plus complète, en n exemplaires ; vide : aucune. */
    public static ItemStack brasee(Player j, Plan p, int n) { if (p.libre()) return libre(j, p.dessin.carte.cle(), n); return brasee(j, p.besoin(), n); }
    public static ItemStack brasee(Player j, Map<String, Integer> p, int n) {
        ItemStack m = ItemStack.EMPTY; int plus = 0; for (ItemStack s : j.getInventory().items) { var l = s.getCount() >= n ? Electronique.dans(s) : List.<String>of(); if (l.size() > plus && reste(p, s).values().stream().allMatch(v -> v >= 0)) { plus = l.size(); m = s; } } return m;
    }
    /** Ce qu'il faut encore, une fois cette électronique prise. */
    public static Map<String, Integer> reste(Plan p, ItemStack elec) { if (p.libre()) { Map<String, Integer> m = p.besoin(); if (!elec.isEmpty()) for (String k : p.dessin.carte.ids()) m.merge(k, -1, Integer::sum); return m; } return reste(p.besoin(), elec); }
    public static Map<String, Integer> reste(Map<String, Integer> p, ItemStack elec) { Map<String, Integer> m = new LinkedHashMap<>(p); for (String k : Electronique.dans(elec)) m.merge(k, -1, (a, b) -> a + b); return m; }
    /** Tout, ou rien. */
    static boolean prendre(ServerPlayer j, Map<Item, Integer> m) {
        var sac = j.getInventory(); for (var e : m.entrySet()) if (compter(j, e.getKey()) < e.getValue()) return false;
        for (var e : m.entrySet()) { int k = e.getValue(); for (int i = 0; i < sac.getContainerSize() && k > 0; i++) { ItemStack s = sac.getItem(i); if (!simple(s, e.getKey())) continue; int q = Math.min(k, s.getCount()); s.shrink(q); k -= q; } } sac.setChanged(); return true;
    }
    private static boolean simple(ItemStack s, Item i) { return s.is(i); }
    public static int compter(Player j, Item i) { int n = 0; var sac = j.getInventory(); for (int k = 0; k < sac.getContainerSize(); k++) if (simple(sac.getItem(k), i)) n += sac.getItem(k).getCount(); return n; }
    private Etabli() {}

    /** Un plan qu'on garde, copie et donne : tout est dedans, il marche aussi dans un autre univers. */
    public static final class PlanItem extends Item {
        PlanItem(Properties p) { super(p); }
        static ItemStack de(Plan p, byte[] z) { ItemStack s = new ItemStack(Registre.PLAN.get()); CompoundTag t = new CompoundTag(); t.putByteArray("plan", z); s.set(Registre.DONNEES.get(), CustomData.of(t)); return s; }
        public static byte[] octets(ItemStack s) { if (!s.is(Registre.PLAN.get())) return new byte[0]; byte[] b = Paquet.de(s).copyTag().getByteArray("plan"); return b.length > 0 && Plan.deballer(b) != null ? b : new byte[0]; }
        @Override public net.minecraft.network.chat.Component getName(ItemStack s) { Plan p = Plan.deballer(octets(s)); return net.minecraft.network.chat.Component.literal(p == null ? "Plan vierge" : "Plan : " + p.nom); }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<net.minecraft.network.chat.Component> l, TooltipFlag f) {
            Plan p = Plan.deballer(octets(s)); if (p == null) return; var gris = net.minecraft.ChatFormatting.GRAY;
            l.add(net.minecraft.network.chat.Component.literal("● seulement une idée").withColor(0x9A8CFF).append(net.minecraft.network.chat.Component.literal(" · " + p.mm + " mm · version " + p.version).withStyle(net.minecraft.ChatFormatting.DARK_GRAY))); if (!p.auteurs.isEmpty()) l.add(net.minecraft.network.chat.Component.literal("De " + String.join(", puis ", p.auteurs)).withStyle(gris));
            if (!p.resume().isEmpty()) l.add(net.minecraft.network.chat.Component.literal(p.resume()).withStyle(gris)); StringJoiner j = new StringJoiner(", "); p.besoin().forEach((k, v) -> j.add((v > 1 ? v + " " : "") + Catalogue.PIECES.get(k).nom())); l.add(net.minecraft.network.chat.Component.literal(j + " · " + p.prix() + " cr").withStyle(net.minecraft.ChatFormatting.DARK_GRAY)); l.add(net.minecraft.network.chat.Component.literal("Clic droit sur un établi pour l'ouvrir").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
    }
}
