package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.scene.*;

/**
 * Une faille : le joueur appuie sur une touche, choisit un univers, et la réalité se déchire devant lui (docs/FAILLES.md). D'un Minecraft, c'est une Porte au contour quelconque ; d'une scène, c'est l'univers qui dit si et où, et Couloirs qui mène le corps quand on en sort ailleurs.
 * Ce qu'elle coûte : le droit de la tablette. En créatif et depuis une scène, rien ; sinon, en avoir une dans son sac (elle ne s'use pas). Une par joueur.
 */
final class Failles {
    /** La porte d'une scène qu'est la faille du visiteur. */ static final String NOM = "faille";
    /** Ouverte 30 s ; la fissure attend son univers 20 s au plus, puis renonce. */ static final long DUREE = 30_000; static final int PATIENCE = 400;

    // --- ce que l'univers permet : `failles` dans univers.json ---------------------------------------------------------------------
    record Zone(String dimension, double x, double z, double rayon) { boolean la(String d, double a, double b) { return dimension.equals(d) && (rayon <= 0 || (a - x) * (a - x) + (b - z) * (b - z) < rayon * rayon); } }
    record Regle(boolean oui, List<Zone> interdites, String contour, /** L'ancienne ouverture, au lieu d'un trou de ver. */ boolean dechire) {
        static final Regle BASE = new Regle(true, List.of(), "", false);
        static Regle lire(JsonObject u) {
            if (!u.has("failles")) return BASE; if (u.get("failles").isJsonPrimitive()) return new Regle(u.get("failles").getAsBoolean(), List.of(), "", false); JsonObject o = u.getAsJsonObject("failles"); List<Zone> l = new ArrayList<>();
            if (o.has("interdites")) for (JsonElement e : o.getAsJsonArray("interdites")) { if (e.isJsonPrimitive()) { l.add(new Zone(e.getAsString(), 0, 0, 0)); continue; } JsonObject z = e.getAsJsonObject(); l.add(new Zone(z.get("dimension").getAsString(), z.get("x").getAsDouble(), z.get("z").getAsDouble(), z.get("rayon").getAsDouble())); }
            String q = o.has("ouverture") ? o.get("ouverture").getAsString() : "trou de ver"; if (!q.equals("trou de ver") && !q.equals("déchirure")) throw new IllegalStateException("failles : « ouverture » veut « trou de ver » ou « déchirure »"); String c = o.has("contour") ? o.get("contour").getAsString() : ""; if (!c.isEmpty() && (c.length() > Contour.LONG - 24 || Contour.lire(c) == null)) throw new IllegalStateException("failles : « contour » veut 3 à 64 points « x,y », en mètres, sans se croiser"); return new Regle(true, List.copyOf(l), c, q.equals("déchirure"));
        }
    }
    static Regle regle = Regle.BASE;
    static boolean interdite(ServerLevel l, double x, double z) { if (!regle.oui) return true; for (Zone q : regle.interdites) if (q.la(Acces.nom(l), x, z)) return true; return false; }

    // --- qui en est où ---------------------------------------------------------------------------------------------------------------
    private static final Map<UUID, Porte> SIENNES = new HashMap<>(); private static final Map<UUID, Long> DERNIERE = new HashMap<>();
    /** La scène où il est ; et celle vers où sa faille l'emmènerait, ou le ramènerait. */ private static final Map<UUID, Adresse> OU = new HashMap<>(), VERS = new HashMap<>();
    static void est(ServerPlayer j, Adresse a) { VERS.remove(j.getUUID()); if (a == null) OU.remove(j.getUUID()); else OU.put(j.getUUID(), a); }
    static void sienne(ServerPlayer j, Porte p) { if (p != null) SIENNES.put(j.getUUID(), p); }
    static void vider() { SIENNES.clear(); DERNIERE.clear(); OU.clear(); VERS.clear(); }
    /** Une phrase, là où il est : dans Minecraft ou dans une scène. */
    static void dire(ServerPlayer j, String mot) { if (j.connection.hasChannel(Reseau.Fendue.T)) PacketDistributor.sendToPlayer(j, new Reseau.Fendue(false, mot, "")); }

    static void geste(ServerPlayer j, Reseau.Fendre f) {
        UUID u = j.getUUID(); Porte p = SIENNES.get(u); if (p != null && (p.isRemoved() || p.etat() == 2)) { SIENNES.remove(u); p = null; }
        switch (f.quoi()) {
            case "liste" -> { Adresse o = OU.get(u); String ici = Acces.nom(j.level()); PacketDistributor.sendToPlayer(j, new Reseau.Lieux(NOM, TabletteItem.lieux(j, Acces.TABLETTE).stream().filter(l -> o != null ? !(l.univers().equals(o.univers()) && (l.dimension().equals(o.dimension()) || !separes(o))) : !(l.univers().isEmpty() && l.dimension().equals(ici))).toList(), "")); }
            case "prete" -> { if (p != null) p.accuser(); }
            case "fermer" -> { if (p != null) p.fermer(); SIENNES.remove(u); VERS.remove(u); Couloirs.recoudre(j); }
            // d'une scène à l'autre, sans que le corps bouge : on retient seulement où il est
            case "passe" -> { Adresse o = OU.get(u), v = VERS.get(u); if (o != null && v != null) { OU.put(u, v); VERS.put(u, o); } }
            case "ouvrir" -> { String non = ouvrir(j, f, p); if (non != null) dire(j, non); }
            default -> { }
        }
    }
    /** Ses portes sont des lieux sans partie commune (docs/LIEUX.md) : on peut aller de l'un à l'autre. */ private static boolean separes(Adresse a) { Voisins.Voisin v = Voisins.voisin(a.univers()); return v != null && v.lieux; }
    /** null : elle s'ouvre. */
    private static String ouvrir(ServerPlayer j, Reseau.Fendre f, Porte avant) {
        UUID u = j.getUUID(); long t = System.currentTimeMillis(); if (t - DERNIERE.getOrDefault(u, 0L) < 1000) return "Un instant"; if (!j.isAlive() || j.isSpectator() || !(f.forme().startsWith("faille:") && Contour.lire(f.forme()) != null || Trou.bon(f.forme()))) return "Pas maintenant";
        ServerLevel l = j.serverLevel(); Adresse a = new Adresse(f.vers().univers(), f.vers().dimension(), j.getX(), Adresse.SURFACE, j.getZ(), ""), o = OU.get(u); boolean dehors = Scenes.parti(u); if (dehors != (o != null)) return "Pas maintenant";
        if (Couloirs.tenu(j)) return "Un couloir se finit, il ne se déchire pas"; String non = Porte.refus(l, Acces.TABLETTE, a); if (non != null) return non; ServerLevel la = a.ici() ? l.getServer().getLevel(a.cle()) : null; if (la != null && interdite(la, a.x(), a.z())) return "Rien ne se déchire là-bas";
        if (dehors) {
            if (a.univers().equals(o.univers()) && (a.dimension().equals(o.dimension()) || !separes(o))) return "Tu y es déjà"; if (avant != null) { avant.fermer(); SIENNES.remove(u); } DERNIERE.put(u, t);
            if (Scenes.est(a)) { String e = Scenes.entree(a); if (e.isEmpty()) return "Cet univers ne répond pas"; VERS.put(u, a); PacketDistributor.sendToPlayer(j, new Reseau.Fendue(true, Voisins.nom(a), e)); return null; }
            if (!Couloirs.fendre(j, a, f.forme(), o)) return "Pas maintenant"; PacketDistributor.sendToPlayer(j, new Reseau.Fendue(true, Voisins.nom(a), "")); return null;
        }
        if (a.ici() && a.dimension().equals(Acces.nom(l))) return "Tu y es déjà"; if (interdite(l, j.getX(), j.getZ())) return "Rien ne se déchire ici";
        if (!j.isCreative()) { if (!j.mayBuild()) return "Rien ne se déchire ici"; if (!j.getInventory().contains(s -> s.getItem() instanceof TabletteItem x && x.sorte.equals(Acces.TABLETTE))) return "Il te faut une tablette dans ton sac"; }
        Lieu q = place(l, j); if (q == null) return "Pas la place ici"; if (avant != null) avant.fermer(); String forme = forme(a, f.forme(), q.rayon);
        Porte p = Porte.faille(l, q.ou, q.yaw, a, forme, UUID.randomUUID(), u, 0, DUREE + PATIENCE * 50L + 5000); if (p == null) return "Pas la place ici"; DERNIERE.put(u, t); SIENNES.put(u, p); return null;
    }

    // --- où elle s'ouvre ---------------------------------------------------------------------------------------------------------------
    record Lieu(Vec3 ou, float yaw, /** Ce qui tient là d'un trou de ver. */ float rayon) { }
    /** Ce qui s'ouvre : ce qu'il demande, ou ce que cet univers, et celui d'en face, savent faire. */
    static String forme(Adresse vers, String demande, float rayon) { boolean ver = Trou.est(demande); String f = ver ? Trou.faille(demande) : demande; if (!regle.contour.isEmpty()) return f.substring(7) + "|" + regle.contour; return !ver || regle.dechire || !vers.ici() && !Scenes.est(vers) && !Voisins.ver(vers.univers()) ? f : Trou.avec(demande, rayon); }
    private static float rayon(ServerLevel l, Vec3 v) { for (float r : new float[]{1.2f, .95f}) if (l.noBlockCollision(null, AABB.ofSize(v.add(0, Trou.MILIEU, 0), 2 * r, 2 * r, 2 * r))) return r; return .75f; }
    /** Devant lui, à deux ou trois blocs ; sinon la fissure cherche à côté. */
    static Lieu place(ServerLevel l, ServerPlayer j) { for (double d : new double[]{2.6, 3.2, 2, 1.6}) for (int a : new int[]{0, 18, -18, 38, -38, 62, -62, 90, -90, 130, -130, 180}) { Lieu q = place(l, j, j.getYRot() + a, d); if (q != null) return q; } return null; }
    private static Lieu place(ServerLevel l, ServerPlayer j, float yaw, double d) {
        Vec3 n = Vec3.directionFromRotation(0, yaw), v = j.position().add(n.scale(d)), oeil = j.getEyePosition(); var sol = l.clip(new ClipContext(v.add(0, 1.2, 0), v.add(0, j.onGround() ? -1.6 : -.6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, j));
        if (sol.getType() == HitResult.Type.MISS) { if (j.onGround()) return null; } else if (sol.isInside()) return null; else v = sol.getLocation();
        // assez large, assez haute, et de quoi se tenir derrière ; rien entre lui et elle
        Vec3 c = new Vec3(-n.z, 0, n.x); for (double x : new double[]{-.55, 0, .55}) if (!l.noBlockCollision(null, AABB.ofSize(v.add(c.scale(x)).add(0, 1.22, 0), .5, 2.3, .5))) return null; if (!Porte.libre(l, v.add(n.scale(.7))) && !Porte.libre(l, v.add(n.scale(.7)).add(0, 1, 0))) return null;
        for (double y : new double[]{.5, 1.7}) if (l.clip(new ClipContext(oeil, v.add(0, y, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, j)).getType() != HitResult.Type.MISS) return null;
        if (!l.getEntitiesOfClass(Porte.class, AABB.ofSize(v.add(0, 1.2, 0), 2, 2, 2), p -> p.etat() != 2).isEmpty()) return null; return new Lieu(v, net.minecraft.util.Mth.wrapDegrees(yaw + 180), rayon(l, v));
    }
    private Failles() {}
}
