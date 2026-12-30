package nexus;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.client.model.data.*;

/**
 * Tous les bions d'un bloc (1024 mm), dans UN seul bloc spécial. Il ne tourne jamais tout seul (aucun « ticker ») :
 * il se réveille sur un événement (bruit, badge, radio) et s'éteint par un rendez-vous programmé.
 */
public class CadreBE extends BlockEntity implements GameEventListener.Provider<CadreBE.Oreille> {
    public static final ModelProperty<List<Vu>> VUS = new ModelProperty<>();
    /** Ce que le décor dessine. */
    public record Vu(Pose pose, boolean on, CompoundTag reglage, Connecteur.Vus clips) {}
    /** Bornes : par bloc, et ce qu'un signal traverse d'un coup. Un mur géant ne coûte jamais cher. */
    static final int POSES_MAX = 768, GROUPES_MAX = 256;
    private final List<Posee> poses = new ArrayList<>();
    private List<List<Posee>> groupes;
    private VoxelShape vue, pleine;
    private final Oreille oreille = new Oreille(this);
    /** Ce que les bions inventés d'ici écoutent : 1 un bruit, 2 une secousse, 4 il y a un micro, 8 un gyroscope, 16 une radio ; -1 : à relire. */
    private int ecoute = -1; /** Ce que la chaleur d'ici fait à ses pièces, la dernière fois (Chaleur). */ int chaleur;
    int ecoute() { if (ecoute < 0) { int e = 0; for (Posee p : poses) { if (Monture.mou(p)) e |= 32; var b = Programme.de(p.pose.id()); if (b != null) e |= (b.a(Programme.Sorte.SON) ? 1 : 0) | (b.a(Programme.Sorte.SECOUSSE) ? 2 : 0) | (b.micro() ? 4 : 0) | (b.gyro() ? 8 : 0) | (b.radio() ? 16 : 0); } ecoute = e; } return ecoute; }

    public CadreBE(BlockPos p, BlockState s) { super(Registre.CADRE_BE.get(), p, s); plein(); }
    /** Le cadre d'un portail : toute la place est prise, par lui. */
    public boolean portail() { return getBlockState().getBlock() instanceof AnneauBlock; }
    private void plein() { if (portail() && poses.isEmpty()) poses.add(new Posee(new Pose(Catalogue.CADRE, 0, 0, 0, Rot.de(Direction.NORTH)))); }

    public List<Posee> poses() { return Collections.unmodifiableList(poses); }
    public boolean vide() { return poses.isEmpty(); }
    public boolean a(String id) { for (Posee p : poses) if (p.pose.id().equals(id)) return true; return false; }
    public boolean libre(Pose p) {
        if (!p.valide() || poses.size() >= POSES_MAX) return false;
        for (Posee o : poses) if (o.pose.gene(p)) return false;
        return true;
    }
    /** Pose un objet et ce qu'il contient, ou rien du tout. */
    public boolean ajouter(Pose p, CustomData d) {
        return ajouter(Paquet.ouvrir(p, d));
    }
    /** Ces pièces d'un coup, ou aucune : à l'appelant de savoir qu'elles ne se gênent pas entre elles. */
    boolean ajouter(List<Posee> l) {
        for (Posee q : l) if (!libre(q.pose)) return false;
        if (poses.size() + l.size() > POSES_MAX) return false;
        if (level instanceof ServerLevel) Affiche.poser(this, l); poses.addAll(l); alimenter(l); change(); Affiche.contact(this, l);
        if (level instanceof ServerLevel s && Radio.concerne(this)) Radio.entrer(s, worldPosition);
        return true;
    }
    public boolean ajouter(Pose p) { return ajouter(p, CustomData.EMPTY); }
    /** Le bion touché à cet endroit (coordonnées dans le bloc), le plus petit si plusieurs se touchent, ou null. */
    public Posee vise(Vec3 v, boolean cagesPleines) {
        Posee mieux = null; double dm = 1e-4;
        for (Posee p : poses) {
            double d = 1;
            if (p.pose.cage() && !(cagesPleines && pleine(p.pose))) for (int[] b : Forme.vues(p.pose)) d = Math.min(d, new AABB(b[0] / 128.0, b[1] / 128.0, b[2] / 128.0, b[3] / 128.0, b[4] / 128.0, b[5] / 128.0).distanceToSqr(v));
            else d = p.pose.boite().distanceToSqr(v);
            if (d < dm - 1e-9 || mieux != null && Math.abs(d - dm) <= 1e-9 && p.pose.volume() < mieux.pose.volume()) { dm = d; mieux = p; }
        }
        return mieux;
    }
    /** Un vêtement se vise toujours par sa vraie forme : ses bions se clipsent dehors, sur le tissu. */ private static boolean pleine(Pose p) { return p.bion() == null || p.bion().accueil() < Tenue.ACCUEIL; }
    Posee trouver(Borne b) { for (Posee o : poses) if (Borne.de(b.pos(), o.pose).equals(b)) return o; return null; }
    public Posee trouver(Pose p) { for (Posee o : poses) if (o.pose.equals(p)) return o; return null; }
    /** Reprend une pose. Une cage part avec tout ce qu'elle contient. */
    public ItemStack retirer(Posee p) {
        if (p == null || !poses.contains(p) || portail()) return ItemStack.EMPTY; Portail.effacer(p); Valeurs.effacer(p.reglage);
        var dock = surDock(p); List<Posee> dedans = dedans(p); if (level instanceof ServerLevel) { Machines.sortir(this, p); for (Posee o : dedans) Machines.sortir(this, o); }
        if (level instanceof ServerLevel) Ordi.emporter(this, p); ItemStack s = Paquet.fermer(p, dedans);
        poses.remove(p); poses.removeAll(dedans); debrancher(dock);
        if (level instanceof ServerLevel l && !Radio.concerne(this)) Radio.sortir(l, worldPosition);
        change();
        return s;
    }
    /** Une seule pièce : ce qui est autour ou dedans ne bouge pas. */
    ItemStack retirerSeule(Posee p) {
        if (p == null || !poses.contains(p) || portail()) return ItemStack.EMPTY; Portail.effacer(p); Valeurs.effacer(p.reglage); var dock = surDock(p); if (level instanceof ServerLevel) Machines.sortir(this, p); poses.remove(p); debrancher(dock); ItemStack s = Paquet.fermer(p, List.of());
        if (level instanceof ServerLevel l && !Radio.concerne(this)) Radio.sortir(l, worldPosition); change(); return s;
    }
    /** Cette pièce en devient une autre, dans la même place : le circuit sort de sa plaque. */
    boolean remplacer(Posee p, Pose q) { if (!poses.contains(p) || !q.valide()) return false; for (Posee o : poses) if (o != p && o.pose.gene(q)) return false; Posee n = new Posee(q); n.ancien = p.ancien; n.mixte = p.mixte; poses.set(poses.indexOf(p), n); change(); return true; }
    /** Elle s'ouvre ou se ferme : même place, même contenu, mêmes réglages, une autre forme. Faux : il n'y a pas la place. */
    boolean transformer(Posee p, String id) {
        if (!poses.contains(p) || p.pose.montee()) return false; Pose q = new Pose(id, p.pose.x(), p.pose.y(), p.pose.z(), p.pose.rot()); if (q.bion() == null || !q.valide()) return false; var d = Montage.portees(poses, p); AABB z = q.boite().deflate(1e-3);
        for (Posee o : poses) if (o != p && !d.contains(o) && o.pose.boite().intersects(z) && !p.pose.boite().deflate(1e-3).intersects(o.pose.boite())) return false;
        Posee n = new Posee(q, p.reglage); n.on = p.on; n.bascule = p.bascule; n.ancien = p.ancien; n.mixte = p.mixte; poses.set(poses.indexOf(p), n); change(); return true;
    }
    /** Une pièce posée tourne d'un quart de tour, en gardant ce qu'elle fait : elle reste clipsée, et tout ce qu'elle relie est recalculé. */
    boolean tourner(Posee p, Direction vise, boolean plus) {
        if (!poses.contains(p) || portail() || p.pose.cage() || Etabli.prototype(p.pose.id()) || p.reglage.contains("imp") || p.reglage.contains("bra") || p.reglage.contains("bouge")) return false;
        boolean vissee = p.pose.montee() && Montage.prevue(poses.stream().filter(o -> o != p).toList(), p.pose); Pose q = Connecteur.quart(this, p, vise, plus); if (q == null || !Borne.de(worldPosition, q).equals(Borne.de(worldPosition, p.pose))) return false;
        for (Posee o : poses) if (o != p && (o.pose.gene(q) || Connecteur.mord(q, o.pose) && !Connecteur.mord(p.pose, o.pose))) return false; if (vissee && !Montage.prevue(poses.stream().filter(o -> o != p).toList(), q)) return false;
        for (Posee o : poses) if (o != p && o.pose.cage() && o.pose.contient(p.pose) && !o.pose.contient(q)) return false;
        var dock = surDock(p); Posee n = new Posee(q, p.reglage); n.on = p.on; n.jusqua = p.jusqua; n.vue = p.vue; n.ancien = p.ancien; n.mixte = p.mixte; poses.set(poses.indexOf(p), n); debrancher(dock); alimenter(List.of(n)); change(); return true;
    }
    /** Un cubion et tout ce qu'il tient tournent d'un quart sur eux-mêmes, avec leur énergie. Faux : quelque chose gêne, ou un câble le retient. */
    boolean pivoter(List<Posee> g, Pose cage) {
        if (!(level instanceof ServerLevel l) || portail()) return false; Courant c = Courant.de(l); for (Posee p : g) { var n = c.noeud(Borne.de(worldPosition, p.pose)); if (n != null && !n.cables.isEmpty() || p.reglage.contains("imp") || p.reglage.contains("bra")) return false; }
        int[] mm = {cage.dim(Direction.Axis.X) * 16, cage.dim(Direction.Axis.Y) * 16, cage.dim(Direction.Axis.Z) * 16}; List<Pose> q = new ArrayList<>();
        for (Posee p : g) { Pose n = Rot.tourner(p.pose.bouger(-cage.x(), -cage.y(), -cage.z()), Rot.de(Direction.EAST), mm, mm).bouger(cage.x(), cage.y(), cage.z()); if (!n.valide()) return false; for (Posee o : poses) if (!g.contains(o) && o.pose.gene(n)) return false; q.add(n); }
        for (Posee p : g) Machines.sortir(this, p); for (int i = 0; i < g.size(); i++) { Posee p = g.get(i), n = new Posee(q.get(i), p.reglage); n.on = p.on; n.bascule = p.bascule; n.jusqua = p.jusqua; n.vue = p.vue; n.ancien = p.ancien; n.mixte = p.mixte; n.recu = p.recu; poses.set(poses.indexOf(p), n); }
        l.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.COPPER_TRAPDOOR_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, .5f, .7f); change(); return true;
    }
    /** Deux demi-frames qui se touchent deviennent un cubion ; ce qui est monté dessus reste en place. */
    void fondre(Pose p) {
        Posee a = trouver(p); if (a == null) return;
        for (Posee o : poses) if (o != a) { Pose f = Montage.fondre(o.pose, p); if (f != null) { poses.remove(a); poses.remove(o); poses.add(0, new Posee(f, Montage.marier(o.reglage, a.reglage))); change(); return; } }
    }
    /** L'inverse : une frame vide se sépare. Rend la moitié enlevée, ou rien s'il reste des pièces dedans. */
    ItemStack separer(Posee p) {
        var m = Montage.moitie(p.pose.id()); if (m == null || !poses.contains(p) || !dedans(p).isEmpty()) return ItemStack.EMPTY;
        poses.remove(p); poses.add(new Posee(new Pose(m.id(), p.pose.x(), p.pose.y(), p.pose.z(), Rot.de(Direction.NORTH)), Montage.separer(p.reglage, true))); change(); return Paquet.fermer(new Posee(new Pose(m.id(), 0, 0, 0, Rot.de(Direction.NORTH)), Montage.separer(p.reglage, false)), List.of());
    }
    private List<Posee> dedans(Posee c) { return Montage.portees(poses, c); }
    public static ItemStack objet(String id) {
        if (Ensembles.est(id)) return Ensembles.objet(id); if (Etabli.prototype(id)) return ItemStack.EMPTY; if (id.indexOf(':') >= 0) { ItemStack s = new ItemStack(Registre.PIECE.get()); s.set(Registre.ID_PIECE.get(), id); return s; }
        return new ItemStack(BuiltInRegistries.ITEM.get(Registre.id(id))); }
    public List<ItemStack> tout() {
        List<ItemStack> l = new ArrayList<>(); Set<Posee> faits = new HashSet<>(); if (level instanceof ServerLevel) for (Posee p : poses) Machines.noter(this, p);
        for (Posee p : poses) if (p.pose.cage()) { var d = dedans(p); faits.add(p); faits.addAll(d); l.add(Paquet.fermer(p, d)); }
        for (Posee p : poses) if (!faits.contains(p)) l.add(Paquet.fermer(p, List.of()));
        return l;
    }
    void change() {
        vue = pleine = null; groupes = null; ecoute = -1; setChanged();
        if (level != null && !level.isClientSide) { Machines.change(this); Liaison.noter(this); Ordi.change(this); Cerveau.noter(this); Affiche.noter(this); if (level instanceof ServerLevel s) { Capteurs.entrer(s, this); Commandes.entrer(s, this); Rayon.entrer(s, this); Robot.entrer(s, this); Valeurs.change(s, worldPosition); } if (vide()) level.removeBlock(worldPosition, false); else rafraichir(); }
    }

    // --- le signal : il suit les connecteurs (Connecteur.lies), d'un bion à l'autre et d'un bloc à l'autre --------------------------
    public record Noeud(CadreBE be, Posee p) {}
    private List<List<Posee>> groupes() {
        if (groupes != null) return groupes;
        List<List<Posee>> g = new ArrayList<>(); List<Posee> reste = new LinkedList<>(poses);
        while (!reste.isEmpty()) {
            List<Posee> l = new ArrayList<>(List.of(reste.remove(0)));
            for (int i = 0; i < l.size(); i++) { Posee a = l.get(i); a.groupe = g.size(); for (var it = reste.iterator(); it.hasNext(); ) { Posee b = it.next(); if (Connecteur.lies(a, b, null)) { l.add(b); it.remove(); } } }
            g.add(l);
        }
        return groupes = g;
    }
    /** Tout ce qui est relié à cette pose, dans ce bloc et dans les voisins. */
    public List<Noeud> relies(Posee de) {
        record G(CadreBE be, int n) {}
        groupes(); Set<G> vus = new LinkedHashSet<>(); Deque<G> file = new ArrayDeque<>(); List<Noeud> l = new ArrayList<>();
        G g0 = new G(this, de.groupe); vus.add(g0); file.add(g0);
        while (!file.isEmpty()) {
            G g = file.poll();
            for (Posee a : g.be.groupes().get(g.n)) {
                l.add(new Noeud(g.be, a));
                for (Direction d : Direction.values()) {
                    if (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? a.pose.max(d.getAxis()) != Pose.N : a.pose.min(d.getAxis()) != 0) continue;
                    BlockPos p = g.be.worldPosition.relative(d);
                    if (vus.size() >= GROUPES_MAX || !level.isLoaded(p) || !(level.getBlockEntity(p) instanceof CadreBE v)) continue;
                    v.groupes();
                    for (Posee b : v.poses) if (Connecteur.lies(a, b, d)) { G h = new G(v, b.groupe); if (vus.add(h)) file.add(h); }
                }
            }
        }
        return l;
    }
    static boolean contient(List<Noeud> l, String id) { for (Noeud n : l) if (n.p.pose.id().equals(id)) return true; return false; }
    public boolean actif() { for (Posee p : poses) if (p.on && signale(p)) return true; return false; }
    /** Allumée, donne-t-elle un signal ? Une lampe ou une batterie sous tension, non ; un relais, oui. */
    private static boolean signale(Posee p) { var r = Univers.role(p.pose.id()); return Affiche.de(p.pose) == null && !Son.lecteur(p.pose) && (r == null || !r.voyant() || r.redstone()); }
    /** Les câbles à dessiner d'ici : de quel bion, vers quoi. Vient de Courant, jamais sauvegardé. */
    public record Cable(int de, ElecBE.Lien vers) {}
    public List<Cable> cables = List.of();
    /** Il vient d'arriver ici (Robot) : d'où, en blocs, ou d'un quart de tour ; en combien de tours. suit : il bougeait déjà. Jamais sauvé, seulement montré. */
    public record Va(long t0, int duree, int dx, int dy, int dz, int quart, boolean suit, /** Il flotte : tout droit, sans marche. */ boolean vole, /** Ce dont il se décale dans son bloc, en cases. */ int ox, int oy, int oz) {}
    public Va va; /** Chez le joueur : le trajet est fini. */ public boolean arrive;
    /** Il a des roues, des pattes ou des propulseurs : c'est Robots qui le dessine, jamais le décor. */ public boolean roule() { for (Posee p : poses) if (p.pose.bion() != null && (p.pose.bion().accueil() == 7 || p.pose.bion().accueil() == 8 || p.pose.bion().accueil() == 10 || p.pose.bion().accueil() == 15)) return true; return false; }
    /** Toutes ses pièces d'un coup (Robot) : à l'appelant de savoir qu'elles tiennent ensemble. */
    void changer(List<Posee> l) { List<Posee> n = List.copyOf(l); poses.clear(); poses.addAll(n); change(); }
    /** Le courant a pu changer : ce qui s'allume avec lui, et les câbles. */
    void courant() {
        if (!(level instanceof ServerLevel l)) return; Automate.reveiller(this); List<Cable> k = new ArrayList<>(); Courant c = Courant.de(l); for (Borne b : c.ici(worldPosition)) { var n = c.noeud(b); if (n.genre == Courant.Genre.CADRE) for (var v : c.liens(n)) if (v.genre() == Courant.Genre.CADRE) k.add(new Cable(b.n(), v)); }
        boolean un = !k.equals(cables); cables = List.copyOf(k); if (!un) for (Posee p : poses) { var r = Univers.role(p.pose.id()); if (r != null && r.voyant() && Machines.vif(this, p, r) != p.on) { un = true; break; } } if (un) rafraichir();
    }
    /** Allume cette pose et tout ce qui la touche pendant `ticks`. */
    public void impulsion(Posee p, int ticks) { if (level instanceof ServerLevel s) { var l = relies(p); allumer(l, ticks); Radio.emettre(s, l, ticks); Liaison.partir(l, null, ticks); } }
    public void impulsion(Predicate<Posee> qui, int ticks) {
        Set<Posee> faits = new HashSet<>();
        for (Posee p : List.copyOf(poses)) if (!faits.contains(p) && qui.test(p)) { for (Noeud n : relies(p)) faits.add(n.p); impulsion(p, ticks); }
    }
    public void basculer(Posee de) { basculerVers(de, !de.bascule); }
    void basculerVers(Posee de, boolean v) {
        var l = relies(de); boolean commande = !de.pose.id().equals("dock") && !de.pose.id().equals("bion_lumiere") && de.pose.bion().leds() == 0; tenir(l, v, commande); if (level instanceof ServerLevel) Liaison.partir(l, v, 0);
    }
    /** Tout ça s'allume ou s'éteint, et y reste. */
    static void tenir(List<Noeud> l, boolean v) { tenir(l, v, true); }
    private static void tenir(List<Noeud> l, boolean v, boolean commande) { for (Noeud n : l) if (!Broches.led(n.p)) { n.p.bascule = v; n.p.jusqua = 0; } if (commande) { Portail.commande(l, v, 0); Automate.commander(l, v); } rafraichir(l); }
    /** Posé sur un dock allumé : le courant arrive tout de suite. */
    private void alimenter(List<Posee> l) {
        if (level == null || level.isClientSide) return; groupes = null; Set<Posee> vus = new HashSet<>();
        for (Posee q : l) if (!vus.contains(q) && presDuCourant(q)) { var r = relies(q); for (Noeud n : r) vus.add(n.p); if (r.stream().anyMatch(n -> n.p.bascule && n.p.pose.id().equals("dock"))) { for (Noeud n : r) n.p.bascule = true; rafraichir(r); } }
    }
    /** Un voisin direct est tenu allumé : sinon, inutile de suivre tous les contacts (un mur se pose sans rien coûter). */
    private boolean presDuCourant(Posee q) {
        for (Posee o : poses) if (o.bascule && Connecteur.lies(o, q, null)) return true;
        for (Direction d : Direction.values()) if ((d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? q.pose.max(d.getAxis()) == Pose.N : q.pose.min(d.getAxis()) == 0) && level.isLoaded(worldPosition.relative(d)) && level.getBlockEntity(worldPosition.relative(d)) instanceof CadreBE v)
            for (Posee o : v.poses) if (o.bascule && Connecteur.lies(q, o, d)) return true;
        return false;
    }
    /** Ce qu'un dock allumé fait marcher avec cette pose, avant qu'on l'enlève. */
    private List<Noeud> surDock(Posee p) { if (level == null || level.isClientSide || !p.bascule) return List.of(); var l = relies(p); return contient(l, "dock") ? l : List.of(); }
    /** Une fois la pièce enlevée : ce qui n'est plus relié à un dock s'éteint. */
    private void debrancher(List<Noeud> avant) {
        if (avant.isEmpty()) return; groupes = null; Set<Posee> vus = new HashSet<>();
        for (Noeud n : avant) if (n.be.poses.contains(n.p) && !vus.contains(n.p)) { var r = n.be.relies(n.p); boolean dock = contient(r, "dock"); for (Noeud m : r) { vus.add(m.p); if (!dock) m.p.bascule = false; } if (!dock) rafraichir(r); }
    }
    static void allumer(List<Noeud> l, int ticks) {
        if (l.isEmpty()) return;
        Portail.commande(l, null, ticks); Automate.commander(l, null); long fin = l.get(0).be.level.getGameTime() + ticks + (contient(l, "face_batterie") ? 600 : 0);
        for (Noeud n : l) if (!Broches.led(n.p)) n.p.jusqua = Math.max(n.p.jusqua, fin);
        rafraichir(l);
    }
    private static void rafraichir(List<Noeud> l) { Set<CadreBE> s = new LinkedHashSet<>(); for (Noeud n : l) s.add(n.be); for (CadreBE b : s) b.rafraichir(); }
    void rafraichir() {
        long t = level.getGameTime(), reste = Long.MAX_VALUE; boolean on = false; int lum = 0; List<Posee> allumees = new ArrayList<>();
        for (Posee p : poses) {
            if (Ordi.de(p.pose.id()) != null) { p.on = p.reglage.getBoolean("vif"); if (p.on && p.reglage.contains("img")) lum = Math.max(lum, 7); continue; }
            if (Son.lecteur(p.pose)) { if (p.jusqua > t) reste = Math.min(reste, p.jusqua - t); else p.jusqua = 0; Son.signal(this, p, t); continue; } if (Rayon.signal(this, p, t)) { if (p.jusqua > t) reste = Math.min(reste, p.jusqua - t); else p.jusqua = 0; continue; }
            if (p.jusqua > t) reste = Math.min(reste, p.jusqua - t); else p.jusqua = 0;
            boolean avant = p.on; var r = Univers.role(p.pose.id()); boolean elec = r != null && r.voyant(); p.on = elec ? Machines.vif(this, p, r) : p.bascule || p.jusqua > t; if (elec) { if (p.jusqua > t && r.tapis() != null) on = true; if (p.on) { on |= r.redstone(); lum = Math.max(lum, r.combustible() > 0 ? 6 : Valeurs.doser(r, p, r.lampe())); } continue; } var fiche = Affiche.de(p.pose); if (fiche != null) { if (avant != p.on && level instanceof ServerLevel s2) Affiche.geler(p, p.on, s2); lum = Math.max(lum, Affiche.lumiere(fiche, p)); continue; } if (p.on && !avant && p.pose.bion().venue()) { allumees.add(p); if (!p.emet) Programme.evenement(this, p, Programme.Sorte.CONTACT, 0); } on |= p.on; if (p.vue == 2) { var k = Programme.de(p.pose.id()); if (k != null) lum = Math.max(lum, k.eclat()); } if (p.on) lum = Math.max(lum, p.pose.id().equals("face_rgb") || Univers.eclaire(p.pose.id()) ? 13 : p.pose.id().equals("bion_lumiere") ? 14 : Dessin.lumiere(p));
        }
        setChanged();
        BlockState s = getBlockState(), v = portail() ? s : s.setValue(CadreBlock.ACTIF, on).setValue(CadreBlock.LUMIERE, lum);   // celle d'un portail : sa charge (Portail)
        if (v != s) level.setBlock(worldPosition, v, Block.UPDATE_ALL);
        level.sendBlockUpdated(worldPosition, s, v, Block.UPDATE_CLIENTS);
        for (Posee p : allumees) Commandes.signal(this, p); for (Posee p : allumees) Univers.faire("signal", p.pose.id(), (ServerLevel) level, p.pose.boite().getCenter().add(Vec3.atLowerCornerOf(worldPosition)), null, null, null);
        // un seul rendez-vous à la fois par bloc : court, pour ne jamais rater la plus proche extinction
        if (reste != Long.MAX_VALUE) level.scheduleTick(worldPosition, v.getBlock(), (int) Math.min(reste, 10));
    }
    void rendezVous() {
        if (vide()) { level.removeBlock(worldPosition, false); return; }   // il ne portait qu'un prototype, oublié au redémarrage
        long t = level.getGameTime(), reste = Long.MAX_VALUE;
        for (Posee p : poses) if (p.jusqua > 0) { if (p.jusqua <= t) { rafraichir(); return; } reste = Math.min(reste, p.jusqua - t); }
        if (reste != Long.MAX_VALUE) level.scheduleTick(worldPosition, getBlockState().getBlock(), (int) Math.min(reste, 10));
    }

    // --- le micro et le gyroscope : réveillés par les vibrations du jeu, jamais par une boucle ----------------
    @Override public Oreille getListener() { return oreille; }
    public record Oreille(CadreBE be) implements GameEventListener {
        @Override public PositionSource getListenerSource() { return new BlockPositionSource(be.worldPosition); }
        @Override public int getListenerRadius() { int e = be.ecoute(); return be.a("bion_micro") || be.a("nid") || (e & 5) != 0 ? 8 : be.a("bion_gyro") || (e & 42) != 0 ? 3 : 0; }
        @Override public boolean handleGameEvent(ServerLevel l, Holder<GameEvent> e, GameEvent.Context c, Vec3 ou) {
            if (e.is(GameEvent.BLOCK_CHANGE) || be.isRemoved() || Epreuve.sourd(l, be.worldPosition, ou)) return false;
            boolean secousse = e.is(GameEvent.HIT_GROUND) || e.is(GameEvent.EXPLODE);
            boolean entend = (secousse || e.is(net.minecraft.tags.GameEventTags.VIBRATIONS)) && !(e.is(GameEvent.STEP) && c.sourceEntity() != null && c.sourceEntity().isSteppingCarefully());
            boolean bouge = secousse && ou.distanceToSqr(Vec3.atCenterOf(be.worldPosition)) <= 9;
            int o = be.ecoute(); if (entend && (be.a("bion_micro") || be.a("nid") || (o & 4) != 0)) Nid.entendre(be.worldPosition, true); if (bouge && (be.a("bion_gyro") || (o & 8) != 0)) Nid.entendre(be.worldPosition, false);
            if (entend && (o & 1) != 0 || bouge && (o & 2) != 0) for (Posee p : be.poses) { if (entend) Programme.evenement(be, p, Programme.Sorte.SON, 0); if (bouge) Programme.evenement(be, p, Programme.Sorte.SECOUSSE, 0); }
            if (bouge && (o & 32) != 0) { l.getServer().tell(new net.minecraft.server.TickTask(0, () -> { if (!be.isRemoved()) Monture.secouer(l, be); })); }
            long t = l.getGameTime();
            be.impulsion(p -> p.jusqua - t <= 20 && (entend && p.pose.id().equals("bion_micro") || bouge && p.pose.id().equals("bion_gyro")), 40);
            return true;
        }
    }

    // --- forme, sauvegarde, affichage -------------------------------------------------------------------------
    /** Ce qu'on vise : les barres des cages et ce qu'il y a dedans ; ou des cages pleines (un bion en main, et les collisions). */
    public VoxelShape forme(boolean cagesPleines) {
        VoxelShape f = cagesPleines ? pleine : vue;
        if (f == null) {
            List<int[]> l = new ArrayList<>();
            for (Posee p : poses) if (cagesPleines && p.pose.cage() && pleine(p.pose)) l.add(Forme.boite(p.pose)); else l.addAll(Forme.vues(p.pose));
            f = Forme.de(l);
            if (cagesPleines) pleine = f; else vue = f;
        }
        return f;
    }
    @Override public void onLoad() { super.onLoad(); if (level != null && !level.isClientSide) Ordi.charger(this); if (level != null && level.isClientSide && !cables.isEmpty()) nexus.client.Electricite.suivre(this); if (level != null && level.isClientSide) { nexus.client.Robots.suivre(this); nexus.client.Convois.suivre(this); nexus.client.Projecteurs.suivre(this); nexus.client.Cordons.suivre(this); nexus.client.Affiches.suivre(this); nexus.client.Ordis.suivre(this); nexus.client.Sons.suivre(this); nexus.client.Rayons.suivre(this); nexus.client.Ailes.suivre(this); nexus.client.Baby.suivre(this); } if (level != null && level.isClientSide && Imprimante.occupe(poses)) nexus.client.Impression.suivre(this); if (level != null && level.isClientSide && Brasage.occupe(poses)) nexus.client.Soudage.suivre(this); if (level instanceof ServerLevel s && Radio.concerne(this)) Radio.entrer(s, worldPosition); if (level != null && !level.isClientSide) { if (level instanceof ServerLevel s) { Capteurs.entrer(s, this); Commandes.entrer(s, this); Rayon.entrer(s, this); Robot.entrer(s, this); } Machines.charge(this); Liaison.noter(this); Cerveau.noter(this); Affiche.noter(this); Automate.reveiller(this); Programme.charge(this); Imprimante.charge(this); Brasage.charge(this); if (vide()) level.scheduleTick(worldPosition, getBlockState().getBlock(), 1); } }
    /** Le bion où se branche un câble : le haut de sa forme ; null s'il n'y en a pas. */
    public Vec3 borne(int n) { if (portail()) return accroche(); for (Posee p : poses) if (p.pose.bion() != null && p.pose.bion().secteur() && (n == 0 || Borne.de(worldPosition, p.pose).n() == n)) { AABB b = p.pose.boite(); for (var q : p.pose.bion().montage().accroches()) if (q.type().equals("secteur")) { double[] v = Montage.point(p.pose, q); return new Vec3(worldPosition.getX() + v[0] / 1024, worldPosition.getY() + v[1] / 1024, worldPosition.getZ() + v[2] / 1024); } return new Vec3(worldPosition.getX() + (b.minX + b.maxX) / 2, worldPosition.getY() + b.maxY, worldPosition.getZ() + (b.minZ + b.maxZ) / 2); } return null; }
    /** Le câble tient au connecteur d'une face libre du cadre : devant ou derrière d'abord, jamais dans le passage si on peut. */
    private Vec3 accroche() {
        boolean x = Cadre.bloc(level, worldPosition.east()) || Cadre.bloc(level, worldPosition.west()), z = Cadre.bloc(level, worldPosition.north()) || Cadre.bloc(level, worldPosition.south()); Direction m = Direction.UP; int dm = -1;
        for (Direction d : Direction.values()) { BlockPos q = worldPosition.relative(d); BlockState s = level.getBlockState(q); int k = (s.isAir() ? 8 : s.getCollisionShape(level, q).isEmpty() ? 4 : 0) + (d.getAxis() == Direction.Axis.Y ? 0 : d.getAxis() == Direction.Axis.Z == (x || !z) ? 2 : 1); if (k > dm) { dm = k; m = d; } }
        return Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(m.getNormal()).scale(.5));
    }
    /** Le bion secteur le plus près de ce point du bloc ; 0 : il n'y en a pas. */
    public int borneVers(Vec3 v) { if (portail()) return 1; int n = 0; double dm = 1e9; for (Posee p : poses) if (p.pose.bion() != null && p.pose.bion().secteur()) { double d = p.pose.boite().distanceToSqr(v); if (d < dm) { dm = d; n = Borne.de(worldPosition, p.pose).n(); } } return n; }
    /** Chez le joueur : ce qui est clipsé de l'autre côté du bord change aussi d'aspect. */
    private void voisins() { for (Direction d : Direction.values()) { BlockPos p = worldPosition.relative(d); if (level.isLoaded(p) && level.getBlockEntity(p) instanceof CadreBE v && !v.isRemoved()) { v.requestModelDataUpdate(); level.sendBlockUpdated(p, v.getBlockState(), v.getBlockState(), Block.UPDATE_ALL_IMMEDIATE); } } }
    @Override public void setRemoved() { if (level != null && level.isClientSide) voisins(); if (level instanceof ServerLevel s) Radio.sortir(s, worldPosition); super.setRemoved(); }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        ListTag l = new ListTag(); for (Posee p : poses) l.add(p.ecrire());
        t.put("poses", l); t.putByte("liens", (byte) 2);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        List<Pose> avant = level != null && level.isClientSide ? poses.stream().map(p -> p.pose).toList() : null; byte age = t.getByte("liens");   // 0 : posé avant les connecteurs ; 1 : avant la plaque
        poses.clear(); vue = pleine = null; groupes = null; ecoute = -1; plein();
        if (t.getBoolean("coque")) poses.add(new Posee(new Pose("cubion", 28, 0, 28, Rot.de(Direction.NORTH))));
        for (Tag x : t.getList("poses", Tag.TAG_COMPOUND)) { Posee p = Posee.lire((CompoundTag) x); if (p != null && libre(p.pose)) { p.ancien |= age == 0; p.mixte |= age < 2; poses.add(p); } }
        List<Cable> k = new ArrayList<>(); for (Tag x : t.getList("cables", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; k.add(new Cable(c.getInt("de"), new ElecBE.Lien(BlockPos.of(c.getLong("p")), c.getInt("n"), Courant.Genre.CADRE))); } cables = k; int[] a = t.getIntArray("va"); Va neuf = a.length < 6 ? null : new Va(t.getLong("vat"), a[0], a[1], a[2], a[3], a[4], a[5] != 0, a.length > 9 && a[6] != 0, a.length > 9 ? a[7] : 0, a.length > 9 ? a[8] : 0, a.length > 9 ? a[9] : 0); if (neuf == null || !neuf.equals(va)) arrive = false; va = neuf;
        if (level != null && level.isClientSide) { nexus.client.Robots.suivre(this); nexus.client.Convois.suivre(this); nexus.client.Projecteurs.suivre(this); nexus.client.Cordons.suivre(this); nexus.client.Affiches.suivre(this); nexus.client.Ordis.suivre(this); nexus.client.Sons.suivre(this); nexus.client.Rayons.suivre(this); nexus.client.Ailes.suivre(this); nexus.client.Baby.suivre(this); if (!cables.isEmpty()) nexus.client.Electricite.suivre(this); if (Imprimante.occupe(poses)) nexus.client.Impression.suivre(this); if (level.isClientSide && Brasage.occupe(poses)) nexus.client.Soudage.suivre(this); requestModelDataUpdate(); level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL_IMMEDIATE); if (!avant.equals(poses.stream().map(p -> p.pose).toList())) voisins(); }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag t = saveCustomOnly(r); Liaison.alleger(t); if (!cables.isEmpty()) { ListTag l = new ListTag(); for (Cable c : cables) { CompoundTag x = new CompoundTag(); x.putInt("de", c.de); x.putLong("p", c.vers.pos().asLong()); x.putInt("n", c.vers.n()); l.add(x); } t.put("cables", l); } if (va != null && level != null && level.getGameTime() < va.t0 + va.duree + 3) { t.putLong("vat", va.t0); t.putIntArray("va", new int[]{va.duree, va.dx, va.dy, va.dz, va.quart, va.suit ? 1 : 0, va.vole ? 1 : 0, va.ox, va.oy, va.oz}); } return t;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    /** Ce qu'il montre, même en route. */ public List<Vu> vus() { var c = Connecteur.voir(this); List<Vu> l = new ArrayList<>(poses.size()); for (int i = 0; i < poses.size(); i++) { Posee p = poses.get(i); l.add(new Vu(p.pose, p.brille(), p.reglage, c.get(i))); } return l; }
    @Override public ModelData getModelData() { if (roule()) return ModelData.builder().with(VUS, List.of()).build(); return ModelData.builder().with(VUS, List.copyOf(vus())).build(); }
}
