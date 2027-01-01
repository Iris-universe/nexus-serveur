package nexus;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;

/**
 * Une porte et son double sont le même cadre, posé à deux endroits : même orientation, et chaque point de l'une répond au même point de l'autre.
 * Rien ne tourne donc au passage, et on ne voit jamais le double à travers la porte : il est exactement dedans.
 * « tablette » : elle se referme. « simple » : le portail électrique (Portail), un rectangle à la taille de son cadre ; la porte et son double suivent ce cadre.
 */
public class Porte extends Entity {
    private static final EntityDataAccessor<String> SORTE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING), NOM = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING);
    /** Elle mène à un univers qui n'est pas un Minecraft : où le jeu du joueur s'y relie (Scenes). */ private static final EntityDataAccessor<String> SCENE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> OUVERTE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN), VOIT = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> LARGEUR = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.INT), HAUTEUR = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.INT);
    /** Heure du monde où elle se fermera faute de courant ; 0 : on n'en voit pas la fin. */ private static final EntityDataAccessor<Long> FIN = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.LONG);
    /** Une faille (Failles) : son contour (scene/Contour) ; où elle en est, 0 la fissure, 1 ouverte, 2 elle se referme ; à qui elle est ; quand elle s'est ouverte. */ private static final EntityDataAccessor<String> FORME = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING), A = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> ETAT = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.INT); /** Pas encore ouverte : sa charge sur 100, plus COUPE et DEHORS ; -1 : une porte comme les autres. */ private static final EntityDataAccessor<Integer> AVANCE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.INT); private static final EntityDataAccessor<Long> NEE = SynchedEntityData.defineId(Porte.class, EntityDataSerializers.LONG);
    private Miroir miroir;
    private final Set<UUID> prets = new HashSet<>();
    private List<Entity> fenetres = List.of();
    /** Durée d'une porte de tablette : 60 s. */
    static final int DUREE = 1200;
    private Adresse vers;
    /** Une porte de tablette se ferme à cette heure (ms), même si personne n'est là pour la voir. 0 = elle reste. */
    private long fin;
    /** Le même numéro que son double : fermer l'une ferme l'autre. */
    private UUID paire;
    /** Paires fermées à la main : numéro → qui l'a dit (« » = ici) et jusqu'à quand s'en souvenir. Le double, chargé ou non, se retire à son premier tour. */
    private record Fermee(String de, long fin) {}
    private static final Map<UUID, Fermee> FERMEES = new java.util.concurrent.ConcurrentHashMap<>();
    static void oublier() { FERMEES.clear(); BAUX.clear(); FINS.clear(); PROCHE.clear(); }
    /** `de` : l'univers qui le demande ; il ne ferme que les portes qui mènent chez lui. */
    static void fermerPaire(UUID p, String de) { long t = System.currentTimeMillis(); FERMEES.values().removeIf(x -> x.fin < t); if (FERMEES.size() < 4096) FERMEES.putIfAbsent(p, new Fermee(de, t + DUREE * 50L + 10_000)); }
    /** Le cadre qui la tient (avant la 0.31 : son pupitre), et s'il est de ce côté-ci. null = porte de tablette, ou posée par une commande. */
    private BlockPos pupitre; private boolean origine, libre;
    /** Portails d'une autre machine : jusqu'à quand leur double tient sans nouvelles. */
    private static final Map<UUID, Long> BAUX = new java.util.concurrent.ConcurrentHashMap<>();
    /** Les mêmes : quand ils finiront faute de courant (ms). */
    private static final Map<UUID, Long> FINS = new java.util.concurrent.ConcurrentHashMap<>();
    /** Le voisin redit combien de ticks il tiendra ; 0 : longtemps. */
    static void annoncer(UUID paire, long ticks) { if (ticks > 0) FINS.put(paire, System.currentTimeMillis() + ticks * 50); else FINS.remove(paire); FINS.keySet().removeIf(u -> !BAUX.containsKey(u)); }
    /** Un portail dans son cadre : un rectangle, à sa taille. Sinon, l'ovale d'une tablette. */
    public boolean grande() { return entityData.get(LARGEUR) > 0; }
    public int largeur() { return entityData.get(LARGEUR); } public int hauteur() { return entityData.get(HAUTEUR); }
    /** Ce qu'il lui reste, en ticks ; -1 : on n'en voit pas la fin. */
    public long reste() { long f = entityData.get(FIN); return f == 0 ? -1 : Math.max(0, f - level().getGameTime()); }
    /** Le courant va manquer : elle vacille. */
    public boolean faible() { long r = reste(); return r >= 0 && r < Portail.VACILLE; }
    /** La taille de l'autre bout, quand il est sur cette machine. */
    private int autreL, autreH; void autre(int w, int h) { autreL = w; autreH = h; }
    /** Une faille en trou de ver (scene/Trou) : une sphère, où l'on entre de tous les côtés. */ public boolean ver() { return nexus.scene.Trou.est(forme()); } public float rayon() { return nexus.scene.Trou.rayon(forme()); }
    public double milieu() { return ver() ? nexus.scene.Trou.MILIEU : grande() ? hauteur() / 2.0 : Fenetre.MILIEU; }
    /** Le plus grand passage qui tient là, dans cette taille : un double se fait plus petit entre deux murs. */
    static int[] place(ServerLevel l, Vec3 v, boolean large, int w, int h) {
        int[] m = {1, Cadre.HAUT}; for (int a = 1; a <= w; a++) for (int b = Cadre.HAUT; b <= h; b++) { double x = large ? a / 2.0 : .45, z = large ? .45 : a / 2.0; if (!l.noBlockCollision(null, new AABB(v.x - x + .02, v.y + .05, v.z - z + .02, v.x + x - .02, v.y + b - .02, v.z + z - .02))) break; if (a * b > m[0] * m[1]) m = new int[]{a, b}; } return m;
    }
    static Porte portail(ServerLevel l, Vec3 ou, float yaw, Adresse vers, UUID paire, BlockPos pupitre, boolean origine, long bail, int w, int h) { return portail(l, ou, yaw, vers, paire, pupitre, origine, bail, w, h, false); }
    /** pas : elle se prépare d'abord (Portail). */
    static Porte portail(ServerLevel l, Vec3 ou, float yaw, Adresse vers, UUID paire, BlockPos pupitre, boolean origine, long bail, int w, int h, boolean pas) {
        if (bail > 0) { long t = System.currentTimeMillis(); BAUX.values().removeIf(x -> x < t); if (BAUX.size() > 1024 || BAUX.put(paire, t + Math.min(bail, Portail.BAIL)) != null) return null; }
        if (l == null || refus(l, Acces.SIMPLE, vers) != null) { BAUX.remove(paire); return null; }
        Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.paire = paire; p.pupitre = pupitre; p.origine = origine; if (pas) { p.setUUID(paire); p.preparer(0, false); }
        p.entityData.set(NOM, Voisins.nom(vers)); p.entityData.set(LARGEUR, Math.clamp(w, 1, Cadre.MAX)); p.entityData.set(HAUTEUR, Math.clamp(h, Cadre.HAUT, Cadre.MAX)); p.moveTo(ou.x, ou.y, ou.z, yaw, 0); return l.addFreshEntity(p) ? p : null;
    }
    private boolean finie(ServerLevel l) {
        if (origine) return !Portail.tient(l, paire); if (vers.ici()) return !Portail.tient(l.getServer().getLevel(vers.cle()), paire);
        return BAUX.getOrDefault(paire, 0L) < System.currentTimeMillis() && tickCount > 400;   // après un redémarrage, le voisin a le temps de redire qu'il tient
    }
    private long finir(ServerLevel l) {
        if (origine) return Portail.fin(l, paire); if (vers.ici()) return Portail.fin(l.getServer().getLevel(vers.cle()), paire);
        Long f = FINS.get(paire); if (f == null) return 0; long g = l.getGameTime() + Math.max(0, f - System.currentTimeMillis()) / 50, avant = entityData.get(FIN); return Math.abs(g - avant) < 20 ? avant : g;
    }
    /** Large et mince, dans le plan du cadre. */
    @Override protected AABB makeBoundingBox() { if (!grande()) return super.makeBoundingBox(); boolean x = Math.abs(Mth.wrapDegrees(getYRot())) < 45 || Math.abs(Mth.wrapDegrees(getYRot())) > 135; double r = largeur() / 2.0, e = .4; return new AABB(getX() - (x ? r : e), getY(), getZ() - (x ? e : r), getX() + (x ? r : e), getY() + hauteur(), getZ() + (x ? e : r)); }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> k) { super.onSyncedDataUpdated(k); if (LARGEUR.equals(k) || HAUTEUR.equals(k)) setBoundingBox(makeBoundingBox()); }
    @Override public AABB getBoundingBoxForCulling() { return grande() ? getBoundingBox().inflate(.6) : super.getBoundingBoxForCulling(); }
    /** Dessin : grandit à l'ouverture. */
    public float taille, tailleAvant;

    public Porte(EntityType<? extends Porte> t, Level l) { super(t, l); noPhysics = true; setNoGravity(true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SORTE, Acces.SIMPLE); b.define(NOM, ""); b.define(OUVERTE, true); b.define(VOIT, false); b.define(LARGEUR, 0); b.define(HAUTEUR, 0); b.define(FIN, 0L); b.define(SCENE, ""); b.define(FORME, ""); b.define(A, ""); b.define(ETAT, 1); b.define(NEE, 0L); b.define(AVANCE, -1); }
    public String scene() { return entityData.get(SCENE); }
    /** Le jeu a cette scène sous la main et la dessine dans le cadre (client/Ailleurs). */ public boolean montre;
    public String sorte() { return entityData.get(SORTE); }
    public String destination() { return entityData.get(NOM); }
    public boolean ouverte() { return entityData.get(OUVERTE) && !prepare() && (etat() == 1 || !faille()); }
    // --- elle se prépare avant de s'ouvrir (Preparation) : là, mais fermée ; tout ce qu'une porte ouverte va chercher l'est déjà ---
    private static final int COUPE = 128, DEHORS = 256;
    /** Le terrain d'en face attend au plus LONG ; un joueur, PATIENCE. Une porte de tablette grandit pendant GRANDIT, et n'attend jamais plus que TABLETTE. */ private static final int LONG = 200, PATIENCE = 100, GRANDIT = 14, TABLETTE = 60;
    /** Pour mesurer ce que ça apporte : comme avant, elle s'ouvre d'abord. */ static boolean avant() { return ESSAI && java.nio.file.Files.exists(java.nio.file.Path.of("sans-preparer")); } private static final boolean ESSAI = System.getProperty("nexus.essai.voyage") != null;
    public boolean prepare() { return entityData.get(AVANCE) >= 0; }
    /** De 0 à 1 : son cadre se charge. */ public float charge() { return prepare() ? (entityData.get(AVANCE) & 127) / 100f : 1; }
    /** Son cadre n'a plus de courant : elle vacille. */ public boolean coupee() { return prepare() && (entityData.get(AVANCE) & COUPE) != 0; }
    /** Le jeu du joueur devra se relier à un autre serveur pour y aller. */ public boolean dehors() { return prepare() && (entityData.get(AVANCE) & DEHORS) != 0; }
    void preparer(float f, boolean coupe) { boolean d = vers != null && !vers.ici() && Voisins.voisin(vers.univers()) instanceof Voisins.Voisin v && !v.scene && !v.entree.isEmpty(); entityData.set(AVANCE, Math.clamp((int) (f * 100), 0, 100) + (coupe ? COUPE : 0) + (d ? DEHORS : 0)); }
    /** Prête, ou assez attendue. */ void ouvrirEnfin() { entityData.set(AVANCE, -1); entityData.set(NEE, level().getGameTime()); if (pupitre == null) Toile.changer(); /* fermée jusqu'ici, elle ne reliait rien */ Preparation.oublier(this); }
    private List<ServerPlayer> proches(ServerLevel l) { return l.getPlayers(j -> j.isAlive() && !j.isSpectator() && j.distanceToSqr(this) < Fenetre.PRES * Fenetre.PRES); }
    /** L'autre côté est là, et chacun de ceux qui sont près a tout reçu. `patience` : depuis combien de ticks on n'attend plus que ça ; un jeu lent ne retient pas les autres, sa vue se complétera. */
    boolean prete(ServerLevel l, long patience) {
        if (patience > LONG) return true; List<ServerPlayer> q = proches(l); boolean scene = Scenes.est(vers);
        if (vers.ici()) { ServerLevel w = l.getServer().getLevel(vers.cle()); if (w == null || !Miroir.pret(w, new net.minecraft.world.level.ChunkPos(BlockPos.containing(vers.x(), 0, vers.z())), 2)) return false; }
        if (q.isEmpty()) return true; if (!scene && Fenetre.POSSIBLE && fenetres.isEmpty()) return false; if (tickCount < 20 && (scene || !vers.ici())) return false; /* ce qu'il en disait avant, son jeu vient de le redire */
        if (patience > PATIENCE) return true; for (ServerPlayer j : q) if (Preparation.avance(j, this) < 1) return false; return true;
    }
    /** Une porte de tablette : elle grandit, et ce temps sert. */
    private void grandir(ServerLevel l) { preparer(Math.min(1, tickCount / (float) GRANDIT), false); if (proches(l).isEmpty() || tickCount >= GRANDIT && prete(l, tickCount - GRANDIT) || tickCount >= TABLETTE) ouvrirEnfin(); }
    /** On voit l'autre monde dans le cadre (Fenetre). */
    public boolean voit() { return entityData.get(VOIT) || montre; }
    /** Seulement la fenêtre d'un autre Minecraft. */ public boolean fenetre() { return entityData.get(VOIT); }
    public Adresse vers() { return vers; }
    // --- une faille (Failles) ---
    public String forme() { return entityData.get(FORME); } public boolean faille() { return !forme().isEmpty(); } public int etat() { return entityData.get(ETAT); } public String a() { return entityData.get(A); }
    /** Depuis combien de ticks elle est ouverte. */ public long age() { return level().getGameTime() - entityData.get(NEE); }
    /** Chez le joueur : son image prend ce contour. */ public Porte forme(String f) { entityData.set(FORME, f); return this; }
    private boolean accusee; private int attente, fermeture; /** Le jeu de celui qui l'ouvre a déjà ce qu'il y a derrière. */ void accuser() { accusee = true; }
    /** L'accès est déjà vérifié. etat 0 : elle attend d'être prête pour s'ouvrir, et pose son double à ce moment-là. */
    static Porte faille(ServerLevel l, Vec3 ou, float yaw, Adresse vers, String forme, UUID paire, UUID a, int etat, long ms) {
        Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.libre = true; p.paire = paire; p.fin = System.currentTimeMillis() + ms; p.moveTo(ou.x, ou.y, ou.z, yaw, 0); p.entityData.set(SORTE, Acces.TABLETTE); p.entityData.set(NOM, Voisins.nom(vers)); p.entityData.set(FORME, forme); p.entityData.set(A, a == null ? "" : a.toString()); p.entityData.set(ETAT, etat); p.entityData.set(NEE, l.getGameTime()); String s = Scenes.entree(vers); if (!s.isEmpty()) p.entityData.set(SCENE, s); return l.addFreshEntity(p) ? p : null;
    }
    /** La fissure est là ; elle ne s'écarte que quand on peut passer sans rien attendre. */
    private void preparer(ServerLevel l) {
        ServerPlayer j = a().isEmpty() ? null : l.getServer().getPlayerList().getPlayer(UUID.fromString(a())); if (j == null) { eteindre(); return; } boolean pret;
        if (Scenes.est(vers)) { if (scene().isEmpty()) entityData.set(SCENE, Scenes.entree(vers)); if (tickCount % 10 == 1) Preparation.viser(l, position(), 48, vers); pret = accusee = Preparation.avance(j, vers) >= 1; if (tickCount < 10) return; /* ce qu'il en disait avant, son jeu vient de le redire */ }
        else if (!Fenetre.POSSIBLE) { pret = accusee = !vers.ici() || Miroir.pret(l.getServer().getLevel(vers.cle()), new net.minecraft.world.level.ChunkPos(BlockPos.containing(vers.x(), 0, vers.z())), 2); } else pret = !fenetres.isEmpty();
        if (pret && (accusee || ++attente > 60)) { entityData.set(ETAT, 1); entityData.set(NEE, l.getGameTime()); fin = System.currentTimeMillis() + Failles.DUREE; Adresse retour = Adresse.ici(l, position());
            if (!vers.ici()) { if (!Scenes.est(vers)) Voisins.fendre(vers, retour, paire, fin, getYRot(), forme()); } else { ServerLevel w = l.getServer().getLevel(vers.cle()); faille(w, arrivee(w, vers), getYRot(), retour, forme(), paire, j.getUUID(), 1, Failles.DUREE); } }
        else if (tickCount > Failles.PATIENCE) { Failles.dire(j, "L'autre côté ne répond pas"); eteindre(); }
    }
    // --- le bout d'un couloir (Couloirs) ---
    private String couloir = ""; private boolean fond; String couloir() { return couloir; } /** La sortie, pas l'entrée. */ boolean fond() { return fond; }
    /** null si elle est posée, sinon pourquoi non. */
    static String couloir(ServerLevel l, Couloirs.Bout b, String univers, String nom, boolean fond) {
        Adresse a = new Adresse(univers, "scene:" + b.scene(), 0, 0, 0, ""); String non = refus(l, Acces.COULOIR, a); if (non != null) return non; Porte p = new Porte(Registre.PORTE.get(), l); p.vers = a; p.libre = true; p.couloir = nom; p.fond = fond; p.entityData.set(SORTE, Acces.COULOIR); p.entityData.set(NOM, Voisins.nom(a)); p.entityData.set(OUVERTE, Couloirs.entrable(l.getServer(), nom, fond));
        if (b.w() > 0) { p.entityData.set(LARGEUR, b.w()); p.entityData.set(HAUTEUR, b.h()); } p.moveTo(b.ou().x(), b.ou().y(), b.ou().z(), b.yaw(), 0); return l.addFreshEntity(p) ? null : "la porte n'a pas pu se poser";
    }
    /** Chez le joueur seulement : la forme d'un cadre là où est son corps. Jamais ajoutée au monde. */
    public static Porte image(Level l, Vec3 ou, float yaw, int w, int h) { Porte p = new Porte(Registre.PORTE.get(), l); if (w > 0) { p.entityData.set(LARGEUR, w); p.entityData.set(HAUTEUR, h); } p.moveTo(ou.x, ou.y, ou.z, yaw, 0); p.setBoundingBox(p.makeBoundingBox()); p.montre = true; return p; }

    /** Un passage qui n'existe que le temps d'un envoi (Envoi) : jamais posé dans le monde. */
    static Porte passage(ServerLevel l, Vec3 ou, Adresse vers) { Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.entityData.set(SORTE, Acces.TABLETTE); p.setPos(ou); return p; }
    /** null si l'accès est refusé : une porte simple dans le Néant ne s'allume pas. */
    static Porte ouvrir(ServerLevel l, Vec3 ou, float yaw, String sorte, Adresse vers) { return ouvrir(l, ou, yaw, sorte, vers, null, DUREE * 50L); }
    static Porte ouvrir(ServerLevel l, Vec3 ou, float yaw, String sorte, Adresse vers, UUID paire, long ms) {
        if (refus(l, sorte, vers) != null) return null;
        Porte p = new Porte(Registre.PORTE.get(), l); p.vers = vers; p.moveTo(ou.x, ou.y, ou.z, yaw, 0);
        p.libre = true; p.entityData.set(SORTE, sorte); p.entityData.set(NOM, Voisins.nom(vers)); if (sorte.equals(Acces.TABLETTE)) { p.paire = paire; p.fin = System.currentTimeMillis() + Math.clamp(ms, 0, DUREE * 50L); }
        if (!l.addFreshEntity(p)) return null;
        l.playSound(null, ou.x, ou.y, ou.z, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, .8f, 1.4f); return p;
    }
    /** La porte et son double à l'arrivée, pour pouvoir revenir. */
    static Porte ouvrirPaire(ServerLevel l, Vec3 ou, float yaw, Adresse vers) {
        Adresse retour = Adresse.ici(l, ou); UUID n = UUID.randomUUID(); Porte p = ouvrir(l, ou, yaw, Acces.TABLETTE, vers, n, DUREE * 50L); if (p == null) return null; if (!avant() && p.proches(l).stream().anyMatch(j -> j.connection.hasChannel(Reseau.Viser.T))) p.preparer(0, false);
        if (!vers.ici()) Voisins.doubler(vers, retour, n, p.fin, yaw); else { ServerLevel w = l.getServer().getLevel(vers.cle()); ouvrir(w, arrivee(w, vers), yaw, Acces.TABLETTE, retour, n, DUREE * 50L); } return p;
    }
    /** La phrase à montrer, ou null si ça s'ouvre. L'arrivée contrôle encore de son côté. */
    static String refus(ServerLevel l, String sorte, Adresse vers) {
        if (!vers.bonne()) return "Cette adresse n'existe pas";
        if (!Acces.sortir(Acces.nom(l), sorte)) return "Rien ne s'allume ici : il faut la tablette";
        if (vers.ici()) { if (l.getServer().getLevel(vers.cle()) == null) return "Cette dimension n'existe pas"; if (!Acces.entre(Acces.nom(l), vers.dimension(), sorte)) return "Seule la tablette mène là-bas"; return Couloirs.garde(l.getServer(), vers.dimension(), vers.x(), vers.z(), sorte); }
        return Voisins.refus(vers, sorte);
    }
    static Vec3 surface(ServerLevel l, double x, double z) {
        if (Espace.est(l)) return Espace.quai(l, x, z); var deux = nexus.pions.Regles.ici().rencontre(l.dimension().location().toString()); if (deux != null) { Vec3 v = sousPlan(l, x, z, deux.plan()); if (v != null) return v; } BlockPos p = BlockPos.containing(x, 0, z); l.getChunk(p); int y = l.dimensionType().hasCeiling() ? sousPlafond(l, p) : l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
        if (y <= l.getMinBuildHeight()) y = Math.max(l.getMinBuildHeight() + 1, l.getSeaLevel()); return new Vec3(p.getX() + .5, y, p.getZ() + .5);
    }
    /** Deux mondes qui se rencontrent en haut : le premier sol sec à l'air libre sous le plan, au plus près. */
    private static Vec3 sousPlan(ServerLevel l, double x, double z, int plan) { int cx = Mth.floor(x), cz = Mth.floor(z); for (int r = 0; r <= 64; r += 4) for (int i = -r; i <= r; i += 4) for (int j = -r; j <= r; j += Math.abs(i) == r || r == 0 ? 4 : 2 * r) { int y = solSec(l, cx + i, cz + j, plan); if (y != Integer.MIN_VALUE) return new Vec3(cx + i + .5, y, cz + j + .5); } return null; }
    private static int solSec(ServerLevel l, int x, int z, int plan) {
        var c = l.getChunk(x >> 4, z >> 4); var p = new BlockPos.MutableBlockPos(); int vide = 0; for (int y = plan - 1; y > l.getMinBuildHeight(); y--) { var b = c.getBlockState(p.set(x, y, z)); if (!b.getFluidState().isEmpty()) break; if (b.getCollisionShape(l, p).isEmpty()) { vide++; continue; } if (vide >= 5 && b.isFaceSturdy(l, p, Direction.UP)) return y + 1; break; } return Integer.MIN_VALUE;
    }
    private static int sousPlafond(ServerLevel l, BlockPos p) { for (int y = l.getMinBuildHeight() + l.getLogicalHeight() - 6; y > l.getMinBuildHeight() + 2; y--) { BlockPos q = p.atY(y); if (l.getBlockState(q).isAir() && l.getBlockState(q.above()).isAir() && l.getBlockState(q.below()).blocksMotion()) return y; } return 64; }
    /** Toujours le même point pour la même adresse : c'est là qu'est le double, et là que la vue se cale. */
    static Vec3 arrivee(ServerLevel l, Adresse a) { return a.y() <= Adresse.SURFACE + 1 ? surface(l, a.x(), a.z()) : debout(l, new Vec3(a.x(), Mth.clamp(a.y(), l.getMinBuildHeight(), l.getMaxBuildHeight()), a.z())); }
    /** Une place où tenir debout : tel quel si c'est libre, sinon un peu plus haut (une pente, un mur). */
    static Vec3 debout(ServerLevel l, Vec3 v) {
        for (int k = 0; k <= 8; k++) { Vec3 w = k == 0 ? v : new Vec3(v.x, Math.floor(v.y) + k, v.z); if (libre(l, w)) return w; } return v;
    }
    static boolean libre(ServerLevel l, Vec3 v) { return l.noBlockCollision(null, new AABB(v.x - .3, v.y + .05, v.z - .3, v.x + .3, v.y + 1.8, v.z + .3)); }

    /** Un univers avec qui on ne partage rien n'a pas plus de quatre portes ici. Redire qu'une porte tient n'en ouvre pas une autre. */
    static boolean peuEncore(net.minecraft.server.MinecraftServer s, String univers, UUID paire) { if (paire != null && BAUX.containsKey(paire)) return true; int n = 0; for (ServerLevel l : s.getAllLevels()) for (Entity e : l.getAllEntities()) if (e instanceof Porte p && p.vers != null && p.vers.univers().equals(univers)) n++; return n < 4; }
    /** Une porte ouverte vers cet univers, tout près de là. */
    static boolean pres(ServerLevel l, Adresse a, String univers) { return !l.getEntitiesOfClass(Porte.class, AABB.ofSize(new Vec3(a.x(), a.y(), a.z()), 16, 16, 16), p -> p.vers != null && p.vers.univers().equals(univers)).isEmpty(); }
    /** Une porte entre cet univers et nous existe-t-elle vraiment là ? */
    static boolean tenue(UUID paire, ServerLevel l, Adresse a, String univers) { return BAUX.getOrDefault(paire, 0L) > System.currentTimeMillis() || l.hasChunkAt(BlockPos.containing(a.x(), 0, a.z())) && pres(l, new Adresse("", a.dimension(), a.x(), arrivee(l, a).y, a.z(), ""), univers); }
    UUID paire() { return paire; }
    /** Le numéro sous lequel la toile dit cette porte à l'autre univers. Une porte posée pour toujours n'a pas de double : devant une scène, qui n'en a pas besoin, le sien suffit. */ UUID fil() { return paire != null || vers == null || !sorte().equals(Acces.SIMPLE) || !vers.dimension().startsWith("scene:") ? paire : getUUID(); }
    static Vec3 devant(Vec3 v) { return v.add(0, 0, 1.2); }
    /** Vers où regarde la porte. */
    private Vec3 normale() { return Vec3.directionFromRotation(0, getYRot()); }
    /** De quel côté du cadre était chaque joueur proche au tour d'avant, et où. */
    private final Map<UUID, Vec3> avant = new HashMap<>();
    /** Un joueur passe quand il traverse le cadre, pas quand il le frôle. On le devance d'un ou deux tours : c'est le temps que met son jeu à l'apprendre. */
    private boolean traverse(ServerPlayer j) {
        if (ver()) return plonge(j, j.getEyePosition());
        Vec3 n = normale(), o = j.position().subtract(position()), a = avant.put(j.getUUID(), o); if (a == null) return !faille() && getBoundingBox().intersects(j.getBoundingBox()); // apparu dedans
        Vec3 pas = o.subtract(a), bientot = o.add(pas.scale(1.5)); double d = a.dot(n), e = bientot.dot(n); if (d * e > 0 || d == 0 || pas.lengthSqr() < 1e-8) return false;
        Vec3 c = a.lerp(bientot, d / (d - e)); return Math.abs(c.x * -n.z + c.z * n.x) < (grande() ? largeur() / 2.0 - .1 : faille() ? .6 : .8) && c.y > -1.2 && c.y < (grande() ? hauteur() - .1 : 2.2);
    }

    /** Ceux qui sont dehors, et où ils étaient ; ceux qui viennent d'entrer, et par où. Il faut être venu du dehors : à l'arrivée, on est encore tout près. */
    private final Map<UUID, Vec3> dehors = new HashMap<>(); private final Map<UUID, org.joml.Vector3d> entres = new HashMap<>();
    private org.joml.Vector3d centre() { return new org.joml.Vector3d(getX(), getY() + milieu(), getZ()); }
    private static org.joml.Vector3d de(Vec3 v) { return new org.joml.Vector3d(v.x, v.y, v.z); }
    private boolean plonge(Entity e, Vec3 oeil) {
        if (e instanceof ServerPlayer j && !j.connection.hasChannel(Reseau.Ver.T)) return false; /* son jeu ne le verrait pas */ UUID u = e.getUUID(); if (entres.containsKey(u)) { if (oeil.distanceTo(position().add(0, milieu(), 0)) < rayon() + .1) return true; entres.remove(u); }
        boolean loin = oeil.distanceTo(position().add(0, milieu(), 0)) > rayon(); Vec3 a = loin ? dehors.put(u, oeil) : dehors.remove(u); if (a == null) return false; var n = nexus.scene.Trou.entre(centre(), rayon(), de(a), de(oeil)); if (n == null) return false; dehors.remove(u); entres.put(u, n); return true;
    }
    /** Le passage de celui qui vient d'entrer, compté du milieu de cette bouche à celui de l'autre ; `b` : le pied de l'autre. */
    private nexus.scene.Trou.Passage passage(Entity e, Vec3 b) { var n = entres.get(e.getUUID()); return nexus.scene.Trou.passage(centre(), getYRot(), new org.joml.Vector3d(b.x, b.y + milieu(), b.z), getYRot(), n != null ? n : de(oeil(e)).sub(centre()), rayon()); }
    private static Vec3 oeil(Entity e) { return e instanceof Player ? e.getEyePosition() : e.position().add(0, e.getBbHeight() / 2, 0); }
    /** Où il ressort, les pieds à la même hauteur qu'ici. */
    private Vec3 ressort(Entity e, Vec3 b) { var p = passage(e, b).point(de(oeil(e))); var c = new Vec3(p.x - b.x, 0, p.z - b.z); double h = e.position().y - getY(), m = e instanceof Player ? 0 : rayon() + e.getBbWidth(), d = c.length(); if (d < m) c = d < 1e-3 ? normale().scale(-m) : c.scale(m / d); return b.add(c.x, Math.max(0, h), c.z); }
    /** Son regard une fois passé. */ float[] regard(Entity e) { return ver() ? passage(e, position()).regard(e.getYRot(), e.getXRot()) : new float[]{e.getYRot(), e.getXRot()}; }

    // --- une porte vue par une autre porte (docs/PORTES.md) ------------------------------------------------------------------------
    /** Au plus tant de portes dans le monde qu'on voit par une porte ; jusqu'où ; et on ne va jamais plus loin que ces deux étages. */
    static final int DEDANS = 3, AUTOUR = 24;
    /** L'image d'une porte de l'autre univers, dans son décor (Miroir). `par` : son numéro là-bas. Jamais gardée ; ne fait passer personne. */ private UUID par;
    /** Jusqu'à quand une autre porte la montre (tours du serveur), à qui, et son dernier tour à elle. */ private long vue = -1, dernier = -1, vuLe; private List<ServerPlayer> yeux = List.of();
    private final Set<Porte> dedans = new LinkedHashSet<>();
    static Porte decor(ServerLevel w, Vec3 v, CompoundTag c, Adresse vers, UUID par) {
        Porte p = new Porte(Registre.PORTE.get(), w); p.par = par; p.vers = vers; p.libre = true; p.muette = c.getBoolean("scene"); p.entityData.set(SORTE, c.getBoolean("tab") ? Acces.TABLETTE : Acces.SIMPLE); p.entityData.set(NOM, Multivers.propre(c.getString("nom"), "?")); int l = c.getInt("w"), h = c.getInt("h"); if (l > 0 && h > 0) { p.entityData.set(LARGEUR, Math.clamp(l, 1, Cadre.MAX)); p.entityData.set(HAUTEUR, Math.clamp(h, Cadre.HAUT, Cadre.MAX)); }
        float y = c.getFloat("yaw"); p.moveTo(v.x, v.y, v.z, Float.isFinite(y) ? y : 0, 0); return w.addFreshEntity(p) ? p : null;
    }
    /** Une scène derrière une autre machine : son tourbillon, rien de plus. */ private boolean muette;
    /** Les portes ouvertes autour d'une arrivée, la plus proche d'abord ; jamais celle qui est l'arrivée elle-même. */
    static List<Porte> vues(ServerLevel w, Vec3 c, Porte sauf, int n) { return w.getEntitiesOfClass(Porte.class, AABB.ofSize(c, 2 * AUTOUR, 2 * AUTOUR, 2 * AUTOUR), q -> q != sauf && q.vers != null && q.ouverte() && q.position().distanceToSqr(c) > .36 && q.position().distanceToSqr(c) < AUTOUR * AUTOUR && (sauf == null || sauf.paire == null || !sauf.paire.equals(q.paire))).stream().sorted(Comparator.comparingDouble(q -> q.position().distanceToSqr(c))).limit(n).toList(); }
    /** Le deuxième étage : les portes du monde qu'on voit s'ouvrent aussi, pour ceux qui regardent. Lui n'en ouvre pas d'autres. */
    private void deuxieme(ServerLevel w, Vec3 c, List<ServerPlayer> qui) {
        long t = level().getServer().getTickCount(); List<Porte> l = w == null || c == null || qui.isEmpty() ? List.of() : vues(w, c, this, DEDANS);
        for (Porte q : l) { dedans.add(q); q.vue = t + 25; q.yeux = qui; if (q.par == null && Scenes.est(q.vers)) { if (tickCount % 20 < 10) Preparation.viser(qui, q.vers); } else q.regarder((ServerLevel) q.level()); }
        dedans.removeIf(q -> { if (l.contains(q)) return false; if (q.isRemoved()) return true; if (t <= q.vue) return false; q.regarder((ServerLevel) q.level()); return true; });
    }
    /** Une porte lointaine n'a pas de tour à elle : c'est celle qui la montre qui le fait. */
    private void suivre() { long t = level().getServer().getTickCount(); for (Porte q : dedans) if (q.miroir != null && !q.miroir.dort && q.dernier < t - 1 && !q.isRemoved()) q.miroir.tour(level().getServer()); }
    @Override public boolean shouldBeSaved() { return par == null && (!prepare() || pupitre == null) && super.shouldBeSaved(); }

    // --- vers un autre serveur : une seule connexion d'avance ----------------------------------------------------------------------
    /** La porte à laquelle le jeu de chacun se prépare : la plus proche, et elle ne change pas pour un pas de côté. */ private static final Map<UUID, Porte> PROCHE = new HashMap<>();
    private boolean prochaine(ServerPlayer j) {
        Porte q = PROCHE.get(j.getUUID()); if (q == this) return true; if (PROCHE.size() > 512) PROCHE.values().removeIf(Entity::isRemoved);
        if (q != null && !q.isRemoved() && (q.ouverte() || q.prepare()) && q.level() == level() && q.distanceTo(j) < Fenetre.PRES && distanceTo(j) + 2 > q.distanceTo(j)) return false; PROCHE.put(j.getUUID(), this); return true;
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) { tailleAvant = taille; taille += ((ouverte() || prepare() ? 1 : .25f) - taille) * .18f; return; }
        ServerLevel l = (ServerLevel) level(); if (par != null) return; dernier = l.getServer().getTickCount(); suivre();
        if (faille()) { if (etat() == 2) { if (++fermeture > 11) discard(); else if (Fenetre.POSSIBLE && tickCount % 10 == 5 && !Scenes.est(vers)) regarder(l); return; } if (etat() == 0 && !isRemoved()) preparer(l); if (etat() == 2) return; }
        Fermee dit = paire == null ? null : FERMEES.get(paire); if (vers == null || fin > 0 && System.currentTimeMillis() >= fin || dit != null && (dit.de.isEmpty() || dit.de.equals(vers.univers())) || pupitre != null && finie(l)) { eteindre(); return; }
        if (pupitre == null && !libre && sorte().equals(Acces.SIMPLE)) { spawnAtLocation(new ItemStack(Registre.O_PORTE.get())); eteindre(); return; }   // une porte simple d'avant la 0.12 : rendue, à déballer
        if (prepare() && pupitre == null) grandir(l); boolean vive = ouverte() || prepare(); int rythme = prepare() ? 10 : 20;
        if (tickCount % 20 == 1 && vive) Horizon.porte(vers, l.getServer().overworld().getGameTime());
        if (pupitre != null && tickCount % 5 == 1) { long f = finir(l); if (f != entityData.get(FIN)) entityData.set(FIN, f); }
        if (faible()) { long r = reste(); if (r % 60 == 0) l.playSound(null, getX(), getY() + milieu(), getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, .5f, 1.7f); else if (r % 20 == 0) l.playSound(null, getX(), getY() + milieu(), getZ(), SoundEvents.RESPAWN_ANCHOR_AMBIENT, SoundSource.BLOCKS, .6f, 1.6f); }
        if (pupitre == null && tickCount == 2) Toile.porte(this);
        // redite par le voisin après un redémarrage : une seule reste
        if (pupitre != null && !origine && tickCount % 20 == 3 && l.getEntitiesOfClass(Porte.class, getBoundingBox(), x -> x != this && paire.equals(x.paire) && !x.origine && x.getId() < getId()).size() > 0) { discard(); return; }
        if (!couloir.isEmpty() && !Couloirs.tient(this, couloir, fond)) { discard(); return; }
        if (tickCount % 40 == 1) { boolean o = refus(l, sorte(), vers) == null && (couloir.isEmpty() || Couloirs.entrable(l.getServer(), couloir, fond)); if (o != entityData.get(OUVERTE)) entityData.set(OUVERTE, o); }
        boolean ailleurs = Scenes.est(vers);
        if (ailleurs || !scene().isEmpty()) {   // ce n'est pas un Minecraft : le jeu de chacun s'y relie, regarde et passe tout seul
            if (tickCount % rythme == (prepare() ? 1 : 5)) { String s = Scenes.entree(vers); if (!s.isEmpty() && !s.equals(scene())) entityData.set(SCENE, s); if (vive) Preparation.viser(l, position(), 48, vers); } return;
        }
        // vers une autre machine : ses pièces se préparent chez ceux qui sont près
        if (!vers.ici() && tickCount % (prepare() ? 20 : 100) == 1 && vive) for (ServerPlayer j : l.players()) if (j.distanceToSqr(this) < 1024 && prets.add(j.getUUID())) Voisins.preparer(vers, m -> { if (!j.hasDisconnected() && j.connection.hasChannel(Reseau.Preparer.T)) m.forEach((k, b) -> net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Reseau.Preparer(k, b))); });
        // son jeu se connecte là-bas pendant qu'il approche : à la porte, il n'y a plus rien à attendre
        if (!vers.ici() && tickCount % rythme == (prepare() ? 1 : 4) && vive && Voisins.voisin(vers.univers()) instanceof Voisins.Voisin v && !v.entree.isEmpty()) for (ServerPlayer j : l.players()) if (j.distanceToSqr(this) < Fenetre.PRES * Fenetre.PRES && j.isAlive() && j.connection.hasChannel(Reseau.Approche.T) && prochaine(j)) Voisins.annoncer(v, j.getUUID(), () -> { if (!j.hasDisconnected()) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(j, new Reseau.Approche(v.entree)); });
        if (miroir != null && !miroir.dort) { miroir.tour(l.getServer()); if (!prepare()) miroir.ecouter(l.getPlayers(j -> j.distanceToSqr(this) < 18 * 18)); }
        if (Fenetre.POSSIBLE && (tickCount % 10 == 5 || (etat() == 0 || prepare()) && tickCount % 2 == 1)) regarder(l);
        if (!ouverte()) return;
        if (ver()) { tourVer(l); return; }
        AABB pres = getBoundingBox().inflate(1.5); avant.keySet().removeIf(u -> !(l.getPlayerByUUID(u) instanceof Player j) || !pres.intersects(j.getBoundingBox()));
        for (ServerPlayer j : l.players().toArray(ServerPlayer[]::new)) {
            if (j.isPassenger() || j.isSpectator() || !j.isAlive() || !pres.intersects(j.getBoundingBox())) continue; boolean oui = traverse(j);
            if (j.isOnPortalCooldown()) { /* une faille se repasse aussitôt : on attend seulement qu'il soit vraiment d'un côté */ if (faille() ? Math.abs(j.position().subtract(position()).dot(normale())) < .3 && getBoundingBox().intersects(j.getBoundingBox()) : getBoundingBox().intersects(j.getBoundingBox())) j.setPortalCooldown(faille() ? 5 : 40); continue; } if (oui) passer(l, j);
        }
        for (Entity e : l.getEntities(this, getBoundingBox(), x -> !(x instanceof Porte) && !(x instanceof CubionTuyau) && !(x instanceof Player) && !x.isPassenger() && x.isAlive())) {
            if (e.isOnPortalCooldown()) { e.setPortalCooldown(); continue; }     // il vient d'arriver : il doit d'abord s'écarter
            if (e instanceof Promeneur) { ServerLevel la = vers.ici() ? l.getServer().getLevel(vers.cle()) : null; if (la != null && refus(l, sorte(), vers) == null) Promeneur.passer(la, sortie(la, e)); continue; } // vers un autre univers, c'est lui qui part, pas son corps
            // chaque univers garde ses objets : ce qui n'a pas le droit de passer rebondit
            if (!vers.ici() && !Voyage.libre(e)) { Vec3 m = e.getDeltaMovement(); e.setDeltaMovement(m.x * -.5, m.y, m.z * -.5); e.hurtMarked = true; e.setPortalCooldown(40); continue; }
            if ((e instanceof ItemEntity || e instanceof Mob || e instanceof net.minecraft.world.entity.vehicle.VehicleEntity || e.getControllingPassenger() instanceof Player)) passer(l, e);
        }
    }
    /** Une sphère : on y entre de partout. Les joueurs par l'œil, le reste par son milieu. */
    private void tourVer(ServerLevel l) {
        AABB pres = AABB.ofSize(position().add(0, milieu(), 0), 9, 9, 9); dehors.keySet().removeIf(u -> !(l.getEntity(u) instanceof Entity e) || !pres.intersects(e.getBoundingBox())); entres.keySet().removeIf(u -> !(l.getEntity(u) instanceof Entity e) || !pres.intersects(e.getBoundingBox()));
        for (ServerPlayer j : l.players().toArray(ServerPlayer[]::new)) { if (j.isPassenger() || j.isSpectator() || !j.isAlive() || !pres.intersects(j.getBoundingBox()) || !plonge(j, j.getEyePosition()) || j.isOnPortalCooldown()) continue; passer(l, j); entres.remove(j.getUUID()); }
        for (Entity e : l.getEntities(this, pres, x -> !(x instanceof Porte) && !(x instanceof CubionTuyau) && !(x instanceof Player) && !x.isPassenger() && x.isAlive() && (x instanceof ItemEntity || x instanceof Mob || x instanceof net.minecraft.world.entity.vehicle.VehicleEntity || x.getControllingPassenger() instanceof Player))) {
            if (!plonge(e, oeil(e)) || e.isOnPortalCooldown()) continue;
            if (e instanceof Promeneur) { ServerLevel la = vers.ici() ? l.getServer().getLevel(vers.cle()) : null; if (la != null && refus(l, sorte(), vers) == null) Promeneur.passer(la, sortie(la, e)); entres.remove(e.getUUID()); continue; }
            if (!vers.ici() && !Voyage.libre(e)) { Vec3 m = e.getDeltaMovement(); e.setDeltaMovement(m.x * -.5, m.y, m.z * -.5); e.hurtMarked = true; e.setPortalCooldown(40); entres.remove(e.getUUID()); continue; }
            passer(l, e); entres.remove(e.getUUID());
        }
    }
    /** Pour un cubion sur tuyau : son tuyau s'arrête devant un portail ; où reprend-il, tout droit derrière le double ? null : nulle part, ou sur une autre machine. */
    record Suite(ServerLevel monde, BlockPos pos) {}
    static Suite derriere(Level l, BlockPos ici, Direction d) { Suite s = suite(l, ici, d); return s != null && s.monde.getBlockState(s.pos).getBlock() instanceof TuyauBlock ? s : null; }
    /** Le bloc de l'autre côté du cadre, chargé ; dans le même jeu seulement. */
    static Suite suite(Level l, BlockPos ici, Direction d) {
        if (d.getAxis() == Direction.Axis.Y || !(l instanceof ServerLevel)) return null; Vec3 c = Vec3.atCenterOf(ici.relative(d));
        for (Porte p : l.getEntitiesOfClass(Porte.class, new AABB(ici.relative(d)))) { if (!p.grande() || !p.ouverte() || p.vers == null || !p.vers.ici() || !p.getBoundingBox().contains(c) || Math.abs(p.normale().dot(Vec3.atLowerCornerOf(d.getNormal()))) < .9) continue;
            ServerLevel w = l.getServer().getLevel(p.vers.cle()); if (w == null || !w.hasChunkAt(BlockPos.containing(p.vers.x(), 0, p.vers.z()))) continue; BlockPos q = BlockPos.containing(arrivee(w, p.vers).add(c.subtract(p.position()))).relative(d); if (w.isLoaded(q)) return new Suite(w, q); }
        return null;
    }
    /** Une faille, ou une porte qui se prépare, n'attend pas le terrain d'en face : elle le demande, et regarde quand il est là. */
    private ServerLevel la(ServerLevel w, Adresse a) { return w == null || !faille() && !prepare() || !fenetres.isEmpty() || Miroir.pret(w, new net.minecraft.world.level.ChunkPos(BlockPos.containing(a.x(), 0, a.z())), 2) ? w : null; }
    private void regarder(ServerLevel l) {
        boolean la = !fenetres.isEmpty() && fenetres.stream().noneMatch(Entity::isRemoved), montree = l.getServer().getTickCount() <= vue; int r = la ? Fenetre.LOIN : Fenetre.PRES; boolean vive = entityData.get(OUVERTE); List<ServerPlayer> ici = par != null ? List.of() : l.getPlayers(j -> j.isAlive() && !j.isSpectator() && j.distanceToSqr(this) < r * r);
        boolean moi = vive && (!ici.isEmpty() || par == null && miroir != null && miroir.habite()), pres = moi || vive && montree && !muette; if (!montree) yeux = List.of();
        long t = l.getServer().getTickCount(); if (pres) vuLe = t; if (miroir != null && miroir.ferme()) miroir = null; if (pres && !vers.ici() && miroir == null) miroir = Miroir.ouvrir(vers, par);
        // celui qui revient sur ses pas la retrouve ouverte
        if (miroir != null) { miroir.dort = !pres; if (!pres && t - vuLe > (vive ? 1200 : 0)) { miroir.fermer(); miroir = null; } }
        if (miroir != null) { Set<ServerPlayer> q = new LinkedHashSet<>(yeux); q.addAll(l.getPlayers(j -> j.distanceToSqr(this) < Fenetre.LOIN * Fenetre.LOIN)); miroir.montrer(List.copyOf(q)); }
        Adresse a = vers.ici() ? vers : miroir != null ? miroir.chez() : null; ServerLevel w = !pres ? null : a != null ? la(l.getServer().getLevel(a.cle()), a) : miroir != null ? miroir.monde() : null; Vec3 c = w == null ? null : a != null ? arrivee(w, a) : miroir.arrivee();
        if (pres && !la) { Fenetre.fermer(fenetres); fenetres = w == null ? List.of() : Fenetre.ouvrir(l, this, w, c); entityData.set(VOIT, !fenetres.isEmpty()); }
        else if (!pres && !fenetres.isEmpty()) { Fenetre.fermer(fenetres); fenetres = List.of(); entityData.set(VOIT, false); }
        // celui qui marche déjà dans le décor voit encore ses portes, le temps que l'autre serveur l'accueille
        List<ServerPlayer> qui = ici; if (a == null && w != null) { qui = new ArrayList<>(ici); qui.addAll(w.getPlayers(j -> j.isAlive() && j.position().distanceToSqr(c) < 48 * 48)); }
        if (par == null) deuxieme(moi && !fenetres.isEmpty() ? w : null, c, qui);
    }
    @Override public void remove(RemovalReason r) { super.remove(r); if (!level().isClientSide && pupitre == null) Toile.changer(); if (!level().isClientSide) { for (Porte q : dedans) if (!q.isRemoved()) { q.vue = -1; q.regarder((ServerLevel) q.level()); } dedans.clear(); } if (miroir != null) { miroir.fermer(); miroir = null; } Fenetre.fermer(fenetres); fenetres = List.of(); }
    private void passer(ServerLevel l, Entity e) {
        e.setPortalCooldown(40);
        if (pupitre != null) { if (origine) Portail.passe(l, paire); else if (vers.ici()) Portail.passe(l.getServer().getLevel(vers.cle()), paire); }
        if (!vers.ici()) { Voyage.partir(l, e, this); return; }
        ServerLevel la = l.getServer().getLevel(vers.cle()); if (la == null || refus(l, sorte(), vers) != null) return;
        Vec3 v = sortie(la, e), n = e.getDeltaMovement(); Entity a; float y = e.getYRot(), x = e.getXRot(); if (ver()) { float[] r = regard(e); y = r[0]; x = r[1]; var s = passage(e, position()).sens(n.x, n.y, n.z); n = new Vec3(s.x, s.y, s.z); }
        if (la == l) { e.teleportTo(v.x, v.y, v.z); a = e; } else if (voit() && (a = Fenetre.passer(e, la, v)) != null) { } else a = Acces.passer(e, new DimensionTransition(la, v, n, y, x, DimensionTransition.DO_NOTHING));
        if (a != null) { if (la != l) a = Voyage.changer(la, a); a.setPortalCooldown(faille() ? 8 : 40); }
    }
    /** Le même endroit par rapport au double ; un objet ou un mob ressort de l'autre côté du cadre. */
    private Vec3 sortie(ServerLevel la, Entity e) {
        Vec3 b = arrivee(la, vers), o = e.position().subtract(position()), n = normale(); if (ver()) { Vec3 v = ressort(e, b); return la.noBlockCollision(null, e.getBoundingBox().move(v.subtract(e.position())).deflate(.05)) ? v : b; }
        if (!(e instanceof Player)) { double d = o.dot(n), m = e.getDeltaMovement().dot(n); o = o.add(n.scale((Math.abs(m) > .01 ? Math.signum(m) : d > 0 ? -1 : 1) * .6 - d)); }
        if (grande() && autreL > 0) { double c = o.x * n.z - o.z * n.x, m = Math.max(0, autreL / 2.0 - e.getBbWidth() / 2 - .02), k = Mth.clamp(c, -m, m) - c; o = new Vec3(o.x + n.z * k, Math.min(o.y, Math.max(0, autreH - e.getBbHeight() - .02)), o.z - n.x * k); }   // un double plus petit : vers son milieu
        if (o.y < 0) o = o.with(Direction.Axis.Y, 0); // venu d'un peu plus bas : jamais les pieds dans le sol
        Vec3 v = b.add(o); return la.noBlockCollision(null, e.getBoundingBox().move(v.subtract(e.position())).deflate(.05)) ? v : b;
    }
    /** Où il est par rapport à la porte ; jamais les pieds dans le sol. */
    Vec3 ecart(Entity e) { if (ver()) return ressort(e, Vec3.ZERO); Vec3 o = e.position().subtract(position()); return o.y < 0 ? o.with(Direction.Axis.Y, 0) : o; }
    /** Vers une autre machine : il entre tout de suite dans le décor qu'il voyait, et y marche le temps que l'autre serveur l'accueille. null : pas de vue, il reste où il est. */
    Vec3 decor(ServerPlayer j) {
        ServerLevel w = miroir != null && voit() ? miroir.monde() : null; if (w == null) return null; Vec3 v = miroir.arrivee().add(ecart(j)); if (!libre(w, v)) return null;
        return Fenetre.passer(j, w, v) != null ? v : null;
    }
    /** Fermée à la main : son double aussi, ici ou sur l'autre machine. */
    void fermer() { if (pupitre != null) { return; } if (paire != null && vers != null) { fermerPaire(paire, ""); if (!vers.ici()) Voisins.fermerPaire(vers.univers(), paire, fin); } eteindre(); }
    private void eteindre() { if (faille()) { if (etat() != 2) { fermeture = 0; entityData.set(ETAT, 2); } return; } level().playSound(null, getX(), getY(), getZ(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, .6f, 1.5f); discard(); }
    /** Clic gauche : celle d'une tablette se referme. Un portail se ferme à son cadre. */
    @Override public boolean hurt(DamageSource s, float f) {
        if (par != null || pupitre != null || grande() || sorte().equals(Acces.COULOIR)) return false; if (level().isClientSide || isRemoved()) return true;
        if (!(s.getEntity() instanceof Player j) || !j.mayBuild()) return false;
        fermer(); return true;
    }
    @Override public boolean isPickable() { return !isRemoved() && !grande(); }
    @Override public Component getName() { return Component.literal(destination().isEmpty() ? "Porte" : destination()); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putString("sorte", sorte()); t.putString("nom", destination()); t.putLong("fin", fin); t.putBoolean("libre", libre); if (faille()) t.putString("forme", forme()); if (!couloir.isEmpty()) { t.putString("couloir", couloir); t.putBoolean("fond", fond); if (grande()) { t.putInt("w", largeur()); t.putInt("h", hauteur()); } } if (pupitre != null) { t.putLong("pupitre", pupitre.asLong()); t.putBoolean("origine", origine); t.putInt("w", largeur()); t.putInt("h", hauteur()); t.putInt("aw", autreL); t.putInt("ah", autreH); } if (paire != null) t.putUUID("paire", paire); if (vers != null) Adresse.CODEC.encodeStart(NbtOps.INSTANCE, vers).ifSuccess(x -> t.put("vers", x)); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { couloir = t.getString("couloir"); fond = t.getBoolean("fond"); entityData.set(FORME, t.getString("forme")); entityData.set(SORTE, !couloir.isEmpty() ? Acces.COULOIR : t.getString("sorte").equals(Acces.TABLETTE) ? Acces.TABLETTE : Acces.SIMPLE); if (!couloir.isEmpty() && t.getInt("w") > 0) { entityData.set(LARGEUR, Math.clamp(t.getInt("w"), 1, Cadre.MAX)); entityData.set(HAUTEUR, Math.clamp(t.getInt("h"), Cadre.HAUT, Cadre.MAX)); } entityData.set(NOM, t.getString("nom")); libre = t.getBoolean("libre"); pupitre = t.contains("pupitre") ? BlockPos.of(t.getLong("pupitre")) : null; origine = t.getBoolean("origine"); if (pupitre != null) { entityData.set(LARGEUR, t.contains("w") ? Math.clamp(t.getInt("w"), 1, Cadre.MAX) : 3); entityData.set(HAUTEUR, t.contains("h") ? Math.clamp(t.getInt("h"), Cadre.HAUT, Cadre.MAX) : 3); autreL = t.getInt("aw"); autreH = t.getInt("ah"); } fin = t.contains("fin") ? t.getLong("fin") : t.getInt("reste") > 0 ? System.currentTimeMillis() + t.getInt("reste") * 50L : 0; paire = t.hasUUID("paire") ? t.getUUID("paire") : null; vers = Adresse.CODEC.parse(NbtOps.INSTANCE, t.get("vers")).result().orElse(null); }
}
