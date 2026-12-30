package nexus.client;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.*;
import net.minecraft.server.packs.resources.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import nexus.*;
import org.joml.*;
import org.lwjgl.opengl.*;

/**
 * Le shader d'un univers (Glsl) sur ce qui vient de lui, et rien d'autre.
 * Un monde entier : quand il est fini de dessiner, on recopie l'image et on repasse dessus, dans le pochoir de sa porte (Pochoir). Un objet ou un mob : ses formes sont redessinées par-dessus lui,
 * aux mêmes profondeurs, comme le reflet d'un objet enchanté. Sodium et les autres dessinent comme ils veulent : on ne touche qu'à l'image finie.
 * Ce qui protège la carte : le texte relu (Glsl), quelques passes par image au plus, un chronomètre qui coupe un shader trop lent, et un témoin sur le disque : si le jeu meurt au premier essai, il ne le retente pas.
 */
final class Shaders {
    private static final org.slf4j.Logger JOURNAL = com.mojang.logging.LogUtils.getLogger();
    private static final int PASSES = 4, GARDES = 64; /** ms de carte graphique par passe, en moyenne. */ private static final double LENT = Double.parseDouble(System.getProperty("nexus.shader.ms", "6"));
    private static final String SOMMET = "#version 150\nin vec3 Position;\nuniform mat4 ModelViewMat;\nuniform mat4 ProjMat;\nvoid main() { gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0); }\n";
    private static final String AVANT = "#version 150\nuniform sampler2D nexus_image;\nuniform sampler2D nexus_fond;\nuniform mat4 nexus_inverse;\nuniform vec3 nexus_oeil;\nuniform vec2 nexus_taille;\nuniform float nexus_temps;\nuniform float nexus_part;\nout vec4 nexus_sort;\n#line 1\n";
    private static final String APRES = "\nvoid main() {\n vec2 nexus_u = gl_FragCoord.xy / nexus_taille; vec3 nexus_c = texture(nexus_image, nexus_u).rgb; float nexus_z = texture(nexus_fond, nexus_u).r;\n vec4 nexus_p = nexus_inverse * vec4(vec3(nexus_u, nexus_z) * 2.0 - 1.0, 1.0); vec3 nexus_v = nexus_p.xyz / nexus_p.w; float nexus_l = length(nexus_v); vec3 nexus_d = nexus_v / max(nexus_l, 0.0001);\n if (nexus_z >= 1.0) nexus_l = 10000.0;\n vec3 nexus_r = rendu(nexus_c, nexus_v + nexus_oeil, nexus_d, nexus_l, nexus_temps);\n for (int i = 0; i < 3; i++) if (!(nexus_r[i] >= 0.0)) nexus_r[i] = 0.0; else if (nexus_r[i] > 1.0) nexus_r[i] = 1.0;\n nexus_sort = vec4(mix(nexus_c, nexus_r, nexus_part), 1.0);\n}\n";

    private static final class Prog { final String cle; ShaderInstance s; RenderType type; int images, mesures; double moyenne; int[] chrono; boolean attend, coupe; Prog(String c) { cle = c; } }
    private static final Map<String, Prog> PROGS = new LinkedHashMap<>(16, .75f, true); private static RenderTarget copie; private static int passes; private static boolean dessine, frais;

    // --- compiler ----------------------------------------------------------------------------------------------------------
    static void preparer(String glsl) { if (Rendu.reglage() == Rendu.Reglage.TOUT && RenderSystem.isOnRenderThread()) prog(glsl); }
    private static Prog prog(String glsl) {
        Prog p = PROGS.get(glsl); if (p != null) return p; String cle = Univers.empreinte(glsl.getBytes(StandardCharsets.UTF_8)).substring(0, 24); p = new Prog(cle); PROGS.put(glsl, p);
        if (PROGS.size() > GARDES) { var i = PROGS.values().iterator(); fermer(i.next()); i.remove(); }
        // jamais compilé ce qui n'a pas été relu ici, d'où que ça vienne
        Glsl.Lu l = Glsl.lire(glsl); if (l.non() != null) { JOURNAL.warn("Shader refusé : {}", l.non()); return p; } if (Temoin.bloque(cle)) { JOURNAL.warn("Shader {} : le jeu s'est arrêté en l'essayant, il reste coupé", cle); return p; }
        Temoin.debut(cle); long t = System.nanoTime();
        try {
            String nom = "nexus:u_" + cle, json = "{\"vertex\":\"" + nom + "\",\"fragment\":\"" + nom + "\",\"samplers\":[{\"name\":\"nexus_image\"},{\"name\":\"nexus_fond\"}],\"uniforms\":[" + mat("ModelViewMat") + "," + mat("ProjMat") + "," + mat("nexus_inverse") + "," + reel("nexus_oeil", 3) + "," + reel("nexus_taille", 2) + "," + reel("nexus_temps", 1) + "," + reel("nexus_part", 1) + "]}"; var paquet = Minecraft.getInstance().getVanillaPackResources();
            ResourceProvider f = x -> { String b = x.getPath().endsWith(".json") ? json : x.getPath().endsWith(".vsh") ? SOMMET : AVANT + l.texte() + APRES; return Optional.of(new Resource(paquet, () -> new ByteArrayInputStream(b.getBytes(StandardCharsets.UTF_8)))); };
            ShaderInstance s = new ShaderInstance(f, net.minecraft.resources.ResourceLocation.parse(nom), DefaultVertexFormat.POSITION); if (GL20.glGetProgrami(s.getId(), GL20.GL_LINK_STATUS) == 0) { s.close(); throw new IOException("ne s'assemble pas"); }
            p.s = s; p.type = RenderType.create("nexus_" + cle, DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS, 1536, false, false, RenderType.CompositeState.builder().setShaderState(new RenderStateShard.ShaderStateShard(() -> s)).setDepthTestState(RenderStateShard.EQUAL_DEPTH_TEST).setCullState(RenderStateShard.NO_CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));
            Temoin.fin(cle, false); JOURNAL.info("Shader {} prêt : {} opérations par point, compilé en {} ms", cle, l.cout(), (System.nanoTime() - t) / 1_000_000);
        } catch (IOException | RuntimeException e) { JOURNAL.warn("Shader {} : ne compile pas, rendu simple. {}", cle, e.getMessage()); Temoin.fin(cle, false); }
        return p;
    }
    private static String mat(String n) { return "{\"name\":\"" + n + "\",\"type\":\"matrix4x4\",\"count\":16,\"values\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]}"; }
    private static String reel(String n, int k) { return "{\"name\":\"" + n + "\",\"type\":\"float\",\"count\":" + k + ",\"values\":[" + "0,".repeat(k - 1) + "0]}"; }
    private static void fermer(Prog p) { if (p.s != null) p.s.close(); if (p.chrono != null) GL15.glDeleteQueries(p.chrono); p.s = null; }
    /** Il a rallumé les shaders lui-même : ceux qu'on avait coupés ont une nouvelle chance. */
    static void pardonner() { PROGS.values().forEach(Shaders::fermer); PROGS.clear(); Temoin.oublier(); }
    static boolean marche(String glsl) { if (!permis()) return false; Prog p = prog(glsl); return p.s != null && !p.coupe; }
    /** Un shaderpack (Iris) dessine autrement : on lui laisse toute la place. */
    private static boolean permis() { return Rendu.reglage() == Rendu.Reglage.TOUT && Pochoir.possible() && !Iris.actif(); }
    /** Un shaderpack d'Iris est allumé. */
    static boolean paquet() { return Iris.actif(); }
    private static final class Iris {
        private static final java.lang.invoke.MethodHandle OUI; static { java.lang.invoke.MethodHandle h = null; if (net.neoforged.fml.ModList.get().isLoaded("iris")) try { Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi"); var l = java.lang.invoke.MethodHandles.publicLookup(); Object a = l.findStatic(c, "getInstance", java.lang.invoke.MethodType.methodType(c)).invoke(); h = l.findVirtual(c, "isShaderPackInUse", java.lang.invoke.MethodType.methodType(boolean.class)).bindTo(a); } catch (Throwable t) { JOURNAL.warn("Iris a changé", t); } OUI = h; }
        static boolean actif() { try { return OUI != null && (boolean) OUI.invokeExact(); } catch (Throwable t) { return false; } }
    }

    // --- un monde entier ---------------------------------------------------------------------------------------------------
    static void brancher(IEventBus jeu) {
        jeu.addListener((RenderFrameEvent.Pre e) -> { passes = 0; dessine = false; Pochoir.image(); OBJETS.clear(); });
        jeu.addListener((RenderLevelStageEvent e) -> { if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) { dessine = true; } else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) objets(e); else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) monde(e); });
    }
    private static void monde(RenderLevelStageEvent e) {
        int n = Pochoir.couche(); List<Object> portes = Pochoir.finir(n); dessine = n > 0; Rendu.Vu v = Rendu.courant();
        // il vient de changer d'univers : le shader d'avant s'efface pendant que celui d'ici arrive
        float r = n == 0 ? Fondu.reste() : 0; Rendu.Vu a = r > 0 ? Fondu.ancien() : null; String g = v == null ? null : v.glsl; if (a != null && a.glsl != null && a.glsl.equals(g)) r = 0; else if (a != null && a.glsl != null) passe(e, a, n, portes, r);
        if (g != null) passe(e, v, n, portes, 1 - r); if (n == 0) { Frissons.dessiner(e); Regard.dessiner(e); }
    }
    private static void passe(RenderLevelStageEvent e, Rendu.Vu v, int n, List<Object> portes, float part) {
        if (n > 0 && passes >= PASSES - 1 || !permis()) return; Prog p = prog(v.glsl); if (p.s == null || p.coupe) return; passes++;
        Matrix4f vue = e.getModelViewMatrix(), proj = e.getProjectionMatrix(); boolean coupe = GL11.glIsEnabled(GL30.GL_CLIP_DISTANCE0); if (coupe) GL11.glDisable(GL30.GL_CLIP_DISTANCE0);
        Pochoir.percer(n, portes, vue, proj); chrono(p, true); copier(); regler(p, e, v); p.s.safeGetUniform("nexus_part").set(part);
        Matrix4f avant = RenderSystem.getProjectionMatrix(); VertexSorting tri = RenderSystem.getVertexSorting(); RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z); var pile = RenderSystem.getModelViewStack(); pile.pushMatrix(); pile.identity(); RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest(); RenderSystem.depthMask(false); RenderSystem.disableBlend(); RenderSystem.disableCull(); RenderSystem.colorMask(true, true, true, false); RenderSystem.setShader(() -> p.s);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION); b.addVertex(-1, -1, 0); b.addVertex(3, -1, 0); b.addVertex(-1, 3, 0); BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.colorMask(true, true, true, true); RenderSystem.enableCull(); RenderSystem.depthMask(true); RenderSystem.enableDepthTest(); pile.popMatrix(); RenderSystem.applyModelViewMatrix(); RenderSystem.setProjectionMatrix(avant, tri);
        chrono(p, false); Pochoir.reboucher(n, portes); if (coupe) GL11.glEnable(GL30.GL_CLIP_DISTANCE0); vu(p);
    }
    /** L'image et sa profondeur, telles qu'elles sont : une carte ne sait pas lire là où elle écrit. */
    private static void copier() {
        RenderTarget m = Minecraft.getInstance().getMainRenderTarget(); if (copie != null && (copie.width != m.width || copie.height != m.height || copie.isStencilEnabled() != m.isStencilEnabled())) { copie.destroyBuffers(); copie = null; }
        if (copie == null) { copie = new TextureTarget(m.width, m.height, true, Minecraft.ON_OSX); if (m.isStencilEnabled()) copie.enableStencil(); }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, m.frameBufferId); GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copie.frameBufferId); GlStateManager._glBlitFrameBuffer(0, 0, m.width, m.height, 0, 0, m.width, m.height, GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST); m.bindWrite(false);
    }
    private static void regler(Prog p, RenderLevelStageEvent e, Rendu.Vu ici) {
        Minecraft mc = Minecraft.getInstance(); var c = e.getCamera().getPosition(); int x = ici == null ? 0 : ici.ex, y = ici == null ? 0 : ici.ey, z = ici == null ? 0 : ici.ez;
        p.s.setSampler("nexus_image", copie.getColorTextureId()); p.s.setSampler("nexus_fond", copie.getDepthTextureId()); p.s.safeGetUniform("nexus_inverse").set(new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert());
        // loin du centre du monde un nombre à virgule perd ses décimales : la position recommence tous les 1024 blocs
        p.s.safeGetUniform("nexus_oeil").set((float) net.minecraft.util.Mth.positiveModulo(c.x + x, 1024), (float) net.minecraft.util.Mth.positiveModulo(c.y + y, 1024), (float) net.minecraft.util.Mth.positiveModulo(c.z + z, 1024));
        p.s.safeGetUniform("nexus_taille").set((float) copie.width, (float) copie.height); p.s.safeGetUniform("nexus_temps").set((mc.level.getGameTime() % 72_000 + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20f);
    }
    /** Il tourne depuis une seconde ou deux sans faire tomber le jeu : on peut s'y fier. */
    private static void vu(Prog p) { if (++p.images == 1) Temoin.debut(p.cle); else if (p.images == 60) Temoin.fin(p.cle, true); }
    /** Le temps de la carte graphique, lu quand elle a fini, sans l'attendre. */
    private static void chrono(Prog p, boolean debut) {
        if (p.chrono == null) { p.chrono = new int[2]; GL15.glGenQueries(p.chrono); }
        if (p.attend) { if (!debut || GL15.glGetQueryObjecti(p.chrono[1], GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return; double ms = (GL33.glGetQueryObjecti64(p.chrono[1], GL15.GL_QUERY_RESULT) - GL33.glGetQueryObjecti64(p.chrono[0], GL15.GL_QUERY_RESULT)) / 1e6; p.attend = false; if (ms < 0 || ms > 5000) return; p.moyenne += (ms - p.moyenne) / java.lang.Math.min(++p.mesures, 30);
            if (p.mesures % 600 == 60) JOURNAL.info("Shader {} : {} ms de carte graphique par passe", p.cle, String.format(Locale.ROOT, "%.2f", p.moyenne)); if (p.mesures >= 30 && p.moyenne > LENT) { p.coupe = true; JOURNAL.warn("Shader {} coupé : {} ms par passe, {} au plus", p.cle, p.moyenne, LENT); Rendu.dire("Le rendu de cet univers est trop lourd pour ta carte : version simple"); return; } }
        if (debut) { GL33.glQueryCounter(p.chrono[0], GL33.GL_TIMESTAMP); frais = true; } else if (frais) { GL33.glQueryCounter(p.chrono[1], GL33.GL_TIMESTAMP); p.attend = true; frais = false; }
    }

    /** Le même chronomètre, pour une passe du mod lui-même : la moyenne en ms, une fois sûre. */
    static final class Chrono {
        private int[] q; private boolean attend, compte; private int n; private double moyenne;
        void debut() { if (q == null) { q = new int[2]; GL15.glGenQueries(q); } if (attend && GL15.glGetQueryObjecti(q[1], GL15.GL_QUERY_RESULT_AVAILABLE) != 0) { double ms = (GL33.glGetQueryObjecti64(q[1], GL15.GL_QUERY_RESULT) - GL33.glGetQueryObjecti64(q[0], GL15.GL_QUERY_RESULT)) / 1e6; attend = false; if (ms >= 0 && ms < 5000) moyenne += (ms - moyenne) / java.lang.Math.min(++n, 30); } compte = !attend; if (compte) GL33.glQueryCounter(q[0], GL33.GL_TIMESTAMP); }
        double fin() { if (compte) { GL33.glQueryCounter(q[1], GL33.GL_TIMESTAMP); attend = true; } return n >= 30 ? moyenne : 0; } void zero() { n = 0; moyenne = 0; }
    }

    // --- un objet, un mob ----------------------------------------------------------------------------------------------------
    private static final Map<Prog, MultiBufferSource.BufferSource> TAMPONS = new HashMap<>(); private static final Set<Prog> OBJETS = new LinkedHashSet<>();
    /** Ce qu'on dessine passera aussi dans son shader. Hors du monde (inventaire, main), ou s'il ne peut pas : rien ne change. */
    static MultiBufferSource avec(MultiBufferSource b, String piece) {
        if (!dessine || piece.isEmpty() || Minecraft.useShaderTransparency()) return b; String g = Boites.shader(piece); if (g == null || !permis()) return b; Prog p = prog(g); if (p.s == null || p.coupe || !OBJETS.contains(p) && OBJETS.size() >= 8) return b; OBJETS.add(p);
        var t = TAMPONS.computeIfAbsent(p, k -> MultiBufferSource.immediate(new ByteBufferBuilder(1536))); return x -> x.mode() != VertexFormat.Mode.QUADS || b instanceof OutlineBufferSource ? b.getBuffer(x) : VertexMultiConsumer.create(t.getBuffer(p.type), b.getBuffer(x));
    }
    /** mixin/ObjetMixin : un objet posé, jeté, porté ou exposé. */
    public static MultiBufferSource objet(net.minecraft.world.item.ItemStack s, net.minecraft.world.item.ItemDisplayContext c, MultiBufferSource b) { return !dessine || c == net.minecraft.world.item.ItemDisplayContext.GUI || c.firstPerson() ? b : avec(b, s.getOrDefault(Registre.ID_PIECE.get(), "")); }
    private static void objets(RenderLevelStageEvent e) {
        if (OBJETS.isEmpty()) return; var b = Minecraft.getInstance().renderBuffers().bufferSource(); /* tout ce qui attend : Iris garde les mobs et les objets pour plus tard, ils recouvriraient le shader */ b.endBatch(); copier(); Rendu.Vu ici = Rendu.courant();
        for (Prog p : OBJETS) { regler(p, e, ici); p.s.safeGetUniform("nexus_part").set(1f); chrono(p, true); TAMPONS.get(p).endBatch(); chrono(p, false); vu(p); } OBJETS.clear(); TAMPONS.keySet().removeIf(p -> p.s == null);
    }

    /** Ce qui reste si le jeu meurt pendant le premier essai d'un shader : au lancement suivant, celui-là est coupé. */
    private static final class Temoin {
        private static final Path DOSSIER = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("nexus/shaders"); private static final Set<String> BLOQUES = new HashSet<>(), BONS = new HashSet<>(), ESSAIS = new LinkedHashSet<>();
        static { lire("bons", BONS); lire("bloques", BLOQUES); Set<String> morts = new HashSet<>(); lire("essai", morts); if (!morts.isEmpty()) { BLOQUES.addAll(morts); ecrire("bloques", BLOQUES); ecrire("essai", Set.of()); } }
        private static void lire(String n, Set<String> s) { try { if (Files.exists(DOSSIER.resolve(n))) s.addAll(Files.readAllLines(DOSSIER.resolve(n))); } catch (IOException e) { JOURNAL.warn("{}", n, e); } }
        private static void ecrire(String n, Set<String> s) { try { if (s.isEmpty()) { Files.deleteIfExists(DOSSIER.resolve(n)); return; } Files.createDirectories(DOSSIER); Files.write(DOSSIER.resolve(n), s); } catch (IOException e) { JOURNAL.warn("{}", n, e); } }
        static boolean bloque(String c) { return BLOQUES.contains(c); }
        static void debut(String c) { if (!BONS.contains(c) && ESSAIS.add(c)) ecrire("essai", ESSAIS); }
        static void fin(String c, boolean bon) { if (ESSAIS.remove(c)) ecrire("essai", ESSAIS); if (bon && BONS.add(c)) { if (BONS.size() > 2000) BONS.clear(); ecrire("bons", BONS); } }
        /** Le jeu se ferme normalement : rien n'est mort. */
        static void fermer() { ESSAIS.clear(); ecrire("essai", ESSAIS); }
        static void oublier() { BLOQUES.clear(); ecrire("bloques", BLOQUES); }
    }
    static void quitter() { Temoin.fermer(); }
    private Shaders() {}
}
