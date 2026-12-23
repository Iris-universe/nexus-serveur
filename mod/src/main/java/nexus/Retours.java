package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Personne ne reste coincé par un portail. On note qui est passé et n'est pas revenu ; quand le portail se ferme, son double laisse là-bas un écho.
 * Le toucher le rouvre DUREE ticks, même sans courant, sur la réserve de secours du cadre s'il en a : pour ceux qui rentrent seulement, et dans ce sens seulement.
 * Le cadre a été cassé ? L'écho ramène à côté. Tout est dans la sauvegarde, à part des portails : ça survit au cadre, à la déconnexion et au redémarrage.
 * Vers une autre machine, c'est l'univers du cadre qui sait ; il redit l'écho à l'autre, qui le montre et lui renvoie le clic.
 */
public final class Retours extends SavedData {
    static final int DUREE = 300, PRES = 64, MAX = 512;
    static final class Retour {
        final UUID id; final ResourceKey<Level> monde; final Cadre cadre; final Adresse vers; /** Qui n'est pas revenu, et l'heure où il est passé. */ final Map<UUID, Long> absents = new LinkedHashMap<>();
        /** Rouvert pour eux, jusqu'à cette heure. */ UUID paire; long fin; Echo echo; Vec3 ou; boolean dit;
        Retour(UUID id, ResourceKey<Level> m, Cadre c, Adresse v) { this.id = id; monde = m; cadre = c; vers = v; }
    }
    private final List<Retour> retours = new ArrayList<>();
    /** Les échos d'un autre univers, montrés ici tant qu'il les redit. */
    private static final class Loin { String univers, nom; Adresse vers; final Set<UUID> absents = new HashSet<>(); long fin; Echo echo; Vec3 ou; }
    private static final Map<UUID, Loin> LOINS = new HashMap<>();
    /** Un double rouvert ici par un autre univers : pour qui. */
    private static final Map<UUID, Set<UUID>> POUR = new LinkedHashMap<>();
    static void oublier() { LOINS.clear(); POUR.clear(); }
    static Retours de(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Retours::new, Retours::lire), "nexus_retours"); }

    // --- partir, revenir --------------------------------------------------------------------------------------------------------
    /** Ces joueurs viennent de passer par le portail `paire`, dont le cadre est ici. */
    static void parti(ServerLevel l, UUID paire, List<UUID> qui) {
        var n = Courant.de(l).tient(paire); if (n == null) return; Portail p = n.portail; Retours r = de(l.getServer()); Retour x = null;
        for (Retour y : r.retours) { if (y.monde == l.dimension() && y.cadre.equals(p.cadre) && y.vers.equals(p.vers)) x = y; else for (UUID u : qui) y.absents.remove(u); }   // le dernier passage est celui qui le ramène
        if (x == null) { x = new Retour(UUID.randomUUID(), l.dimension(), p.cadre, p.vers); r.retours.add(x); if (r.retours.size() > MAX) r.finir(r.retours.remove(0)); } for (UUID u : qui) x.absents.put(u, l.getGameTime()); r.setDirty();
    }
    /** Dans le monde du cadre ; si le portail ne changeait pas de monde, tout près de lui. */
    private static boolean rentre(ServerPlayer j, Retour x) { return j.level().dimension() == x.monde && (!x.vers.ici() || !x.vers.dimension().equals(x.monde.location().toString()) || j.position().distanceTo(x.cadre.pied()) < PRES); }
    private static boolean ouvert(MinecraftServer s, Retour x) { ServerLevel l = s.getLevel(x.monde); if (l == null) return false; var n = Courant.de(l).portails.get(x.cadre.lieu()); return n != null && n.portail.ouvert() && n.portail.cadre.equals(x.cadre) && n.portail.vers.equals(x.vers); }
    static void tour(MinecraftServer s) {
        if (s.getTickCount() % 20 != 11) return; Retours r = de(s); long t = s.overworld().getGameTime(), ms = System.currentTimeMillis(); boolean redire = s.getTickCount() % 200 == 11, guider = s.getTickCount() % 40 == 11;
        for (var it = r.retours.iterator(); it.hasNext(); ) {
            Retour x = it.next(); if (x.absents.entrySet().removeIf(e -> t - e.getValue() > (x.vers.ici() ? 10 : 200) && s.getPlayerList().getPlayer(e.getKey()) instanceof ServerPlayer j && rentre(j, x))) r.setDirty();
            if (x.absents.isEmpty()) { it.remove(); r.finir(x); r.setDirty(); continue; } if (x.paire != null && t >= x.fin) x.paire = null; boolean la = x.paire == null && !ouvert(s, x);
            if (!x.vers.ici()) { if (la != x.dit || la && redire) { x.dit = la; Voisins.echo(x.vers.univers(), dire(x, la)); } continue; }
            ServerLevel w = s.getLevel(x.vers.cle()); if (w == null) continue; if (!la) { if (x.echo != null) x.echo.discard(); x.echo = null; continue; }
            x.echo = poser(w, x.echo, x.id, x.vers); if (x.echo != null) x.ou = x.echo.position(); if (guider) guider(w, x.absents.keySet(), x.ou != null ? x.ou : new Vec3(x.vers.x(), x.vers.y(), x.vers.z()));
        }
        LOINS.values().removeIf(x -> { if (x.fin > ms) return false; if (x.echo != null) x.echo.discard(); return true; });
        LOINS.forEach((id, x) -> { ServerLevel w = s.getLevel(x.vers.cle()); if (w == null) return; x.echo = poser(w, x.echo, id, x.vers); if (x.echo != null) x.ou = x.echo.position(); if (guider) guider(w, x.absents, x.ou != null ? x.ou : new Vec3(x.vers.x(), x.vers.y(), x.vers.z())); });
    }
    private void finir(Retour x) { if (x.echo != null) x.echo.discard(); if (x.dit) Voisins.echo(x.vers.univers(), dire(x, false)); }
    /** Seulement là où le terrain est chargé : personne n'attend ailleurs. */
    private static Echo poser(ServerLevel w, Echo e, UUID id, Adresse a) {
        BlockPos b = BlockPos.containing(a.x(), 64, a.z()); if (e != null && !e.isRemoved()) return e; if (!w.hasChunkAt(b) || !w.isPositionEntityTicking(b)) return null; Vec3 v = Porte.arrivee(w, a);
        Echo n = new Echo(Registre.ECHO.get(), w); n.retour = id; n.setPos(v); return w.addFreshEntity(n) ? n : null;
    }
    private static void guider(ServerLevel w, Set<UUID> qui, Vec3 ou) { for (UUID u : qui) if (w.getPlayerByUUID(u) instanceof ServerPlayer j && j.connection.hasChannel(Reseau.EchoVu.T)) PacketDistributor.sendToPlayer(j, new Reseau.EchoVu(ou.x, ou.y <= Adresse.SURFACE + 1 ? j.getY() : ou.y, ou.z)); }
    static boolean tenu(Echo e) { if (!(e.level() instanceof ServerLevel l)) return true; for (Retour x : de(l.getServer()).retours) if (x.echo == e) return true; for (Loin x : LOINS.values()) if (x.echo == e) return true; return false; }

    // --- rentrer ------------------------------------------------------------------------------------------------------------------
    static void toucher(ServerPlayer j, Echo e) {
        for (Retour x : de(j.server).retours) if (x.id.equals(e.retour) && x.absents.containsKey(j.getUUID())) { rouvrir(j.server, x); return; }
        Loin x = LOINS.get(e.retour); if (x != null && x.absents.contains(j.getUUID())) { Voisins.rouvrir(x.univers, e.retour, j.getUUID()); return; } j.displayClientMessage(Component.literal("Cet écho attend quelqu'un d'autre"), true);
    }
    /** L'autre univers dit que ce joueur a touché son écho. */
    static boolean rappeler(MinecraftServer s, String univers, UUID echo, UUID joueur) { for (Retour x : de(s).retours) if (x.id.equals(echo) && x.vers.univers().equals(univers) && x.absents.containsKey(joueur)) { rouvrir(s, x); return true; } return false; }
    private static void rouvrir(MinecraftServer s, Retour x) {
        ServerLevel l = s.getLevel(x.monde); if (l == null || x.paire != null || ouvert(s, x)) return; Cadre k = x.cadre; for (BlockPos p : k.coins()) l.getChunk(p);
        Courant c = Courant.de(l); var n = c.portails.get(k.lieu()); boolean la = k.entier(l) && k.degage(l) && (n == null || !n.portail.ouvert()) && !occupe(l, k);
        UUID u = UUID.randomUUID(); x.paire = u; x.fin = s.overworld().getGameTime() + DUREE; Vec3 ici = la ? k.pied() : aCote(l, k); Adresse retour = Adresse.ici(l, ici); Porte p;
        if (la) { if (n != null) { c.aJour(l); c.remplir(l, n, -Math.min(Courant.maintenant(n, l.getGameTime()), n.reserve() * Portail.SECOURS)); } p = Porte.portail(l, ici, k.yaw(), x.vers, u, k.coin(), true, 0, k.w(), k.h()); if (p != null) p.secourir(); }
        if (!x.vers.ici()) { Voisins.doubler(x.vers, retour, u, System.currentTimeMillis() + DUREE * 50L, k.yaw(), new Voisins.Double(k.coin(), k.w(), k.h(), DUREE, Set.copyOf(x.absents.keySet()))); return; }
        ServerLevel w = s.getLevel(x.vers.cle()); Vec3 v = Porte.arrivee(w, x.vers); int[] d = Porte.place(w, v, k.large(), k.w(), k.h()); p = Porte.portail(w, v, k.yaw(), retour, u, k.coin(), false, 0, d[0], d[1]); if (p == null) { x.paire = null; return; }
        p.secourir(); if (la) p.autre(k.w(), k.h()); if (x.echo != null) x.echo.discard(); x.echo = null; w.playSound(null, v.x, v.y, v.z, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .7f, 1.6f);
    }
    /** Le cadre n'est plus là, ou il mène ailleurs : debout au plus près, sur du solide. */
    private static Vec3 aCote(ServerLevel l, Cadre k) {
        Vec3 o = k.pied(), m = null; double dm = 1e9; BlockPos b = BlockPos.containing(o); for (BlockPos q : BlockPos.betweenClosed(b.offset(-6, -5, -6), b.offset(6, 4, 6))) { if (k.touche(q) || !l.getBlockState(q.below()).blocksMotion() || !l.getFluidState(q).isEmpty()) continue; Vec3 v = Vec3.atBottomCenterOf(q); double d = v.distanceToSqr(o); if (d < dm && Porte.libre(l, v)) { dm = d; m = v; } }
        return m != null ? m : Porte.surface(l, o.x, o.z);
    }
    /** Quelqu'un est en train de rentrer par ce cadre. */
    static boolean occupe(ServerLevel l, Cadre k) { long t = l.getGameTime(); for (Retour x : de(l.getServer()).retours) if (x.paire != null && t < x.fin && x.monde == l.dimension() && x.cadre.equals(k)) return true; return false; }
    static boolean tient(MinecraftServer s, UUID u) { return fin(s, u) > s.overworld().getGameTime(); }
    static long fin(MinecraftServer s, UUID u) { for (Retour x : de(s).retours) if (u.equals(x.paire)) return x.fin; return 0; }
    static void attendre(UUID paire, Set<UUID> qui) { POUR.put(paire, qui); if (POUR.size() > 256) POUR.remove(POUR.keySet().iterator().next()); }
    static boolean attendu(MinecraftServer s, UUID paire, UUID j) { if (POUR.getOrDefault(paire, Set.of()).contains(j)) return true; for (Retour x : de(s).retours) if (paire.equals(x.paire)) return x.absents.containsKey(j); return false; }

    // --- d'une machine à l'autre ------------------------------------------------------------------------------------------------------
    private static CompoundTag dire(Retour x, boolean la) { CompoundTag t = new CompoundTag(); t.putUUID("id", x.id); t.putBoolean("la", la); t.put("vers", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, x.vers).getOrThrow()); ListTag l = new ListTag(); for (UUID u : x.absents.keySet()) l.add(NbtUtils.createUUID(u)); t.put("absents", l); return t; }
    static boolean recevoir(MinecraftServer s, String univers, String nom, Adresse a, CompoundTag t) {
        UUID id = t.getUUID("id"); Loin x = LOINS.get(id); if (x != null && !x.univers.equals(univers)) return false; if (!t.getBoolean("la")) { if (x != null) { if (x.echo != null) x.echo.discard(); LOINS.remove(id); } return true; }
        if (x == null) { if (LOINS.values().stream().filter(y -> y.univers.equals(univers)).count() >= 32) return false; x = new Loin(); x.univers = univers; x.nom = nom; LOINS.put(id, x); }
        x.vers = a; x.fin = System.currentTimeMillis() + 60_000; x.absents.clear(); for (Tag g : t.getList("absents", Tag.TAG_INT_ARRAY)) if (x.absents.size() < 64) x.absents.add(NbtUtils.loadUUID(g)); return true;
    }

    // --- garder ---------------------------------------------------------------------------------------------------------------------------
    /** Pour les essais : qui est attendu, et son écho est-il là ? */
    static List<Retour> tous(MinecraftServer s) { return de(s).retours; }
    /** Pour l'essai entre deux serveurs, sans joueur : quelqu'un passe par chaque portail ouvert d'ici ; quelqu'un touche les échos venus d'ailleurs. */
    static int essaiPartir(ServerLevel l) { int n = 0; for (var x : List.copyOf(Courant.de(l).portails.values())) if (x.portail.ouvert()) { parti(l, x.portail.paire, List.of(new UUID(18, 48))); n++; } return n; }
    static int essaiToucher() { int n = 0; for (var e : LOINS.entrySet()) if (e.getValue().echo != null) for (UUID u : e.getValue().absents) { Voisins.rouvrir(e.getValue().univers, e.getKey(), u); n++; } return n; }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag(); for (Retour x : retours) { CompoundTag o = x.cadre.ecrire(); o.putUUID("id", x.id); o.putString("monde", x.monde.location().toString()); Adresse.CODEC.encodeStart(NbtOps.INSTANCE, x.vers).ifSuccess(v -> o.put("vers", v)); ListTag a = new ListTag(); x.absents.forEach((u, q) -> { CompoundTag z = new CompoundTag(); z.putUUID("j", u); z.putLong("t", q); a.add(z); }); o.put("absents", a); l.add(o); } t.put("retours", l); return t;
    }
    static Retours lire(CompoundTag t, HolderLookup.Provider r) {
        Retours x = new Retours(); for (Tag g : t.getList("retours", Tag.TAG_COMPOUND)) { CompoundTag o = (CompoundTag) g; Cadre c = Cadre.lire(o); Adresse v = Adresse.CODEC.parse(NbtOps.INSTANCE, o.get("vers")).result().orElse(null); ResourceLocation m = ResourceLocation.tryParse(o.getString("monde")); if (c == null || v == null || m == null) continue;
            Retour y = new Retour(o.getUUID("id"), ResourceKey.create(Registries.DIMENSION, m), c, v); for (Tag a : o.getList("absents", Tag.TAG_COMPOUND)) y.absents.put(((CompoundTag) a).getUUID("j"), ((CompoundTag) a).getLong("t")); x.retours.add(y); } return x;
    }
}
