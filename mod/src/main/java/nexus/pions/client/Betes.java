package nexus.pions.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.pions.*;

/** Les créatures décrites par une Allure : leur dessin, leurs gestes, leurs bruits, et la conduite de celles qu'on monte. Le jeu de qui la mène calcule où elle va, comme pour un cheval ; tout le reste se décide au serveur. */
public final class Betes {
    static final KeyMapping[] TOUCHES = new KeyMapping[Etranger.TOUCHES]; private static final boolean[] TENUES = new boolean[Etranger.TOUCHES]; private static final int[] PAR_DEFAUT = {com.mojang.blaze3d.platform.InputConstants.KEY_G, com.mojang.blaze3d.platform.InputConstants.KEY_H, com.mojang.blaze3d.platform.InputConstants.KEY_J};
    private static final Map<EntityType<?>, Optional<Allure>> ALLURES = new IdentityHashMap<>(); private static final Map<Entity, Vie> VIES = new WeakHashMap<>(); private static final Map<Integer, float[]> EN_AVANCE = new HashMap<>();
    /** Ce qu'une créature a en tête d'un tour à l'autre. */
    static final class Vie { final Allure a; final double[] v, avant; final boolean[] bruit; float cap; int vu = -1; Vie(Allure a) { this.a = a; v = a.depart.clone(); avant = a.depart.clone(); bruit = new boolean[a.bruits.size()]; } double lit(Formule f) { return f.v(v); } void met(String k, double x) { int i = a.ou(k); v[i] = Double.isFinite(x) ? x : 0; } }

    static void brancher(IEventBus bus, IEventBus jeu) {
        for (int i = 0; i < TOUCHES.length; i++) TOUCHES[i] = new KeyMapping("key.nexus.univers" + (i + 1), PAR_DEFAUT[i], "key.categories.nexus"); bus.addListener((RegisterKeyMappingsEvent e) -> { for (var t : TOUCHES) e.register(t); });
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> { for (var t : Declares.types()) e.registerEntityRenderer(t, c -> dessin(c, allure(t))); });
        bus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) m -> { for (var t : Declares.types()) ALLURES.remove(t); }));
        jeu.addListener((ClientTickEvent.Post e) -> touches()); jeu.addListener((EntityTickEvent.Post e) -> { if (e.getEntity() instanceof LivingEntity v && v.level().isClientSide) tour(v); });
        jeu.addListener((CalculateDetachedCameraDistanceEvent e) -> { if (e.getCamera().getEntity() != null && e.getCamera().getEntity().getVehicle() instanceof LivingEntity b && vie(b) instanceof Vie v) e.setDistance((float) (e.getDistance() * Math.clamp(v.lit(v.a.camera), .2, 12))); });
        Creatures.conduite = new Creatures.Conduite() {
            @Override public boolean retient(LivingEntity e) { return vie(e) instanceof Vie v && v.a.selle != null && v.lit(v.a.selle.retient()) != 0; }
            @Override public LivingEntity pilote(LivingEntity e) { return e.getFirstPassenger() instanceof net.minecraft.world.entity.player.Player p && vie(e) instanceof Vie v && v.a.selle != null && v.lit(v.a.selle.pilote()) != 0 ? p : null; }
            @Override public Vec3 siege(LivingEntity e, Entity p) { Vie v = vie(e); if (v == null || v.a.selle == null || v.a.selle.places().isEmpty()) return null; var l = v.a.selle.places(); Formule[] f = l.get(Math.clamp(e.getPassengers().indexOf(p), 0, l.size() - 1)); return new Vec3(v.lit(f[0]), v.lit(f[1]), v.lit(f[2])).yRot(-e.getYRot() * Mth.DEG_TO_RAD); }
        };
    }
    /** L'Allure d'une sorte : la sienne dans les fichiers de son univers, ou rien. */
    static Allure allure(EntityType<?> t) {
        var o = ALLURES.get(t); if (o != null) return o.orElse(null); Allure a = null; if (Declares.types().contains(t)) { var k = BuiltInRegistries.ENTITY_TYPE.getKey(t); try (var in = Minecraft.getInstance().getResourceManager().open(k.withPath("creatures/" + k.getPath() + ".json"))) { a = new Allure(in.readAllBytes()); } catch (Exception e) { Etranger.LOG.warn("Créature {} : {}", k, e.toString()); } } ALLURES.put(t, Optional.ofNullable(a)); return a;
    }
    static Vie vie(LivingEntity e) { Allure a = allure(e.getType()); if (a == null) return null; Vie v = VIES.get(e); if (v == null || v.a != a) { VIES.put(e, v = new Vie(a)); v.cap = e.yBodyRot; var d = EN_AVANCE.remove(e.getId()); if (d != null) dire(v, d); } return v; }

    // --- poser, retirer
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void poser(Lot l, Paquet p) {
        int n = 0; for (var e : l.liste(BuiltInRegistries.ENTITY_TYPE).entrySet()) { Allure a = null; byte[] b = p.lire(e.getKey(), "creatures", ".json"); if (b != null) try { a = new Allure(b); n++; } catch (RuntimeException x) { Etranger.LOG.warn("Créature {} : {}", e.getKey(), x.toString()); } Allure f = a; ALLURES.put((EntityType<?>) e.getValue(), Optional.ofNullable(f)); EntityRenderers.PROVIDERS.put((EntityType) e.getValue(), (EntityRendererProvider) c -> dessin(c, f)); }
        if (n > 0) l.compte.put("créatures animées", n); for (var t : l.menus) MenuScreens.SCREENS.put(t, (MenuScreens.ScreenConstructor) (MenuScreens.ScreenConstructor<Pions.MenuPion, Ecran>) Ecran::new);
        Minecraft mc = Minecraft.getInstance(); EntityRenderDispatcher d = mc.getEntityRenderDispatcher(); var c = new EntityRendererProvider.Context(d, mc.getItemRenderer(), mc.getBlockRenderer(), d.itemInHandRenderer, mc.getResourceManager(), mc.getEntityModels(), mc.font); var m = new HashMap<EntityType<?>, EntityRenderer<?>>(d.renderers); for (var t : l.creatures) m.put(t, EntityRenderers.PROVIDERS.get(t).create((EntityRendererProvider.Context) c)); d.renderers = m;
    }
    static void retirer(List<Lot> lots) { var d = Minecraft.getInstance().getEntityRenderDispatcher(); var m = new HashMap<>(d.renderers); for (Lot l : lots) { l.menus.forEach(MenuScreens.SCREENS::remove); for (var t : l.creatures) { EntityRenderers.PROVIDERS.remove(t); ALLURES.remove(t); m.remove(t); } } d.renderers = m; VIES.clear(); EN_AVANCE.clear(); }

    // --- ce que le serveur en dit
    /** Les mêmes valeurs, pour une créature qu'aucun monde ne contient (client/Apparitions). */ public static void dire(LivingEntity b, float[] x) { if (vie(b) instanceof Vie v) dire(v, x); }
    static void dire(Etranger.Etats e) { Level l = Minecraft.getInstance().level; if (l != null && l.getEntity(e.entite()) instanceof LivingEntity b && vie(b) instanceof Vie v) dire(v, e.valeurs()); else { if (EN_AVANCE.size() > 4000) EN_AVANCE.clear(); EN_AVANCE.put(e.entite(), e.valeurs()); } }
    private static void dire(Vie v, float[] x) { for (int i = 0; i < Math.min(x.length, v.a.entrees); i++) v.v[Allure.CONNUS.size() + i] = Float.isFinite(x[i]) ? x[i] : 0; }

    // --- un tour
    private static void touches() {
        LocalPlayer j = Minecraft.getInstance().player; for (int i = 0; i < TOUCHES.length; i++) { boolean b = j != null && TOUCHES[i].isDown(); if (b == TENUES[i]) continue; TENUES[i] = b; if (j != null && j.connection.hasChannel(Etranger.Touche.T)) PacketDistributor.sendToServer(new Etranger.Touche(i, b)); }
    }
    private static double b(boolean x) { return x ? 1 : 0; }
    private static void sentir(LivingEntity e, Vie v, float t) {
        Minecraft mc = Minecraft.getInstance(); double dx = e.getX() - e.xo, dy = e.getY() - e.yo, dz = e.getZ() - e.zo; float ech = Math.max(.01f, e.getScale()); LocalPlayer j = mc.player; boolean moi = j != null && e.hasPassenger(j); Vec3 vise = e.getFirstPassenger() instanceof net.minecraft.world.entity.player.Player p ? p.getViewVector(t) : Vec3.directionFromRotation(e.getViewXRot(t), Mth.rotLerp(t, e.yHeadRotO, e.yHeadRot));
        double[] x = {0, 0, e.tickCount + t, Mth.wrapDegrees(e.getYHeadRot() - e.yBodyRot), e.getXRot(), b(e.isBaby()), b(e.onGround()), b(e.isInWater()), e.hurtTime, e.deathTime, e.getAttackAnim(t), e.getHealth() / Math.max(1, e.getMaxHealth()), dx, dy, dz, Math.hypot(dx, dz), e.yBodyRot, Mth.wrapDegrees(e.yBodyRot - v.cap), e.getId(), e.tickCount, Regles.facteur(e), ech, b(e.isVehicle()), b(moi && mc.options.getCameraType().isFirstPerson()), b(e.isPassenger() || e instanceof TamableAnimal a && a.isInSittingPose()), e.getBbWidth() / ech, e.getBbHeight() / ech, b(e.isInvisible())};
        System.arraycopy(x, 0, v.v, 0, x.length); v.v[v.a.ou("pas")] = e.walkAnimation.position(t); v.v[v.a.ou("elan")] = Math.min(1, e.walkAnimation.speed(t)); v.met("px", vise.x); v.met("py", vise.y); v.met("pz", vise.z); v.met("x", e.getX()); v.met("y", e.getY()); v.met("z", e.getZ()); v.met("pente", e.getXRot());
        Vec3 m = e.getDeltaMovement(); v.met("mx", m.x); v.met("my", m.y); v.met("mz", m.z); v.met("g", e.getGravity()); v.met("choc", b(e.horizontalCollision)); if (moi) { v.met("avant", j.zza); v.met("cote", j.xxa); v.met("saut", b(j.jumping && !RETENU)); v.met("accroupi", b(j.isShiftKeyDown())); v.met("regard", j.getYRot()); v.met("regard_v", j.getXRot()); for (int i = 0; i < TOUCHES.length; i++) v.met("touche" + (i + 1), b(TENUES[i])); } else for (String k : List.of("avant", "cote", "saut", "accroupi", "touche1", "touche2", "touche3")) v.met(k, 0);
    }
    private static void calculer(Vie v, List<Allure.Calcul> l) { for (var c : l) v.v[c.place()] = c.f().v(v.v); }
    /** Chaque tour, qu'on la regarde ou non : sa mémoire, ses bruits, ce qu'elle souffle. */
    private static void tour(LivingEntity e) {
        Vie v = vie(e); if (v == null || v.vu == e.tickCount) return; v.vu = e.tickCount; System.arraycopy(v.v, 0, v.avant, 0, v.v.length); sentir(e, v, 1); calculer(v, v.a.tour); v.cap = e.yBodyRot; Level l = e.level();
        for (int i = 0; i < v.bruit.length; i++) { var b = v.a.bruits.get(i); boolean s = v.lit(b.si()) != 0; if (s && !v.bruit[i] && !e.isSilent()) l.playLocalSound(e.getX(), e.getY(), e.getZ(), son(b.son()), e.getSoundSource(), (float) Math.clamp(v.lit(b.volume()), 0, 8), (float) Math.clamp(v.lit(b.ton()), .5, 2), false); v.bruit[i] = s; }
        for (var p : v.a.poussieres) { int n = (int) Math.clamp(v.lit(p.nombre()), 0, 32); if (n == 0) continue; var o = Regles.particule(p.quoi(), l.registryAccess()); if (o == null) continue; Formule[] f = p.ou(); for (int i = 0; i < n; i++) l.addParticle(o, true, e.getX() + v.lit(f[0]), e.getY() + v.lit(f[1]), e.getZ() + v.lit(f[2]), v.lit(f[3]), v.lit(f[4]), v.lit(f[5])); }
    }
    private static SoundEvent son(ResourceLocation k) { Lot l = Arrivee.ici(); SoundEvent s = l == null ? BuiltInRegistries.SOUND_EVENT.get(k) : l.get(BuiltInRegistries.SOUND_EVENT, k); return s != null ? s : SoundEvent.createVariableRangeEvent(k); }

    // --- la mener
    private static Object ici; private static boolean RETENU, DEDANS;
    /** Vrai : elle vient d'avancer selon son Allure (mixin/PionConduiteMixin). La touche « monter » encore tenue en changeant de monde ne compte plus : elle ramènerait aussitôt d'où l'on vient. */
    public static boolean conduire(LivingEntity e) {
        LocalPlayer j = Minecraft.getInstance().player; if (DEDANS || j == null || e.getControllingPassenger() != j || !(vie(e) instanceof Vie v) || v.a.selle == null) return false; var s = v.a.selle; if (ici != e.level().dimension()) { RETENU = ici != null; ici = e.level().dimension(); } if (!j.jumping) RETENU = false;
        sentir(e, v, 1); calculer(v, s.tour()); e.setYRot((float) Mth.wrapDegrees(v.lit(s.lacet()))); e.setXRot((float) Math.clamp(v.lit(s.tangage()), -90, 90)); e.yBodyRot = e.getYRot(); e.yHeadRot = j.getYRot(); v.met("cap", e.getYRot());
        if (v.lit(s.marche()) != 0) { e.setSpeed((float) Math.clamp(v.lit(s.vitesse()), 0, 2)); Vec3 p = new Vec3(Math.clamp(v.lit(s.pas()[0]), -1, 1), 0, Math.clamp(v.lit(s.pas()[1]), -1, 1)); DEDANS = true; try { e.travel(p); } finally { DEDANS = false; } return true; }
        Vec3 d = new Vec3(Math.clamp(v.lit(s.va()[0]), -4, 4), Math.clamp(v.lit(s.va()[1]), -4, 4), Math.clamp(v.lit(s.va()[2]), -4, 4)); e.setDeltaMovement(d); e.move(MoverType.SELF, d); e.resetFallDistance(); e.calculateEntityAnimation(true); return true;
    }

    // --- le dessin
    @SuppressWarnings({"unchecked", "rawtypes"}) private static EntityRenderer dessin(EntityRendererProvider.Context c, Allure a) { return a == null ? new Boite(c) : new Dessin(c, a); }
    /** Sans Allure : l'objet qu'elle porte, ou ses contours. */
    private static final class Boite extends EntityRenderer<Entity> {
        Boite(EntityRendererProvider.Context c) { super(c); } @Override public ResourceLocation getTextureLocation(Entity e) { return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS; }
        @Override public void render(Entity e, float y, float t, PoseStack s, MultiBufferSource b, int l) { if (e instanceof ItemSupplier i) Minecraft.getInstance().getItemRenderer().renderStatic(i.getItem(), net.minecraft.world.item.ItemDisplayContext.GROUND, l, OverlayTexture.NO_OVERLAY, s, b, e.level(), e.getId()); else LevelRenderer.renderLineBox(s, b.getBuffer(RenderType.lines()), e.getBoundingBox().move(-e.getX(), -e.getY(), -e.getZ()), .3f, .8f, 1, 1); super.render(e, y, t, s, b, l); }
    }
    private static final class Corps extends EntityModel<LivingEntity> {
        final Allure a; final ModelPart racine; final ModelPart[] os; float t; Vie v;
        Corps(Allure a) {
            super(RenderType::entityCutoutNoCull); this.a = a; MeshDefinition m = new MeshDefinition(); PartDefinition[] d = new PartDefinition[a.os.size()]; int i = 0;
            for (var o : a.os) { CubeListBuilder c = CubeListBuilder.create(); for (var q : o.boites()) { float[] x = q.o(), w = q.d(); c.texOffs(q.u(), q.v()).mirror(q.miroir()); var mince = w[0] == 0 ? Direction.EAST : w[1] == 0 ? Direction.DOWN : w[2] == 0 ? Direction.NORTH : null; // sans épaisseur : une seule face, vue des deux côtés, sinon elles se disputent
                    if (mince != null) c.addBox(x[0], x[1], x[2], w[0], w[1], w[2], Set.of(mince)); else c.addBox(x[0], x[1], x[2], w[0], w[1], w[2], new CubeDeformation(q.gonfle())); }
                d[i] = (o.parent() < 0 ? m.getRoot() : d[o.parent()]).addOrReplaceChild("o" + i, c, PartPose.offsetAndRotation(o.pivot()[0], o.pivot()[1], o.pivot()[2], o.rot()[0], o.rot()[1], o.rot()[2])); i++; }
            racine = LayerDefinition.create(m, a.tl, a.th).bakeRoot(); os = new ModelPart[a.os.size()]; for (i = 0; i < os.length; i++) os[i] = (a.os.get(i).parent() < 0 ? racine : os[a.os.get(i).parent()]).getChild("o" + i);
        }
        @Override public void prepareMobModel(LivingEntity e, float pas, float elan, float partiel) { t = partiel; }
        /** Entre deux tours, ce qui se souvient glisse. */
        static void instant(LivingEntity e, Vie v, float t) { double[] g = new double[v.a.souvenirs.length]; for (int i = 0; i < g.length; i++) g[i] = v.v[v.a.souvenirs[i]]; sentir(e, v, t); for (int i = 0; i < g.length; i++) { int k = v.a.souvenirs[i]; v.v[k] = v.avant[k] + (g[i] - v.avant[k]) * t; } }
        static double[] garder(Vie v) { return v.v.clone(); } static void rendre(Vie v, double[] x) { System.arraycopy(x, 0, v.v, 0, x.length); }
        @Override public void setupAnim(LivingEntity e, float pas, float elan, float age, float lacet, float hauteur) {
            for (ModelPart p : os) { p.resetPose(); p.visible = true; } v = vie(e); if (v == null) return; double[] g = garder(v); try { instant(e, v, t); v.met("pas", pas); v.met("elan", elan); v.met("age", age); v.met("lacet", lacet); v.met("hauteur", hauteur); calculer(v, a.image);
                for (var x : a.gestes) { double k = x.f().v(v.v) * x.signe(); ModelPart p = os[x.os()]; switch (x.axe()) { case 0 -> p.xRot += (float) (k * Mth.DEG_TO_RAD); case 1 -> p.yRot += (float) (k * Mth.DEG_TO_RAD); case 2 -> p.zRot += (float) (k * Mth.DEG_TO_RAD); case 3 -> p.x += (float) k; case 4 -> p.y += (float) k; case 5 -> p.z += (float) k; case 6 -> p.xScale = (float) k; case 7 -> p.yScale = (float) k; case 8 -> p.zScale = (float) k; default -> p.visible = k != 0; } } } finally { rendre(v, g); }
        }
        @Override public void renderToBuffer(PoseStack p, VertexConsumer c, int l, int o, int k) { racine.render(p, c, l, o, k); }
    }
    private static final class Dessin extends LivingEntityRenderer<LivingEntity, Corps> {
        private final Allure a;
        Dessin(EntityRendererProvider.Context c, Allure a) {
            super(c, new Corps(a), a.ombre); this.a = a; for (var x : a.couches) { RenderType r = x.lueur() ? RenderType.eyes(image(x.texture())) : RenderType.entityTranslucent(image(x.texture()));
                addLayer(new RenderLayer<>(this) { @Override public void render(PoseStack p, MultiBufferSource b, int l, LivingEntity e, float a1, float s, float t, float g, float y, float z) { Vie v = vie(e); if (e.isInvisible() || v == null || v.lit(x.si()) == 0) return; getParentModel().renderToBuffer(p, b.getBuffer(r), x.lueur() ? 15728640 : l, x.lueur() ? OverlayTexture.NO_OVERLAY : getOverlayCoords(e, 0), -1); } }); }
        }
        private static ResourceLocation image(ResourceLocation k) { return k.getPath().endsWith(".png") ? k : k.withPath("textures/" + k.getPath() + ".png"); }
        @Override public ResourceLocation getTextureLocation(LivingEntity e) { Vie v = vie(e); return image(v == null || a.peaux.size() < 2 ? a.texture : a.peaux.get((int) Math.clamp(v.lit(a.peau), 0, a.peaux.size() - 1))); }
        @Override protected float getShadowRadius(LivingEntity e) { return super.getShadowRadius(e) * (e.isBaby() ? .5f : 1); } @Override protected boolean shouldShowName(LivingEntity e) { return super.shouldShowName(e) && (e.shouldShowName() || e.hasCustomName() && e == entityRenderDispatcher.crosshairPickEntity); }
        @Override protected void scale(LivingEntity e, PoseStack p, float t) { Vie v = vie(e); float k = v == null ? 1 : (float) Math.clamp(v.lit(a.echelle), .01, 20); if (k != 1) p.scale(k, k, k); }
        /** Le corps penche dans les virages et suit sa pente, autour du garrot : là où se tient le cavalier. */
        @Override protected void setupRotations(LivingEntity e, PoseStack p, float age, float lacet, float t, float echelle) {
            super.setupRotations(e, p, age, lacet, t, echelle); Vie v = vie(e); if (v == null) return; double[] g = Corps.garder(v); float r, x, h; try { Corps.instant(e, v, t); r = (float) v.lit(a.roulis); x = (float) v.lit(a.tangage); h = (float) (v.lit(a.garrot) * e.getBbHeight() / Math.max(.01, e.getScale())); } finally { Corps.rendre(v, g); }
            if (Math.abs(r) + Math.abs(x) < .05f) return; p.translate(0, h, 0); p.mulPose(Axis.ZP.rotationDegrees(-r)); p.mulPose(Axis.XP.rotationDegrees(-x)); p.translate(0, -h, 0);
        }
    }
    private Betes() {}
}
