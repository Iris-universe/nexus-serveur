package nexus;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Traverser un univers comme un couloir (docs/COULOIR.md) : on y entre par une porte d'ici (A), on en ressort par une autre (B), ailleurs.
 * Pendant la traversée le corps est à A. Dès que l'univers signe que la sortie est ouverte, il passe à B sans que personne le voie : par la porte de sortie, on voit donc le vrai B, déjà chargé.
 * Il n'y est pour de bon que quand l'univers signe que la sortie est franchie. Tout le reste (Échap, coupure, mort, univers ou serveur éteint) le remet à A.
 */
public final class Couloirs extends SavedData {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    /** Autour de la sortie d'un couloir obligé, aucune autre porte ne s'ouvre. */ static final int GARDE = 24;
    /** Le temps que la signature de sortie arrive. */ private static final int SURSIS = 160;
    private static final String NOTE = "nexus_couloir", NON = "On n'y entre que par le couloir";

    // --- ce que l'hôte a relié ------------------------------------------------------------------------------------------------
    /** Un bout : où est la porte ici, vers où elle regarde, et à quelle porte de l'univers traversé elle répond. */
    record Bout(Adresse ou, float yaw, String scene, int w, int h) {
        CompoundTag ecrire() { CompoundTag t = new CompoundTag(); t.put("ou", Adresse.CODEC.encodeStart(NbtOps.INSTANCE, ou).getOrThrow()); t.putFloat("yaw", yaw); t.putString("scene", scene); t.putInt("w", w); t.putInt("h", h); return t; }
        static Bout lire(CompoundTag t) { return Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("ou")).result().map(a -> new Bout(a, t.getFloat("yaw"), t.getString("scene"), t.getInt("w"), t.getInt("h"))).orElse(null); }
        Vec3 place() { return new Vec3(ou.x(), ou.y(), ou.z()); }
    }
    static final class Couloir { final String nom; String univers = ""; Bout a, b; boolean oblige = true, retour; Couloir(String n) { nom = n; } }
    private final Map<String, Couloir> tous = new TreeMap<>();
    static Couloirs de(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Couloirs::new, Couloirs::lire), "nexus_couloirs"); }
    private static Couloirs lire(CompoundTag t, HolderLookup.Provider r) { Couloirs l = new Couloirs(); for (Tag x : t.getList("couloirs", Tag.TAG_COMPOUND)) { CompoundTag o = (CompoundTag) x; Couloir c = new Couloir(o.getString("nom")); c.univers = o.getString("univers"); c.oblige = o.getBoolean("oblige"); c.retour = o.getBoolean("retour"); if (o.contains("a")) c.a = Bout.lire(o.getCompound("a")); if (o.contains("b")) c.b = Bout.lire(o.getCompound("b")); l.tous.put(c.nom, c); } return l; }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) { ListTag l = new ListTag(); for (Couloir c : tous.values()) { CompoundTag o = new CompoundTag(); o.putString("nom", c.nom); o.putString("univers", c.univers); o.putBoolean("oblige", c.oblige); o.putBoolean("retour", c.retour); if (c.a != null) o.put("a", c.a.ecrire()); if (c.b != null) o.put("b", c.b.ecrire()); l.add(o); } t.put("couloirs", l); return t; }

    /** Cette porte est-elle encore un bout de ce couloir ? Sinon elle s'enlève. */
    static boolean tient(Porte p, String nom, boolean fond) { Couloir c = de(p.level().getServer()).tous.get(nom); Bout b = c == null ? null : fond ? c.b : c.a; return b != null && b.ou.ici() && b.ou.dimension().equals(Acces.nom(p.level())) && b.place().distanceToSqr(p.position()) < .01; }
    /** Peut-on y entrer par ce bout ? */
    static boolean entrable(MinecraftServer s, String nom, boolean fond) { Couloir c = de(s).tous.get(nom); return c != null && c.a != null && c.b != null && (!fond || c.retour); }
    /** Une autre porte arriverait à côté d'une sortie gardée : la phrase à dire, ou null. */
    static String garde(MinecraftServer s, String dim, double x, double z, String sorte) {
        if (s == null || sorte.equals(Acces.COULOIR)) return null; for (Couloir c : de(s).tous.values()) if (c.oblige && c.b != null && c.a != null && c.b.ou.ici() && c.b.ou.dimension().equals(dim) && Math.abs(c.b.ou.x() - x) < GARDE && Math.abs(c.b.ou.z() - z) < GARDE) return NON; return null;
    }

    // --- les traversées en cours --------------------------------------------------------------------------------------------------
    private static final class Traversee {
        final UUID numero = UUID.randomUUID(); final Couloir c; final Voisins.Voisin v; final Bout de; Bout vers; final Adresse retour; final float yaw, pitch; /** De quel côté du cadre il est entré. */ final int cote;
        boolean ouverte, loin, demande, saut; int sursis, prochain; /** Une faille, pas un couloir posé : son contour, la scène d'où il regarde, et sa jumelle de ce côté-ci. */ String forme = ""; Adresse scene; Porte jumelle; UUID paire; boolean finie; Vec3 ancre, cadre; ServerLevel monde; Miroir miroir;
        Traversee(Couloir c, Voisins.Voisin v, Bout de, Bout vers, Adresse retour, float yaw, float pitch, int cote) { this.cote = cote; this.c = c; this.v = v; this.de = de; this.vers = vers; this.retour = retour; this.yaw = yaw; this.pitch = pitch; }
        void fermer() { if (miroir != null) { miroir.fermer(); miroir = null; } }
    }
    private static final Map<UUID, Traversee> EN_COURS = new HashMap<>();
    static boolean tenu(Player j) { return EN_COURS.containsKey(j.getUUID()); }
    private static Vec3 sens(float yaw) { return Vec3.directionFromRotation(0, yaw); }

    /** Son jeu a passé une porte de couloir : la traversée reçoit son numéro, que l'univers traversé signera. */
    static void entrer(ServerPlayer j, Porte p) {
        Couloir c = de(j.server).tous.get(p.couloir()); if (c == null || !entrable(j.server, c.nom, p.fond()) || !j.connection.hasChannel(Reseau.Traversee.T)) return; Voisins.Voisin v = Voisins.voisin(c.univers); if (v == null) return;
        Bout de = p.fond() ? c.b : c.a, vers = p.fond() ? c.a : c.b; ServerLevel l = j.serverLevel(); int cote = p.fond() ? -1 : 1; Vec3 d = p.position().add(sens(p.getYRot()).scale(cote)); if (!Porte.libre(l, d)) d = Porte.libre(l, j.position()) ? j.position() : p.position();
        Traversee t = new Traversee(c, v, de, vers, Adresse.ici(l, d), j.getYRot(), j.getXRot(), cote); arreter(j); EN_COURS.put(j.getUUID(), t);
        PacketDistributor.sendToPlayer(j, new Reseau.Traversee(t.numero.toString(), Univers.id(), Multivers.publique(), vers.scene, c.oblige));
    }
    /** Une faille ouverte dans une scène vers un Minecraft : la même traversée, sans rien d'obligé. On peut y renoncer : le corps revient alors à A, et lui reste dans la scène. */
    static boolean fendre(ServerPlayer j, Adresse vers, String forme, Adresse scene) {
        Voisins.Voisin v = Voisins.voisin(scene.univers()); if (v == null || tenu(j) || !j.connection.hasChannel(Reseau.Traversee.T)) return false; Couloir c = new Couloir("(faille)"); c.univers = v.id; c.oblige = false; Adresse ici = Adresse.ici(j.level(), j.position());
        Traversee t = new Traversee(c, v, new Bout(ici, j.getYRot(), "", 0, 0), new Bout(vers, net.minecraft.util.Mth.wrapDegrees(j.getYRot() + 180), Failles.NOM, 0, 0), ici, j.getYRot(), j.getXRot(), 1); t.forme = forme; t.scene = scene; t.paire = UUID.randomUUID(); EN_COURS.put(j.getUUID(), t);
        PacketDistributor.sendToPlayer(j, new Reseau.Traversee(t.numero.toString(), Univers.id(), "", Failles.NOM, false)); return true;
    }
    static void recoudre(ServerPlayer j) { Traversee t = EN_COURS.get(j.getUUID()); if (t == null || t.forme.isEmpty() || t.finie || t.sursis > 0) return; t.finie = true; t.demande = false; t.prochain = Math.max(t.prochain, j.server.getTickCount() + 12); if (t.jumelle != null) t.jumelle.fermer(); else if (t.loin && !t.vers.ou.ici()) Voisins.fermerPaire(t.vers.ou.univers(), t.paire, System.currentTimeMillis() + Failles.DUREE); }
    /** Ce que son jeu rapporte. Il ne fait que porter les mots de l'univers : sans leur signature, rien ne s'ouvre. */
    static void dire(ServerPlayer j, Reseau.Issue m) {
        Traversee t = EN_COURS.get(j.getUUID()); if (t == null) return;
        switch (m.quoi()) {
            case "ouverte" -> { if (scelle(t, m)) t.ouverte = true; }
            case "fermee" -> { t.ouverte = false; t.demande = false; }
            case "la" -> t.demande = !t.finie && ( t.ouverte || !t.c.oblige);
            case "ici" -> { if (t.sursis == 0 && !t.saut) t.demande = false; }
            case "saut" -> { if (!t.c.oblige && t.forme.isEmpty()) t.saut = t.demande = true; }
            case "sorti" -> { if (!t.forme.isEmpty()) { if (t.loin && t.sursis == 0) t.sursis = j.server.getTickCount() + 3; } else if (t.loin && t.ouverte && t.sursis == 0) t.sursis = j.server.getTickCount() + SURSIS; }
            case "franchie" -> { if (t.loin && scelle(t, m)) finir(j, t); }
            case "refusee" -> ramener(j, "la sortie n'était pas franchie");
            default -> { }
        }
    }
    private static boolean scelle(Traversee t, Reseau.Issue m) { boolean bon = Voisins.scelle(t.v, m.heure(), t.numero.toString(), m.quoi() + "\n" + t.vers.scene, m.sceau()); if (!bon) JOURNAL.warn("Couloir {} : « {} » mal signé", t.c.nom, m.quoi()); return bon; }
    /** Il est à B. */
    private static void finir(ServerPlayer j, Traversee t) {
        EN_COURS.remove(j.getUUID()); Passager.note(j).remove(NOTE); Scenes.sortir(j); JOURNAL.info("{} a traversé {} par le couloir {}", j.getScoreboardName(), t.v.nom, t.c.nom); if (t.vers.ou.ici()) { t.fermer(); return; }
        Vec3 ecart = j.position().subtract(t.cadre); if (ecart.lengthSqr() > 100) ecart = Vec3.ZERO; Passager.partir(j, t.vers.ou, t.forme.isEmpty() ? Acces.COULOIR : Acces.TABLETTE, ecart, j.position(), t.retour); t.fermer();
    }
    /** Retour à A : à sa demande, ou parce que l'univers n'a pas dit oui. */
    static void ramener(ServerPlayer j, String pourquoi) {
        Traversee t = EN_COURS.remove(j.getUUID()); if (t == null) return; JOURNAL.info("{} revient à l'entrée du couloir {} : {}", j.getScoreboardName(), t.c.nom, pourquoi);
        if (t.loin) { passer(j, j.server.getLevel(t.retour.cle()), new Vec3(t.retour.x(), t.retour.y(), t.retour.z())); PacketDistributor.sendToPlayer(j, new Reseau.Rive(false, t.retour.dimension(), t.retour.x(), t.retour.y(), t.retour.z(), t.de.yaw, 0, 0, t.retour.x(), t.retour.y(), t.retour.z())); }
        Passager.note(j).remove(NOTE); t.fermer(); Scenes.sortir(j);
    }
    static void arreter(ServerPlayer j) { ramener(j, "il a quitté"); }
    private static void passer(ServerPlayer j, ServerLevel w, Vec3 v) {
        if (w == null) return; j.setDeltaMovement(Vec3.ZERO); if (Fenetre.passer(j, w, v) == null) { if (w == j.level()) j.teleportTo(v.x, v.y, v.z); else Acces.passer(j, new DimensionTransition(w, v, Vec3.ZERO, j.getYRot(), j.getXRot(), DimensionTransition.DO_NOTHING)); } j.setPortalCooldown(40); j.resetFallDistance();
    }
    /** Le corps change de bout, sans que rien ne change à l'écran sinon la vue par la porte. */
    private static boolean basculer(ServerPlayer j, Traversee t, boolean loin) {
        if (loin && !t.forme.isEmpty() && t.vers.ou.ici() && t.vers.ou.y() <= Adresse.SURFACE + 1) { Adresse a = t.vers.ou; ServerLevel l = j.server.getLevel(a.cle()); if (l == null || !Miroir.pret(l, new ChunkPos(BlockPos.containing(a.x(), 0, a.z())), 2)) return false; Vec3 p = Porte.arrivee(l, a); t.vers = new Bout(new Adresse(a.univers(), a.dimension(), p.x, p.y, p.z, ""), t.vers.yaw, t.vers.scene, 0, 0); }
        Bout b = loin ? t.vers : t.de; ServerLevel w; Vec3 cadre;
        if (b.ou.ici()) { w = j.server.getLevel(b.ou.cle()); if (w == null) return false; cadre = b.place(); if (!Miroir.pret(w, new ChunkPos(BlockPos.containing(cadre)), 2)) return false; } else { w = t.miroir == null ? null : t.miroir.monde(); if (w == null) return false; cadre = t.miroir.arrivee(); }
        // du côté où l'on marchera
        Vec3 v = cadre.add(sens(b.yaw).scale(loin ? -t.cote : t.cote)); if (!Porte.libre(w, v)) v = cadre;
        if (loin) Passager.note(j).put(NOTE, Adresse.CODEC.encodeStart(NbtOps.INSTANCE, t.retour).getOrThrow()); t.loin = loin; t.monde = w; t.cadre = cadre; t.ancre = v; passer(j, w, v); if (!loin) Passager.note(j).remove(NOTE);
        // la même faille, de ce côté-ci : par elle, on pourra revenir
        if (loin && !t.forme.isEmpty() && t.jumelle == null) { if (b.ou.ici()) { t.jumelle = Porte.faille(w, cadre, b.yaw, t.scene, t.forme, t.paire, j.getUUID(), 1, Failles.DUREE); Failles.sienne(j, t.jumelle); } else Voisins.fendre(b.ou, t.retour, t.paire, System.currentTimeMillis() + Failles.DUREE, b.yaw, t.forme); }
        PacketDistributor.sendToPlayer(j, new Reseau.Rive(loin, Acces.nom(w), cadre.x, cadre.y, cadre.z, b.yaw, b.w, b.h, v.x, v.y, v.z)); return true;
    }
    private static void tour(MinecraftServer s) {
        if (EN_COURS.isEmpty()) return; int n = s.getTickCount();
        for (var e : List.copyOf(EN_COURS.entrySet())) {
            ServerPlayer j = s.getPlayerList().getPlayer(e.getKey()); Traversee t = e.getValue(); if (j == null) { EN_COURS.remove(e.getKey()); t.fermer(); continue; }
            if (t.demande && !t.vers.ou.ici()) {
                if (t.miroir == null) t.miroir = Miroir.ouvrir(t.vers.ou, null); if (t.miroir != null) { t.miroir.tour(s); if (n % 20 == 0) t.miroir.montrer(List.of(j)); }
                Voisins.Voisin v = Voisins.voisin(t.vers.ou.univers()); if (n % 40 == 0 && v != null && !v.entree.isEmpty() && j.connection.hasChannel(Reseau.Approche.T)) Voisins.annoncer(v, j.getUUID(), () -> { if (!j.hasDisconnected()) PacketDistributor.sendToPlayer(j, new Reseau.Approche(v.entree)); });
            }
            if (!t.forme.isEmpty()) { if (t.sursis > 0) { if (n > t.sursis) finir(j, t); continue; } if (t.jumelle != null && (t.jumelle.isRemoved() || t.jumelle.etat() == 2)) recoudre(j); if (t.finie && !t.loin) { EN_COURS.remove(e.getKey()); t.fermer(); Failles.dire(j, ""); /* sans ce mot, son jeu attend une traversée qui n'aura pas lieu */ continue; } }
            if (t.sursis > 0) { if (n > t.sursis) { ramener(j, "pas de signature"); continue; } if (j.level() != t.monde || j.position().distanceToSqr(t.cadre) > 20 * 20) ramener(j, "trop loin sans signature"); continue; }
            if (t.demande != t.loin) { if (n >= t.prochain && basculer(j, t, t.demande)) t.prochain = n + 20; continue; }
            if (t.saut && t.loin) { finir(j, t); continue; }
            // son corps ne marche pas tout seul pendant qu'il est ailleurs
            if (t.loin && (j.level() != t.monde || j.position().distanceToSqr(t.ancre) > 9)) passer(j, t.monde, t.ancre);
        }
    }

    /** Revenu après une coupure : il était parti d'ici. */
    static Adresse coupure(Player j) { CompoundTag n = Passager.note(j); return n.contains(NOTE) ? Adresse.CODEC.parse(NbtOps.INSTANCE, n.get(NOTE)).result().orElse(null) : null; }
    static void oublier(Player j) { Passager.note(j).remove(NOTE); }

    static void brancher(IEventBus jeu) {
        jeu.addListener((ServerTickEvent.Post e) -> tour(e.getServer()));
        jeu.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> EN_COURS.clear());
        // avant Scenes : sa sauvegarde garde la note, et c'est elle qui le remettra à A
        jeu.addListener(net.neoforged.bus.api.EventPriority.HIGH, (PlayerEvent.PlayerLoggedOutEvent e) -> { Traversee t = EN_COURS.remove(e.getEntity().getUUID()); if (t != null) t.fermer(); });
        // ce qui tue quand même (/kill, le vide) attend qu'il soit revenu chez lui : son sac tombe à A
        jeu.addListener(net.neoforged.bus.api.EventPriority.HIGH, (LivingIncomingDamageEvent e) -> { if (!(e.getEntity() instanceof ServerPlayer j) || !tenu(j)) return; e.setCanceled(true); if (e.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) { var s = e.getSource(); float k = e.getAmount(); j.server.execute(() -> { ramener(j, "mort"); j.invulnerableTime = 0; j.hurt(s, k); }); } });
        jeu.addListener((ItemTossEvent e) -> { if (tenu(e.getPlayer())) { e.setCanceled(true); e.getPlayer().getInventory().add(e.getEntity().getItem()); } });
        jeu.addListener((PlayerInteractEvent.RightClickItem e) -> { if (tenu(e.getEntity())) e.setCanceled(true); }); jeu.addListener((PlayerInteractEvent.RightClickBlock e) -> { if (tenu(e.getEntity())) e.setCanceled(true); }); jeu.addListener((PlayerInteractEvent.LeftClickBlock e) -> { if (tenu(e.getEntity())) e.setCanceled(true); });
        jeu.addListener((PlayerInteractEvent.EntityInteract e) -> { if (tenu(e.getEntity())) e.setCanceled(true); }); jeu.addListener((PlayerInteractEvent.EntityInteractSpecific e) -> { if (tenu(e.getEntity())) e.setCanceled(true); }); jeu.addListener((AttackEntityEvent e) -> { if (tenu(e.getEntity())) e.setCanceled(true); });
    }

    // --- /nexus couloir NOM entree UNIVERS PORTE [W H] · sortie PORTE [W H] · ailleurs UNIVERS DIMENSION X Y Z YAW PORTE · oblige OUI · retour OUI · fermer ; /nexus couloir liste
    private static int dire(CommandContext<CommandSourceStack> c, String mot, boolean bon) { if (bon) c.getSource().sendSuccess(() -> Component.literal(mot), true); else c.getSource().sendFailure(Component.literal(mot)); return bon ? 1 : 0; }
    private static String mot(CommandContext<CommandSourceStack> c, String k) { return StringArgumentType.getString(c, k); }
    /** On se met là où sera la porte, tourné comme marchera celui qui la passe. */
    private static Bout ici(CommandContext<CommandSourceStack> c, boolean taille) { var s = c.getSource(); return new Bout(Adresse.ici(s.getLevel(), s.getPosition()), net.minecraft.util.Mth.wrapDegrees(s.getRotation().y + 180), mot(c, "porte"), taille ? IntegerArgumentType.getInteger(c, "l") : 0, taille ? IntegerArgumentType.getInteger(c, "h") : 0); }
    private static int entree(CommandContext<CommandSourceStack> c, boolean t) { Couloir k = prendre(c); k.univers = mot(c, "univers"); k.a = ici(c, t); return poser(c, k); }
    private static int sortie(CommandContext<CommandSourceStack> c, boolean t) { Couloir k = prendre(c); k.b = ici(c, t); return poser(c, k); }
    private static Couloir prendre(CommandContext<CommandSourceStack> c) { return de(c.getSource().getServer()).tous.computeIfAbsent(mot(c, "nom"), Couloir::new); }
    private static int poser(CommandContext<CommandSourceStack> c, Couloir k) {
        MinecraftServer s = c.getSource().getServer(); de(s).setDirty(); if (k.a == null || k.b == null) return dire(c, k.a == null ? "Il manque l'entrée : /nexus couloir " + k.nom + " entree UNIVERS PORTE" : "Il manque la sortie : /nexus couloir " + k.nom + " sortie PORTE", true);
        for (boolean fond : new boolean[]{false, true}) { Bout b = fond ? k.b : k.a; if (!b.ou.ici()) continue; ServerLevel l = s.getLevel(b.ou.cle()); if (l == null) return dire(c, "Cette dimension n'existe pas", false); l.getChunk(BlockPos.containing(b.place())); for (Porte p : l.getEntitiesOfClass(Porte.class, AABB.ofSize(b.place(), 1, 4, 1))) if (p.couloir().equals(k.nom)) p.discard(); String non = Porte.couloir(l, b, k.univers, k.nom, fond); if (non != null) return dire(c, (fond ? "Sortie : " : "Entrée : ") + non, false); }
        return dire(c, "Couloir « " + k.nom + " » relié par " + k.univers + (k.oblige ? ", obligé" : "") + (k.retour ? ", dans les deux sens" : ""), true);
    }
    static LiteralArgumentBuilder<CommandSourceStack> commande() {
        var porte = StringArgumentType.word(); IntegerArgumentType l = IntegerArgumentType.integer(1, Cadre.MAX), h = IntegerArgumentType.integer(Cadre.HAUT, Cadre.MAX);
        return Commands.literal("couloir").then(Commands.literal("liste").executes(c -> { StringBuilder b = new StringBuilder("Couloirs :"); for (Couloir k : de(c.getSource().getServer()).tous.values()) b.append("\n").append(k.nom).append(" · ").append(k.univers).append(k.a == null ? " · sans entrée" : " · de " + lieu(k.a)).append(k.b == null ? " · sans sortie" : " à " + lieu(k.b)).append(k.oblige ? " · obligé" : "").append(k.retour ? " · deux sens" : ""); return dire(c, b.toString(), true); }))
            .then(Commands.argument("nom", StringArgumentType.word())
                .then(Commands.literal("entree").then(Commands.argument("univers", StringArgumentType.word()).then(Commands.argument("porte", porte).executes(c -> entree(c, false)).then(Commands.argument("l", l).then(Commands.argument("h", h).executes(c -> entree(c, true)))))))
                .then(Commands.literal("sortie").then(Commands.argument("porte", porte).executes(c -> sortie(c, false)).then(Commands.argument("l", l).then(Commands.argument("h", h).executes(c -> sortie(c, true))))))
                .then(Commands.literal("ailleurs").then(Commands.argument("univers", StringArgumentType.word()).then(Commands.argument("dimension", ResourceLocationArgument.id()).then(Commands.argument("ou", Vec3Argument.vec3()).then(Commands.argument("yaw", FloatArgumentType.floatArg(-360, 360)).then(Commands.argument("porte", porte).executes(c -> { Vec3 v = Vec3Argument.getVec3(c, "ou"); Adresse a = new Adresse(mot(c, "univers"), ResourceLocationArgument.getId(c, "dimension").toString(), v.x, v.y, v.z, ""); String non = Voisins.refus(a, Acces.COULOIR); if (non != null) return dire(c, non, false); Couloir k = prendre(c); k.b = new Bout(a, net.minecraft.util.Mth.wrapDegrees(FloatArgumentType.getFloat(c, "yaw") + 180), mot(c, "porte"), 0, 0); return poser(c, k); })))))))
                .then(Commands.literal("oblige").then(Commands.argument("oui", BoolArgumentType.bool()).executes(c -> { Couloir k = prendre(c); k.oblige = BoolArgumentType.getBool(c, "oui"); return poser(c, k); })))
                .then(Commands.literal("retour").then(Commands.argument("oui", BoolArgumentType.bool()).executes(c -> { Couloir k = prendre(c); k.retour = BoolArgumentType.getBool(c, "oui"); return poser(c, k); })))
                .then(Commands.literal("fermer").executes(c -> { var d = de(c.getSource().getServer()); boolean la = d.tous.remove(mot(c, "nom")) != null; d.setDirty(); return dire(c, la ? "Couloir fermé" : "Pas de couloir de ce nom", la); })));
    }
    private static String lieu(Bout b) { return (b.ou.ici() ? "" : b.ou.univers() + " ") + Univers.nomDe(b.ou.dimension()) + " " + BlockPos.containing(b.place()).toShortString(); }
}
