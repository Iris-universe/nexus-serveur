package nexus;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Envoyer quelque chose vers une adresse, sans porte : l'action `envoyer` d'une pièce qu'on tient (`outil`), sur ce qu'elle vise.
 * L'univers dit où (`vers`), jusqu'où elle touche (`portee`), et si les joueurs sont concernés (`joueurs` : non, admin ou oui). Rien n'est détruit : ça arrive là-bas, intact.
 */
final class Envoi {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Des endroits que ni un outil ni une remise à l'origine ne touchent : `protege` dans univers.json. */
    record Garde(String dim, BoundingBox z) {}
    static volatile List<Garde> gardes = List.of();
    static List<Garde> lireGardes(JsonObject u) {
        List<Garde> l = new ArrayList<>(); for (JsonElement e : Univers.liste(u, "protege")) { JsonObject o = e.getAsJsonObject(); JsonArray a = o.getAsJsonArray("de"), b = o.getAsJsonArray("a"); if (!o.has("dimension") || a == null || b == null || a.size() != 3 || b.size() != 3) throw new IllegalStateException("protege : dimension, « de » [x, y, z] et « a » [x, y, z]"); l.add(new Garde(o.get("dimension").getAsString(), BoundingBox.fromCorners(new Vec3i(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()), new Vec3i(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt())))); }
        return List.copyOf(l);
    }
    static boolean protege(ServerLevel l, BlockPos p, ServerPlayer j) { String d = Acces.nom(l); for (Garde g : gardes) if (g.dim.equals(d) && g.z.isInside(p)) return true; return j != null && l.getServer().isUnderSpawnProtection(l, p, j); }
    static ServerLevel monde(net.minecraft.server.MinecraftServer s, String d) { ResourceLocation r = ResourceLocation.tryParse(d); return r == null ? null : s.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, r)); }
    static String nom(ServerPlayer j) { return j == null ? "console" : j.getScoreboardName(); }

    static void brancher(IEventBus jeu) {
        // ce qui est en plein déplacement ne bouge pas d'une autre façon
        jeu.addListener(EventPriority.HIGHEST, (BlockEvent.BreakEvent e) -> { if (e.getLevel() instanceof ServerLevel l && Deplacement.verrou(l, e.getPos())) e.setCanceled(true); });
        jeu.addListener(EventPriority.HIGHEST, (BlockEvent.EntityPlaceEvent e) -> { if (e.getLevel() instanceof ServerLevel l && Deplacement.verrou(l, e.getPos())) e.setCanceled(true); });
        jeu.addListener(EventPriority.HIGHEST, (BlockEvent.FluidPlaceBlockEvent e) -> { if (e.getLevel() instanceof ServerLevel l && Deplacement.verrou(l, e.getPos())) e.setNewState(e.getOriginalState()); });
        jeu.addListener(EventPriority.HIGHEST, (PistonEvent.Pre e) -> { if (e.getLevel() instanceof ServerLevel l && (Deplacement.verrou(l, e.getPos()) || Deplacement.verrou(l, e.getPos().relative(e.getDirection(), 13)) || Deplacement.verrou(l, e.getPos().relative(e.getDirection(), 2)))) e.setCanceled(true); });
        jeu.addListener(EventPriority.HIGHEST, (ExplosionEvent.Detonate e) -> { if (e.getLevel() instanceof ServerLevel l) e.getAffectedBlocks().removeIf(p -> Deplacement.verrou(l, p)); });
        jeu.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> { if (e.getLevel() instanceof ServerLevel l && Deplacement.verrou(l, e.getPos())) e.setCanceled(true); });
        jeu.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract e) -> { if (e.getLevel() instanceof ServerLevel l && Deplacement.verrou(l, e.getTarget().blockPosition())) e.setCanceled(true); });
        // viser un mob ou un joueur avec un outil : avant que le mob ne réagisse (commerce, selle…)
        jeu.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteractSpecific e) -> { if (!outil(e.getItemStack())) return; if (e.getEntity() instanceof ServerPlayer j && e.getHand() == InteractionHand.MAIN_HAND) viser(j); e.setCancellationResult(InteractionResult.SUCCESS); e.setCanceled(true); });
    }
    static boolean outil(ItemStack s) { return s.getItem() instanceof BionItem i && i.bion(s) != null && i.bion(s).outil(); }

    // --- l'outil -------------------------------------------------------------------------------------------------------
    /** Ce qu'il y a au bout du regard, cherché ici et pas chez le joueur : objets par terre compris. */
    static void viser(ServerPlayer j) {
        ItemStack s = j.getMainHandItem(); if (Serrure.utiliser(j, s)) return; if (!outil(s) || j.getCooldowns().isOnCooldown(s.getItem()) || j.isSpectator()) return; ServerLevel l = j.serverLevel(); String id = ((BionItem) s.getItem()).id(s); JsonObject r = Univers.regle("viser", id, Univers.arrivees(l)); if (r == null) return;
        double portee = 6; for (JsonElement e : Univers.liste(r, "fait")) portee = Math.clamp(Univers.nombre(e.getAsJsonObject(), "portee", portee, 32), 1, 32);
        Vec3 a = j.getEyePosition(), b = a.add(j.getViewVector(1).scale(portee)); BlockHitResult h = l.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, j)); if (h.getType() != HitResult.Type.MISS) b = h.getLocation();
        Entity vise = null; double pres = Double.MAX_VALUE; for (Entity e : l.getEntities(j, new AABB(a, b).inflate(1), x -> x.isAlive() && !x.isSpectator() && envoyable(x))) { AABB z = e.getBoundingBox().inflate(e instanceof ItemEntity ? .25 : .1); var t = z.contains(a) ? Optional.of(a) : z.clip(a, b); if (t.isPresent() && t.get().distanceToSqr(a) < pres) { pres = t.get().distanceToSqr(a); vise = e; } }
        if (vise == null && h.getType() == HitResult.Type.MISS) return; j.getCooldowns().addCooldown(s.getItem(), 12); Vec3 ou = vise != null ? vise.getBoundingBox().getCenter() : Vec3.atCenterOf(h.getBlockPos());
        for (JsonElement e : Univers.liste(r, "fait")) { JsonObject o = e.getAsJsonObject(); if (!Univers.texte(o, "action", "").equals("envoyer")) continue; String non = vise != null ? entite(l, vise, o, j) : bloc(l, h.getBlockPos(), Univers.texte(o, "vers", ""), j, null); if (non != null) { j.displayClientMessage(Component.literal(non).withColor(0xB7A6FF), true); return; } }
        Univers.faire("viser", id, l, ou, j, null, null);
    }
    static boolean envoyable(Entity e) { return e instanceof ItemEntity || e instanceof Player || e instanceof Mob && !(e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) || e instanceof VehicleEntity || e instanceof ArmorStand; }

    /** La phrase qui dit non, ou null : c'est parti. */
    static String entite(ServerLevel l, Entity e, JsonObject o, ServerPlayer par) {
        e = e.getRootVehicle(); String joueurs = Univers.texte(o, "joueurs", "non");
        for (Entity x : e.getSelfAndPassengers().toList()) if (x instanceof Player && !joueurs.equals("oui") && !(joueurs.equals("admin") && par.hasPermissions(2))) return joueurs.equals("admin") ? "Seul un admin envoie un joueur" : "Pas les joueurs, dans cet univers";
        if (protege(l, e.blockPosition(), par) || Deplacement.verrou(l, e.blockPosition())) return "Cet endroit est protégé";
        return entite(l, e, new Adresse(Univers.texte(o, "univers", ""), Univers.texte(o, "vers", ""), e.getX(), Adresse.SURFACE, e.getZ(), ""), nom(par));
    }
    /** Un mob, un objet, une monture ou un joueur, avec tout ce qu'il porte. Il arrive à la même place, à la surface. */
    static String entite(ServerLevel l, Entity e, Adresse a, String par) {
        String non = Porte.refus(l, Acces.TABLETTE, a); if (non != null) return non; if (a.ici() && a.dimension().equals(Acces.nom(l))) return "Il y est déjà"; if (!a.ici() && !Voyage.libre(e)) return "Chaque univers garde ses objets : seuls un joueur ou une bête sans rien sur elle y passent";
        String quoi = e.getName().getString() + (e instanceof ItemEntity o ? " ×" + o.getItem().getCount() : ""); noter(par + " envoie " + quoi + (e instanceof Player ? " (joueur)" : "") + " de " + Acces.nom(l) + " " + e.blockPosition().toShortString() + " vers " + Voisins.nom(a)); dissoudre(l, e);
        if (!a.ici()) { Voyage.partir(l, e, Porte.passage(l, e.position(), a)); return null; }
        ServerLevel la = l.getServer().getLevel(a.cle()); Vec3 v = Porte.arrivee(la, a); if (!(e instanceof Player)) e.stopRiding();
        Entity n = Acces.passer(e, new DimensionTransition(la, v, Vec3.ZERO, e.getYRot(), e.getXRot(), DimensionTransition.DO_NOTHING)); if (n == null) return "Rien ne se passe";
        n = Voyage.changer(la, n); n.setPortalCooldown(40); la.playSound(null, v.x, v.y, v.z, net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT, net.minecraft.sounds.SoundSource.PLAYERS, .5f, .6f); return null;
    }
    /** Un bloc entier (les deux moitiés d'une porte, d'un grand coffre…), avec ce qu'il contient. */
    static String bloc(ServerLevel l, BlockPos p, String vers, ServerPlayer j, Runnable ensuite) {
        ServerLevel la = monde(l.getServer(), vers); if (la == null) return "Cette dimension n'existe pas"; if (la == l) return "Il y est déjà"; String refus = Porte.refus(l, Acces.TABLETTE, new Adresse("", vers, p.getX(), Adresse.SURFACE, p.getZ(), "")); if (refus != null) return refus;
        BlockState s = l.getBlockState(p); if (s.isAir() || s.getBlock() instanceof LiquidBlock) return "Rien à envoyer"; if (s.getDestroySpeed(l, p) < 0) return "Celui-là ne bouge pas"; BlockPos q = Deplacement.moitie(l, p, s); List<BlockPos> tous = q == null ? List.of(p) : List.of(p, q);
        for (BlockPos x : tous) { if (protege(l, x, j) || Deplacement.verrou(l, x)) return "Cet endroit est protégé"; if (j != null && (!j.mayBuild() || !l.mayInteract(j, x) || l.getBlockEntity(x) instanceof EtalBE e && !EtalBlock.aLui(e, j) && !j.hasPermissions(2) || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l, x, l.getBlockState(x), j)).isCanceled())) return "Celui-là n'est pas à toi"; }
        List<BlockState> avant = tous.stream().map(l::getBlockState).toList(); BoundingBox ici = new BoundingBox(p);
        Deplacement.quand(() -> Deplacement.charge(la, ici) && Deplacement.charge(l, ici), () -> {
            for (int i = 0; i < tous.size(); i++) if (l.getBlockState(tous.get(i)).getBlock() != avant.get(i).getBlock() || Deplacement.verrou(l, tous.get(i))) return;
            int bas = tous.stream().mapToInt(BlockPos::getY).min().orElseThrow(), y = la.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()); if (y <= la.getMinBuildHeight()) y = Math.max(la.getMinBuildHeight() + 1, la.getSeaLevel()); for (; y < la.getMaxBuildHeight() - 2; y++) { int k = y; if (tous.stream().allMatch(x -> la.getBlockState(x.atY(x.getY() - bas + k)).isAir() && !Deplacement.verrou(la, x.atY(x.getY() - bas + k)))) break; } if (y >= la.getMaxBuildHeight() - 2) return;
            for (int i = 0; i < tous.size(); i++) PacketDistributor.sendToPlayersNear(l, null, p.getX(), p.getY(), p.getZ(), 64, new Reseau.Dissoudre(-1, tous.get(i), Block.getId(avant.get(i))));
            Deplacement x = Deplacement.partir("bloc", nom(j), l, la, new BlockPos(0, y - bas, 0), p, tous.stream().map(z -> new Deplacement.Trait(z, 1, Blocks.AIR.defaultBlockState(), null)).toList(), List.of(), true, false); if (x == null) return; x.tout();
            noter(nom(j) + " envoie " + avant.get(0).getBlock().getName().getString() + " de " + Acces.nom(l) + " " + p.toShortString() + " vers " + Univers.nomDe(vers) + " " + p.offset(0, y - bas, 0).toShortString());
            // seulement maintenant : ce qui tenait dessus tombe, comme quand on casse
            for (int i = 0; i < tous.size(); i++) { l.blockUpdated(tous.get(i), avant.get(i).getBlock()); Blocks.AIR.defaultBlockState().updateNeighbourShapes(l, tous.get(i), 3); avant.get(i).updateIndirectNeighbourShapes(l, tous.get(i), 3); } if (ensuite != null) ensuite.run();
        });
        return null;
    }
    private static void dissoudre(ServerLevel l, Entity e) { for (Entity x : e.getSelfAndPassengers().toList()) PacketDistributor.sendToPlayersNear(l, x instanceof ServerPlayer j ? j : null, x.getX(), x.getY(), x.getZ(), 64, new Reseau.Dissoudre(x.getId(), x.blockPosition(), 0)); }
    /** Qui a envoyé quoi, où, quand : nexus_deplacements/journal.txt, à côté du monde. */
    static void noter(String s) { JOURNAL.info(s); try { Files.write(Deplacement.dossier().resolve("journal.txt"), (java.time.LocalDateTime.now().withNano(0) + " " + s + "\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (IOException e) { JOURNAL.warn("journal", e); } }
    private Envoi() {}
}
