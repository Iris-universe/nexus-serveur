package nexus;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * Voir le monde à travers une porte, quand Immersive Portals est là (facultatif) : deux de ses portails, un par face : un rectangle dans un cadre, un ovale pour une tablette.
 * Ils montrent, c'est tout : passer reste l'affaire de Porte, avec ses règles d'accès. Fabriqués par leurs données, sans dépendre de son code.
 */
final class Fenetre {
    static final boolean POSSIBLE = ModList.get().isLoaded("immersive_portals_core");
    /** Dessiner un deuxième monde coûte : seulement quand quelqu'un est près. */
    static final int PRES = 24, LOIN = 32;
    static final float MOITIE_L = .775f, MOITIE_H = 1.172f, MILIEU = 1.3f;
    private static final Set<UUID> NOTRES = new HashSet<>();

    static List<Entity> ouvrir(ServerLevel l, Porte p, ServerLevel vers, Vec3 arrivee) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(net.minecraft.resources.ResourceLocation.parse("immersive_portals:portal")).orElse(null); if (type == null) return List.of();
        List<Entity> r = new ArrayList<>(); double a = Math.toRadians(p.getYRot());
        boolean ver = p.ver(); /* un trou de ver se dessine seul (client/Trous) : ici, de quoi faire venir le terrain d'en face et ses sons */ for (int s = -1; s <= (ver ? -1 : 1); s += 2) {
            Entity e = type.create(l); if (e == null) break; CompoundTag t = new CompoundTag(); ListTag pos = new ListTag(); for (double v : new double[]{p.getX(), p.getY() + p.milieu(), p.getZ()}) pos.add(DoubleTag.valueOf(v)); t.put("Pos", pos);
            nexus.scene.Contour f = nexus.scene.Contour.lire(p.forme()); t.putDouble("width", p.grande() ? p.largeur() : 2 * (f != null ? f.large() : MOITIE_L)); t.putDouble("height", p.grande() ? p.hauteur() : 2 * (f != null ? f.haute(MILIEU) : MOITIE_H)); vecteur(t, "axisW", new Vec3(s * Math.cos(a), 0, s * Math.sin(a))); vecteur(t, "axisH", new Vec3(0, 1, 0)); vecteur(t, "destination", arrivee.add(0, p.milieu(), 0)); t.putString("dimensionTo", Acces.nom(vers));
            for (String k : List.of("teleportable", "interactable", "hasCrossPortalCollision", "fuseView")) t.putBoolean(k, false); t.putBoolean("doRenderPlayer", true); t.putBoolean("isVisible", !ver);
            t.putDouble("scale", 1); t.putDouble("rotationA", 1); t.putString("portalTag", ver ? "nexus-ver" : "nexus"); if (!p.grande()) t.put("portalShape", f != null ? contour(f, s) : ovale());
            e.load(t); NOTRES.add(e.getUUID()); if (l.addFreshEntity(e)) r.add(e); else NOTRES.remove(e.getUUID());
        }
        return r;
    }
    private static final java.lang.invoke.MethodHandle PASSER = passage();
    private static java.lang.invoke.MethodHandle passage() {
        if (POSSIBLE) try { return java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("qouteall.imm_ptl.core.api.PortalAPI"), "teleportEntity", java.lang.invoke.MethodType.methodType(Entity.class, Entity.class, ServerLevel.class, Vec3.class)); }
        catch (ReflectiveOperationException e) { com.mojang.logging.LogUtils.getLogger().warn("Immersive Portals a changé : passage avec écran de chargement", e); }
        return null;
    }
    /** Le joueur voit déjà l'autre côté : il y passe sans écran de chargement. null : le chemin normal. */
    static Entity passer(Entity e, ServerLevel vers, Vec3 v) {
        if (PASSER == null || !(e instanceof net.minecraft.server.level.ServerPlayer) || e.isPassenger() || e.isVehicle()) return null;
        try { return Acces.controle(e, () -> { try { return (Entity) PASSER.invokeExact(e, vers, v); } catch (Throwable t) { throw new IllegalStateException(t); } }); }
        catch (IllegalStateException t) { com.mojang.logging.LogUtils.getLogger().warn("Passage direct raté", t); return null; }
    }
    static void fermer(List<Entity> l) { for (Entity e : l) { NOTRES.remove(e.getUUID()); e.discard(); } }
    static boolean notre(Entity e) { return NOTRES.contains(e.getUUID()); }
    /** Un éventail de 28 triangles, de -1 à 1. */
    private static CompoundTag ovale() {
        ListTag p = new ListTag(), t = new ListTag(); int n = 28; p.add(DoubleTag.valueOf(0)); p.add(DoubleTag.valueOf(0));
        for (int i = 0; i < n; i++) { p.add(DoubleTag.valueOf(Math.cos(i * 2 * Math.PI / n))); p.add(DoubleTag.valueOf(Math.sin(i * 2 * Math.PI / n))); for (int k : new int[]{0, 1 + i, 1 + (i + 1) % n}) t.add(IntTag.valueOf(k)); }
        CompoundTag m = new CompoundTag(), o = new CompoundTag(); m.put("pointCoords", p); m.put("triangles", t); o.putString("type", "specialFlat"); o.put("shape", m); return o;
    }
    /** Un contour quelconque, vu par cette face : l'autre le voit à l'envers. */
    private static CompoundTag contour(nexus.scene.Contour k, int s) {
        ListTag p = new ListTag(), t = new ListTag(); float w = k.large(), h = k.haute(MILIEU); for (int i = 0; i < k.xy.length; i += 2) { p.add(DoubleTag.valueOf(s * k.xy[i] / w)); p.add(DoubleTag.valueOf((k.xy[i + 1] - MILIEU) / h)); } int[] x = k.triangles; for (int i = 0; i < x.length; i += 3) for (int q : s > 0 ? new int[]{x[i], x[i + 1], x[i + 2]} : new int[]{x[i], x[i + 2], x[i + 1]}) t.add(IntTag.valueOf(q));
        CompoundTag m = new CompoundTag(), o = new CompoundTag(); m.put("pointCoords", p); m.put("triangles", t); o.putString("type", "specialFlat"); o.put("shape", m); return o;
    }
    private static void vecteur(CompoundTag t, String k, Vec3 v) { t.putDouble(k + "X", v.x); t.putDouble(k + "Y", v.y); t.putDouble(k + "Z", v.z); }
    private Fenetre() {}
}
