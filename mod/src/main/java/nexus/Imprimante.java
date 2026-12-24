package nexus;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Imprimer une forme, couche par couche. Aucun bloc « imprimante » : une tête, ce qui la déplace (un portique, ou un cubion qui roule sur son tuyau),
 * une bobine, du courant, un plateau dessous. Ce qui est monté ensemble décide de ce qu'elle sait faire.
 * L'impression est une droite dans le temps, écrite dans le réglage de la tête (`imp`) : le jeu du joueur la dessine sans autre message, elle survit à un redémarrage.
 */
public final class Imprimante {
    /** Ce qu'une batterie peut donner, en watts. Sa charge n'est pas comptée. */ static final int PILE = 100;
    static final int BLANC = 0xE8ECF8, FIXE = 80, LONG_MAX = 2400;

    /** Là où la tête est montée. `pieces` : tout ce qui est monté avec elle. */
    interface Hote {
        ServerLevel monde(); Pose tete(); List<Posee> pieces(); boolean charge();
        /** Le bout de la buse ; null : elle ne peut pas regarder en bas. */ Vec3 buse();
        /** Jusqu'où elle imprime : X, Z, et sa descente, en mm ; null : rien ne la déplace. */ int[] portee();
        String courant(int watts); void redire(); void debut(boolean oui);
        default Posee posee() { for (Posee p : pieces()) if (p.pose.equals(tete())) return p; return null; }
    }
    record Bloc(ServerLevel monde, BlockPos pos, Pose tete) implements Hote {
        CadreBE be() { return monde.isLoaded(pos) && monde.getBlockEntity(pos) instanceof CadreBE b && b.trouver(tete) != null ? b : null; }
        List<CadreBE.Noeud> relies() { CadreBE b = be(); return b == null ? List.of() : b.relies(b.trouver(tete)); }
        @Override public List<Posee> pieces() { return relies().stream().map(CadreBE.Noeud::p).toList(); }
        @Override public boolean charge() { return monde.isLoaded(pos); }
        @Override public Vec3 buse() { if (Rot.tourner(tete.rot(), Direction.DOWN) != Direction.DOWN) return null; AABB b = tete.boite().move(pos); return new Vec3(b.getCenter().x, b.minY, b.getCenter().z); }
        /** Le portique le plus proche de la tête, et où il est. */
        CadreBE.Noeud portique() { CadreBE.Noeud m = null; double dm = 1; Vec3 a = tete.boite().getCenter().add(Vec3.atLowerCornerOf(pos)); for (var n : relies()) { var r = Univers.role(n.p().pose.id()); if (r == null || r.axes() == null) continue; double d = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(n.be().getBlockPos())).distanceTo(a); if (d < dm) { dm = d; m = n; } } return m; }
        /** Sous une poutre à plateau mobile : le plateau, juste sous la tête. */
        private CadreBE.Noeud lit(CadreBE.Noeud p) { if (Univers.role(p.p().pose.id()).axes()[3] == 0) return null; Vec3 b = buse(); if (b == null) return null; CadreBE.Noeud m = null; double dm = 1; for (var n : relies()) { var r = Univers.role(n.p().pose.id()); if (r == null || !r.plateau()) continue; AABB a = n.p().pose.boite().move(n.be().getBlockPos()); double d = b.y - a.maxY; if (d >= -1e-3 && d < dm && b.x >= a.minX && b.x <= a.maxX && b.z >= a.minZ && b.z <= a.maxZ) { dm = d; m = n; } } return m; }
        @Override public int[] portee() { var n = portique(); if (n == null || Rot.tourner(n.p().pose.rot(), Direction.UP) != Direction.UP) return null; int[] a = Univers.role(n.p().pose.id()).axes(); boolean q = Rot.tourner(n.p().pose.rot(), Direction.EAST).getAxis() == Direction.Axis.Z; return new int[]{q ? a[1] : a[0], q ? a[0] : a[1], a[2]}; }
        @Override public String courant(int w) {
            boolean prise = false; Courant c = Courant.de(monde); for (var n : relies()) { var r = Univers.role(n.p().pose.id()); if (r != null && r.genre() != null) { prise |= r.secteur(); var k = c.noeud(Borne.de(n)); if (k != null && k.circuit.courant) return null; } else if (w <= PILE && n.p().pose.id().equals("face_batterie")) return null; }
            return prise ? "Pas de courant" : "Il lui faut du courant : un bion secteur et un câble, ou un bion batterie"; }
        @Override public void redire() { CadreBE b = be(); if (b != null) b.rafraichir(); }
        @Override public void debut(boolean oui) {
            CadreBE b = be(); if (b == null) return; var n = portique(); if (n != null) { if (oui) { n.p().reglage.putBoolean("bouge", true); Posee t = b.trouver(tete); CompoundTag i = t.reglage.getCompound("imp"); i.putLong("portique", n.be().getBlockPos().asLong()); i.put("pose", new Posee(n.p().pose).ecrire()); if (!i.getBoolean("fraise") && lit(n) instanceof CadreBE.Noeud m) { m.p().reglage.putBoolean("bouge", true); i.putLong("litou", m.be().getBlockPos().asLong()); i.put("lit", new Posee(m.p().pose).ecrire()); m.be().rafraichir(); } }
                else { n.p().reglage.remove("bouge"); if (lit(n) instanceof CadreBE.Noeud m) { m.p().reglage.remove("bouge"); m.be().rafraichir(); } } n.be().rafraichir(); }
            Machines.change(b); }   // elle ne prend du courant que quand elle travaille
    }
    record Roulant(CubionTuyau e, Pose tete) implements Hote {
        @Override public ServerLevel monde() { return (ServerLevel) e.level(); }
        @Override public List<Posee> pieces() { return e.contenu(); }
        @Override public boolean charge() { return !e.isRemoved(); }
        @Override public Vec3 buse() { return e.buse(tete); }
        /** Le tuyau lui donne un axe, ses câbles les deux autres. */
        @Override public int[] portee() { if (!e.roule()) return null; int[] t = Univers.role(tete.id()).tete(); boolean x = e.devant().getAxis() == Direction.Axis.X; return new int[]{x ? 512 : t[1], x ? t[1] : 512, t[0]}; }
        @Override public String courant(int w) { if (w <= PILE) for (Posee p : pieces()) if (p.pose.id().equals("face_batterie")) return null; return "Il lui faut une face batterie"; }
        @Override public void redire() { e.contenir(e.contenu()); }
        @Override public void debut(boolean oui) { if (oui) e.viser(tete); }
    }

    // --- ce qu'elle sait imprimer ------------------------------------------------------------------------------------------------------
    /** Une forme à imprimer : la pièce qui en sort, son poids de plastique, et ce qu'elle garde (sa teinte). */
    record Travail(String id, int grammes, CompoundTag reglage) {}
    /** `imprime` dans le fichier d'une pièce : {"grammes": 46}. */
    static int grammes(JsonObject brut) { if (!brut.has("imprime")) return 0; int g = brut.getAsJsonObject("imprime").get("grammes").getAsInt(); if (g < 1 || g > 5000) throw new IllegalStateException("imprime : de 1 à 5000 grammes"); return g; }
    static int duree(int[] tete, int g) { return duree(tete[2], g); }
    public static int duree(int vitesse, int g) { return Math.clamp(FIXE + (long) g * vitesse / 50, FIXE, LONG_MAX); }
    /** Ce qu'on propose à ce joueur : les plans de son sac, puis les pièces d'ici. */
    private static List<Reseau.Imprimable> liste(ServerPlayer j, Hote h, int[] tete) {
        List<Reseau.Imprimable> l = new ArrayList<>(); var sac = j.getInventory();
        for (int i = 0; i < sac.items.size() && l.size() < 64; i++) { Plan p = Plan.deballer(Etabli.PlanItem.octets(sac.items.get(i))); if (p != null) { int g = p.prevoir(j.server, null) ? (int) Math.ceil(p.plastique()) : 1; l.add(new Reseau.Imprimable("plan:" + i, p.nom, g, duree(tete, g), p.mm)); } }
        for (var x : Scan.pres(h.monde(), ici(h))) l.add(new Reseau.Imprimable(x.cle(), x.modele().nom(), x.modele().grammes(), duree(tete, x.modele().grammes()), Arrays.stream(x.modele().mm()).max().getAsInt()));
        for (String k : Univers.imprimables()) { var b = Catalogue.bion(k); int g = grammes(Univers.connue(k).brut()); if (l.size() < 256) l.add(new Reseau.Imprimable(k, b.nom(), g, duree(tete, g), b.mm())); }
        return l;
    }
    private static BlockPos ici(Hote h) { return h instanceof Bloc b ? b.pos : ((Roulant) h).e.blockPosition(); }
    private static List<Reseau.Imprimable> circuits(int[] tete) { List<Reseau.Imprimable> l = new ArrayList<>(); for (String k : Univers.circuits()) { Circuit c = Circuit.de(k); if (l.size() < 256) l.add(new Reseau.Imprimable(k, Catalogue.bion(k).nom(), c.pastilles.size(), duree(tete[2], c), Math.max(c.mm[0], c.mm[1]))); } return l; }
    /** La pièce à faire, dans cette teinte ; un texte : pourquoi non. */
    private static Object travail(ServerPlayer j, String quoi, int teinte) {
        CompoundTag r = new CompoundTag();
        if (quoi.startsWith("plan:")) {
            int i; try { i = Integer.parseInt(quoi.substring(5)); } catch (NumberFormatException e) { return "Choisis une pièce"; } if (i < 0 || i >= j.getInventory().items.size()) return "Choisis une pièce";
            Plan p = Plan.deballer(Etabli.PlanItem.octets(j.getInventory().items.get(i))); if (p == null) return "Ce plan n'est plus dans ton sac"; if (!p.prevoir(j.server, null)) return Plan.ATTENDS; Plan c = p.coque(teinte); String non = Plan.refus(c); if (non == null) non = Plans.plein(j, c); if (non != null) return non;
            r.putString("coque", c.forme()); return new Travail(Plans.inscrire(c, false), (int) Math.ceil(c.plastique()), r);
        }
        if (!Univers.imprimables().contains(quoi)) return "Choisis une pièce"; r.putInt("teinte", teinte); return new Travail(quoi, grammes(Univers.connue(quoi).brut()), r);
    }

    // --- où ça se pose --------------------------------------------------------------------------------------------------------------------
    record Place(BlockPos pos, Pose pose) {}
    private static Object place(Hote h, Catalogue.Bion b) {
        Vec3 n = h.buse(); if (n == null) return h instanceof Roulant ? "Arrête-le sur un tuyau droit et à plat, buse vers le bas" : "La buse doit regarder en bas"; int[] portee = h.portee(); if (portee == null) return h instanceof Roulant ? "Il lui faut ses deux faces tuyau, A et B" : "Rien ne la déplace : monte-la sous un portique";
        ServerLevel l = h.monde(); BlockPos ou = BlockPos.containing(n), pos = null; Posee sous = null;
        for (int k = 0; k <= 2 && pos == null; k++) {
            BlockPos q = ou.below(k); if (!l.isLoaded(q)) return "Le terrain n'est pas chargé"; var s = l.getBlockState(q); double haut = -1e9;
            if (l.getBlockEntity(q) instanceof CadreBE c) { for (Posee o : c.poses()) { var r = Univers.role(o.pose.id()); if (o.pose.cage() || h instanceof Bloc g && g.pos.equals(q) && o.pose.equals(h.tete()) || r != null && r.axes() != null) continue; AABB a = o.pose.boite().move(q); if (n.x >= a.minX && n.x <= a.maxX && n.z >= a.minZ && n.z <= a.maxZ && a.maxY <= n.y + 1e-3 && a.maxY > haut) { haut = a.maxY; sous = o; pos = q; } } }
            else if (!(s.getBlock() instanceof TuyauBlock && k == 0) && !s.getCollisionShape(l, q).isEmpty()) return "Il lui faut un plateau dessous";
        }
        if (pos == null) return "Il lui faut un plateau dessous"; var role = Univers.role(sous.pose.id()); if (role == null || !role.plateau()) return "Il y a déjà quelque chose dessous : " + sous.pose.bion().nom(); if (Rot.tourner(sous.pose.rot(), Direction.UP) != Direction.UP) return "Le plateau est de travers";
        // une plaque s'imprime à plat, jamais debout
        int[] e = b.enMm(); int rot = Rot.de(e[2] * 4 < e[1] ? Direction.UP : Direction.NORTH); int[] d = new int[3], t = new int[3]; for (var a : Direction.Axis.values()) { d[a.ordinal()] = Rot.dim(rot, b.cases(), a); t[a.ordinal()] = Rot.dim(rot, e, a); }
        int haut = sous.pose.max(Direction.Axis.Y); double vide = (n.y - pos.getY()) * 1024 - haut * 16; var X = Direction.Axis.X; var Z = Direction.Axis.Z;
        int lx = Math.min(portee[0], sous.pose.dim(X) * 16), lz = Math.min(portee[1], sous.pose.dim(Z) * 16), ly = (int) vide - 8; if (vide > portee[2] + 8) return "Le plateau est trop bas : " + portee[2] + " mm au plus sous la buse"; if (t[0] > lx || t[2] > lz || t[1] > ly) return "Trop grand : " + lx + " × " + lz + " × " + ly + " mm au plus";
        BlockPos sur = pos; if (haut + d[1] > Pose.N) { if (haut < Pose.N) return "Pas la place au-dessus du plateau"; sur = pos.above(); haut = 0; }
        // au milieu sous la buse, sans dépasser du plateau
        Pose q = new Pose(b.id(), Math.clamp(Math.round((n.x - pos.getX()) * 64 - d[0] / 2.0), sous.pose.min(X), sous.pose.max(X) - d[0]), haut, Math.clamp(Math.round((n.z - pos.getZ()) * 64 - d[2] / 2.0), sous.pose.min(Z), sous.pose.max(Z) - d[2]), rot);
        // une forme qui ne remplit pas ses cases de 16 mm touche quand même le plateau
        if (t[0] % 16 + t[1] % 16 + t[2] % 16 != 0) q = Pose.exacte(b.id(), q.x() * 16 + (d[0] * 16 - t[0]) / 2, haut * 16, q.z() * 16 + (d[2] * 16 - t[2]) / 2, q.rot());
        if (l.getBlockEntity(sur) instanceof CadreBE c) for (Posee o : c.poses()) if (!o.pose.cage() && o.pose.mm(Direction.Axis.Y) == haut * 16 && o.pose.boite().deflate(1e-4).intersects(q.boite())) return "Il y a déjà quelque chose dessous : " + o.pose.bion().nom();
        String non = libre(l, sur, q); return non != null ? non : new Place(sur.immutable(), q);
    }
    private static String libre(ServerLevel l, BlockPos p, Pose q) {
        boolean ok = q.valide() && l.isInWorldBounds(p) && !Deplacement.verrou(l, p) && (l.getBlockEntity(p) instanceof CadreBE c ? c.libre(q) : l.getBlockState(p).canBeReplaced() && l.getFluidState(p).isEmpty());
        return !ok ? "Quelque chose prend la place" : l.getEntitiesOfClass(LivingEntity.class, q.boite().move(p).deflate(1e-3), x -> x.isAlive() && !x.isSpectator()).isEmpty() ? null : "Quelqu'un est sur le plateau";
    }

    // --- travailler ---------------------------------------------------------------------------------------------------------------------------
    /** Ce qui imprime en ce moment. Relu au chargement : c'est la tête qui sait. */
    private static final Map<List<Object>, Hote> ACTIFS = new LinkedHashMap<>();
    private static List<Object> cle(Hote h) { return h instanceof Bloc b ? List.of(b.monde, b.pos, b.tete) : List.of(((Roulant) h).e.getUUID(), h.tete()); }
    static void vider() { ACTIFS.clear(); }
    static boolean occupe(Collection<Posee> l) { for (Posee p : l) if (p.reglage.contains("imp")) return true; return false; }
    static void charge(CadreBE b) { for (Posee p : b.poses()) if (p.reglage.contains("imp")) { Bloc h = new Bloc((ServerLevel) b.getLevel(), b.getBlockPos().immutable(), p.pose); ACTIFS.put(cle(h), h); } }
    static void charge(CubionTuyau e) { for (Posee p : e.contenu()) if (p.reglage.contains("imp")) { Roulant h = new Roulant(e, p.pose); ACTIFS.put(cle(h), h); } }
    static int bobineMax(Posee p) { var r = Univers.role(p.pose.id()); return r == null ? 0 : r.bobine(); }
    static int reste(Posee p) { return p.reglage.contains("g") ? Math.clamp(p.reglage.getInt("g"), 0, bobineMax(p)) : bobineMax(p); }
    static int teinte(CompoundTag r) { return r.contains("teinte") ? r.getInt("teinte") & 0xFFFFFF : -1; }
    private static int couleur(Posee p) { int t = teinte(p.reglage); return t < 0 ? BLANC : t; }
    private static List<Posee> bobines(Hote h) { return h.pieces().stream().filter(p -> bobineMax(p) > 0).limit(16).toList(); }
    private static int watts(Hote h) { int w = 0; for (Posee p : h.pieces()) { var r = Univers.role(p.pose.id()); if (r != null && !r.secteur()) w += r.watts(); } return w; }

    /** null : c'est parti. */
    static String lancer(ServerPlayer j, Hote h, String quoi, int bobine) { return lancer(j, h, quoi, bobine, null, null); }
    static String lancer(ServerPlayer j, Hote h, String quoi, int bobine, Modele m) { return lancer(j, h, quoi, bobine, m, null); }
    static String lancer(ServerPlayer j, Hote h, String quoi, int bobine, Modele m, Trace d) {
        Posee t = h.posee(); var role = t == null ? null : Univers.role(t.pose.id()); if (role == null || role.tete() == null) return "Il lui faut une tête"; if (occupe(List.of(t))) return "Elle travaille déjà"; if (h instanceof Bloc k && Chaine.tient(k.monde, k.pos, k.tete)) return "Elle travaille pour la ligne"; if (role.fraise()) return tailler(j, h, t, quoi, d);
        var l = bobines(h); if (l.isEmpty()) return "Il lui faut une bobine"; Posee b = l.get(Math.clamp(bobine, 0, l.size() - 1)); String non = h.courant(watts(h)); if (non != null) return non;
        if (m == null && quoi.startsWith("scan:")) { for (var x : Scan.pres(h.monde(), ici(h))) if (x.cle().equals(quoi)) m = x.modele(); if (m == null) return "Ce scanner n'est plus là"; }
        Travail tr; Univers.Def neuve = null;
        if (m == null) { Object w = travail(j, quoi, couleur(b)); if (w instanceof String s) return s; tr = (Travail) w; }
        else { non = m.refus(); if (non == null) non = Modele.plein(j, m); if (non != null) return non; CompoundTag r = new CompoundTag(); r.putInt("teinte", couleur(b)); tr = new Travail(Modele.id(m), m.grammes(), r); }
         if (reste(b) < tr.grammes) return "Il faut " + tr.grammes + " g de filament, il en reste " + reste(b);
        // un fichier du joueur : cette forme n'est gardée que si elle part vraiment
        if (m != null && Univers.connue(tr.id) == null) { com.google.gson.JsonObject o = new com.google.gson.JsonObject(); o.add("modele", m.json(Plan.propre(j.getScoreboardName(), 32))); try { neuve = Univers.def(tr.id, o); } catch (IllegalStateException e) { return "Modèle refusé"; } Univers.apprendre(tr.id, neuve); }
        Object ou = place(h, Catalogue.bion(tr.id)); if (ou instanceof String s) { if (neuve != null) Univers.oublier(tr.id); return s; } Place p = (Place) ou; if (neuve != null) { Plans.ecrire(tr.id, neuve); Plans.dire(tr.id, neuve); }
        CompoundTag i = new CompoundTag(); i.putString("id", tr.id); i.put("r", tr.reglage); i.putInt("g", tr.grammes); i.putInt("teinte", couleur(b)); i.putInt("duree", duree(role.tete(), tr.grammes)); i.putInt("fait", 0); i.putLong("t", h.monde().getGameTime()); i.putString("mot", ""); i.putLong("pos", p.pos.asLong()); i.put("piece", new Posee(p.pose).ecrire());
        b.reglage.putInt("teinte", couleur(b)); b.reglage.putInt("g", reste(b) - tr.grammes); t.reglage.put("imp", i); h.debut(true); h.redire(); if (h instanceof Bloc) for (var n : ((Bloc) h).relies()) if (n.p() == b) n.be().rafraichir(); ACTIFS.put(cle(h), h);
        Vec3 v = h.buse(); if (v != null) h.monde().playSound(null, v.x, v.y, v.z, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, .25f, 1.9f); Progres.fait(j, "imprimer"); return null;
    }
    // --- tailler un circuit dans une plaque de cuivre : une fraise à la place de la buse --------------------------------------------------
    static int duree(int msParMm, Circuit c) { return Math.clamp(FIXE / 2 + (long) (c.longueur() * msParMm / 50), FIXE, LONG_MAX); }
    /** La plaque de cuivre sous la fraise ; un texte : pourquoi non. */
    private static Object plaque(Bloc h) {
        Vec3 n = h.buse(); if (n == null) return "La fraise doit regarder en bas"; int[] portee = h.portee(); if (portee == null) return "Rien ne la déplace : monte-la sous un portique"; ServerLevel l = h.monde();
        for (int k = 0; k <= 2; k++) {
            BlockPos q = BlockPos.containing(n).below(k); if (!l.isLoaded(q)) return "Le terrain n'est pas chargé"; Posee m = null; double haut = -1e9;
            if (l.getBlockEntity(q) instanceof CadreBE c) { for (Posee o : c.poses()) { var r = Univers.role(o.pose.id()); if (o.pose.cage() || h.pos.equals(q) && o.pose.equals(h.tete) || r != null && r.axes() != null) continue; AABB a = o.pose.boite().move(q); if (n.x >= a.minX && n.x <= a.maxX && n.z >= a.minZ && n.z <= a.maxZ && a.maxY <= n.y + 1e-3 && a.maxY > haut) { haut = a.maxY; m = o; } } }
            else if (!l.getBlockState(q).getCollisionShape(l, q).isEmpty()) break;
            if (m == null) continue; var r = Univers.role(m.pose.id()); if (r == null || !r.cuivre()) return r != null && r.plateau() ? "Pose une plaque de cuivre sur le plateau" : "Il y a déjà quelque chose dessous : " + m.pose.bion().nom(); if (Rot.tourner(m.pose.rot(), Direction.UP) != Direction.UP) return "La plaque est de travers"; if ((n.y - haut) * 1024 > portee[2] + 8) return "La plaque est trop bas : " + portee[2] + " mm au plus sous la fraise";
            return new CadreBE.Noeud((CadreBE) l.getBlockEntity(q), m);
        }
        return "Il lui faut une plaque de cuivre dessous";
    }
    /** d : le dessin d'un joueur ; il n'est gardé que s'il part vraiment. */
    private static String tailler(ServerPlayer j, Hote h, Posee t, String cle, Trace d) {
        String quoi = cle; Circuit neuf = null; if (d != null) { String non = d.refus(); if (non == null) non = Trace.plein(j, d); if (non != null) return non; quoi = Trace.id(d); try { neuf = Circuit.lire(d.pcb()); } catch (IllegalStateException e) { return "Circuit illisible"; } }
        if (!(h instanceof Bloc b)) return "Une fraise veut un portique bien rigide, pas des câbles"; Circuit c = neuf != null ? neuf : Univers.circuits().contains(quoi) ? Circuit.de(quoi) : null; if (c == null) return "Choisis un circuit"; String non = h.courant(watts(h)); if (non != null) return non; Object o = plaque(b); if (o instanceof String s) return s; var n = (CadreBE.Noeud) o; Pose p = n.p().pose; int[] portee = h.portee();
        int x = p.mmMax(Direction.Axis.X) - p.mm(Direction.Axis.X), z = p.mmMax(Direction.Axis.Z) - p.mm(Direction.Axis.Z); if (c.mm[0] > Math.min(x, portee[0]) || c.mm[1] > Math.min(z, portee[1])) return "Trop grand pour cette plaque : " + c.mm[0] + " × " + c.mm[1] + " mm";
        if (d != null) try { com.google.gson.JsonObject dessin = d.json(); dessin.addProperty("auteur", Plan.propre(j.getScoreboardName(), 32)); Univers.tracer(quoi, dessin, true); } catch (IllegalStateException e) { return d.importe != null ? "Ce fichier est trop détaillé" : "Circuit refusé"; }
        Pose q = Pose.exacte(quoi, p.mm(Direction.Axis.X) + (x - c.mm[0]) / 2, p.mm(Direction.Axis.Y), p.mm(Direction.Axis.Z) + (z - c.mm[1]) / 2, Rot.de(Direction.NORTH)); CompoundTag i = new CompoundTag(); i.putBoolean("fraise", true); i.putString("id", quoi); i.putInt("teinte", -1); i.putInt("duree", duree(Univers.role(t.pose.id()).tete()[2], c)); i.putInt("fait", 0); i.putLong("t", h.monde().getGameTime()); i.putString("mot", ""); i.putLong("pos", n.be().getBlockPos().asLong()); i.put("piece", new Posee(q).ecrire()); i.put("plaque", new Posee(p).ecrire());
        t.reglage.put("imp", i); h.debut(true); h.redire(); ACTIFS.put(cle(h), h); Vec3 v = h.buse(); h.monde().playSound(null, v.x, v.y, v.z, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, .25f, 1.7f); return null;
    }
    private static Posee plaque(Hote h, CompoundTag i) { BlockPos p = BlockPos.of(i.getLong("pos")); Posee q = Posee.lire(i.getCompound("plaque")); return q != null && h.monde().isLoaded(p) && h.monde().getBlockEntity(p) instanceof CadreBE c ? c.trouver(q.pose) : null; }
    static int fait(CompoundTag i, long t) { long d = i.getLong("t"); return (int) Math.clamp(i.getInt("fait") + (d < 0 ? 0 : t - d), 0, i.getInt("duree")); }
    /** On l'arrête : ce qui n'a pas servi retourne sur la bobine de la même teinte, ce qui est sorti est perdu. */
    static void arreter(Hote h) {
        Posee t = h.posee(); ACTIFS.remove(cle(h)); if (t == null || !t.reglage.contains("imp")) return; CompoundTag i = t.reglage.getCompound("imp"); int g = i.getInt("g"), rend = (int) ((long) g * (i.getInt("duree") - fait(i, h.monde().getGameTime())) / Math.max(1, i.getInt("duree")));
        for (Posee b : bobines(h)) if (couleur(b) == i.getInt("teinte") && reste(b) + rend <= bobineMax(b)) { b.reglage.putInt("g", reste(b) + rend); break; } finir(h, t);
    }
    private static void finir(Hote h, Posee t) { ACTIFS.remove(cle(h)); t.reglage.remove("imp"); h.debut(false); h.redire(); }
    /** Avant d'enlever une pièce qui imprime. */
    static void avant(CadreBE b, Posee p) { if (p != null && p.reglage.contains("imp") && b.getLevel() instanceof ServerLevel l) arreter(new Bloc(l, b.getBlockPos().immutable(), p.pose)); }
    static void avant(CubionTuyau e) { for (Posee p : List.copyOf(e.contenu())) if (p.reglage.contains("imp")) arreter(new Roulant(e, p.pose)); }

    /** Une fois par seconde, seulement pour celles qui travaillent : a-t-elle encore tout ? A-t-elle fini ? */
    static void tour(MinecraftServer s) {
        if (ACTIFS.isEmpty()) return; boolean seconde = s.getTickCount() % 20 == 0;
        for (var e : List.copyOf(ACTIFS.entrySet())) {
            Hote h = e.getValue(); if (h instanceof Bloc b && !b.monde.isLoaded(b.pos) || !h.charge()) { if (h instanceof Roulant) ACTIFS.remove(e.getKey()); continue; }
            if (!seconde && s.getTickCount() % 5 != 0) continue; Posee t = h.posee(); if (t == null || !t.reglage.contains("imp")) { ACTIFS.remove(e.getKey()); continue; }
            CompoundTag i = t.reglage.getCompound("imp"); long now = h.monde().getGameTime(); int f = fait(i, now); boolean fini = f >= i.getInt("duree"); if (!seconde && !fini) continue;
            String non = manque(h, i); boolean marche = i.getLong("t") >= 0;
            if (non != null) { if (marche || !non.equals(i.getString("mot"))) { i.putInt("fait", f); i.putLong("t", -1); i.putString("mot", non); h.redire(); } continue; }
            if (!marche) { i.putLong("t", now); i.putString("mot", ""); h.redire(); continue; }
            if (fini) sortir(h, t, i);
        }
    }
    private static String manque(Hote h, CompoundTag i) {
        if (h.portee() == null) return h instanceof Roulant ? "Il lui faut ses deux faces tuyau" : "Son portique est parti"; String non = h.courant(watts(h)); if (non != null) return non; if (i.getBoolean("fraise")) return h.monde().isLoaded(BlockPos.of(i.getLong("pos"))) ? plaque(h, i) == null ? "Sa plaque est partie" : null : "Le terrain n'est pas chargé"; boolean b = false; for (Posee p : bobines(h)) b |= couleur(p) == i.getInt("teinte"); if (!b) return "Sa bobine est partie";
        BlockPos p = BlockPos.of(i.getLong("pos")); Posee q = Posee.lire(i.getCompound("piece")); if (q == null) return "Pièce inconnue ici"; ServerLevel l = h.monde(); if (!l.isLoaded(p)) return "Le terrain n'est pas chargé"; non = libre(l, p, q.pose); if (non != null) return non;
        BlockPos sous = q.pose.y() == 0 ? p.below() : p; int haut = q.pose.y() == 0 ? Pose.N : q.pose.y(); if (l.getBlockEntity(sous) instanceof CadreBE c) for (Posee o : c.poses()) { var r = Univers.role(o.pose.id()); if (r != null && r.plateau() && o.pose.max(Direction.Axis.Y) == haut && o.pose.min(Direction.Axis.X) <= q.pose.x() && o.pose.min(Direction.Axis.Z) <= q.pose.z() && o.pose.max(Direction.Axis.X) >= q.pose.max(Direction.Axis.X) && o.pose.max(Direction.Axis.Z) >= q.pose.max(Direction.Axis.Z)) return null; }
        return "Son plateau est parti";
    }
    private static void sortir(Hote h, Posee t, CompoundTag i) {
        ServerLevel l = h.monde(); BlockPos p = BlockPos.of(i.getLong("pos")); Pose q = Posee.lire(i.getCompound("piece")).pose; if (!(l.getBlockEntity(p) instanceof CadreBE)) l.setBlock(p, Registre.CADRE.get().defaultBlockState(), 11);
        CompoundTag r = new CompoundTag(); r.put("r", i.getCompound("r").copy()); if (i.getBoolean("fraise")) { Posee o = plaque(h, i); if (o == null || !((CadreBE) l.getBlockEntity(p)).remplacer(o, q)) return; finir(h, t); } else if (!(l.getBlockEntity(p) instanceof CadreBE c) || !c.ajouter(q, CustomData.of(r))) return; else finir(h, t);
        Vec3 v = q.boite().getCenter().add(Vec3.atLowerCornerOf(p)); l.playSound(null, v.x, v.y, v.z, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, .6f, 1.4f);
        if (h instanceof Bloc b && b.be() != null) b.be().impulsion(b.be().trouver(b.tete), 20);   // finie : son cubion s'allume, de quoi enchaîner
    }

    // --- son écran ---------------------------------------------------------------------------------------------------------------------------
    /** La tête la plus proche de ce qu'on a touché. */
    private static Hote trouver(CadreBE b, Posee v) {
        Hote m = null; double dm = 1e9; Vec3 a = v.pose.boite().getCenter().add(Vec3.atLowerCornerOf(b.getBlockPos()));
        for (var n : b.relies(v)) { var r = Univers.role(n.p().pose.id()); if (r == null || r.tete() == null) continue; double d = n.p().pose.boite().getCenter().add(Vec3.atLowerCornerOf(n.be().getBlockPos())).distanceTo(a); if (d < dm) { dm = d; m = new Bloc((ServerLevel) b.getLevel(), n.be().getBlockPos().immutable(), n.p().pose); } } return m;
    }
    /** Faux : rien ici n'imprime. */
    static boolean ouvrir(ServerPlayer j, CadreBE b, Posee v) { Hote h = trouver(b, v); if (h == null) return false; montrer(j, h, "", true); return true; }
    /** Un clic sur le plateau, c'est vouloir imprimer : l'écran de la machine qui travaille au-dessus. Faux : ce plateau n'est à aucune. */
    static boolean dessus(ServerPlayer j, CadreBE b, Posee v) {
        if (ouvrir(j, b, v)) return true; AABB a = v.pose.boite().move(b.getBlockPos()); CubionTuyau m = null; Posee tete = null;
        for (CubionTuyau e : b.getLevel().getEntitiesOfClass(CubionTuyau.class, a.expandTowards(0, 3, 0).inflate(1, 0, 1))) for (Posee p : e.contenu()) { var r = Univers.role(p.pose.id()); if (r != null && r.tete() != null && (m == null || e.distanceToSqr(a.getCenter()) < m.distanceToSqr(a.getCenter()))) { m = e; tete = p; } }
        if (m == null) return false; montrer(j, new Roulant(m, tete.pose), "", true); return true;
    }
    private static void montrer(ServerPlayer j, Hote h, String mot, boolean ouvre) {
        Posee t = h.posee(); if (t == null || !j.connection.hasChannel(Reseau.ImprimanteVu.T)) return; int[] tete = Univers.role(t.pose.id()).tete(); CompoundTag i = t.reglage.getCompound("imp"); boolean on = !i.isEmpty(); List<Integer> b = new ArrayList<>(); for (Posee p : bobines(h)) { b.add(couleur(p)); b.add(reste(p)); }
        boolean fraise = tete[3] == 1; String manque = on ? i.getString("mot") : fraise ? !(h instanceof Bloc k) ? "Une fraise veut un portique bien rigide" : plaque(k) instanceof String s ? s : Objects.requireNonNullElse(h.courant(watts(h)), "") : h.portee() == null ? h instanceof Roulant ? "Il lui faut ses deux faces tuyau, A et B" : "Rien ne la déplace : monte-la sous un portique" : b.isEmpty() ? "Il lui faut une bobine" : Objects.requireNonNullElse(h.courant(watts(h)), "");
        PacketDistributor.sendToPlayer(j, new Reseau.ImprimanteVu(ouvre, h instanceof Roulant r ? r.e.getId() : -1, h instanceof Bloc k ? k.pos : BlockPos.ZERO, h.tete(), ouvre ? fraise ? circuits(tete) : liste(j, h, tete) : List.of(), b, on ? Catalogue.bion(i.getString("id")) == null ? i.getString("id") : Catalogue.bion(i.getString("id")).nom() : "", on ? fait(i, h.monde().getGameTime()) : 0, on ? i.getInt("duree") : 0, manque, mot, fraise ? 0 : tete[2]));
    }
    /** quoi : 0 relire, 1 imprimer, 2 arrêter, 3 ouvrir. */
    static void geste(ServerPlayer j, Reseau.ImprimanteGeste g) {
        Hote h; if (j.isSpectator() || !j.mayBuild()) return; var l = j.serverLevel();
        if (g.entite() >= 0) { if (!(l.getEntity(g.entite()) instanceof CubionTuyau e) || j.distanceToSqr(e) > 400) return; Posee t = null; for (Posee p : e.contenu()) { var r = Univers.role(p.pose.id()); if (r != null && r.tete() != null) { t = p; break; } } if (t == null) return; h = new Roulant(e, t.pose); }
        else { if (!l.isLoaded(g.pos()) || !j.canInteractWithBlock(g.pos(), 4) || !l.mayInteract(j, g.pos()) || !(l.getBlockEntity(g.pos()) instanceof CadreBE b) || b.trouver(g.tete()) == null) return; var r = Univers.role(g.tete().id()); if (r == null || r.tete() == null) return; h = new Bloc(l, g.pos().immutable(), g.tete()); }
        String mot = ""; if (g.quoi() == 1) mot = Objects.requireNonNullElse(lancer(j, h, g.cle(), g.bobine(), g.modele(), g.trace().length == 0 ? null : Trace.deballer(g.trace())), ""); else if (g.quoi() == 2) arreter(h); montrer(j, h, mot, g.quoi() == 3);
    }
    private Imprimante() {}
}
