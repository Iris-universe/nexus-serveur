package nexus;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/**
 * Le comportement des bions inventés : des blocs reliés, réveillés par un événement (bruit, bouton, radio, fin d'une attente), jamais par une boucle.
 * Tout est borné : pas par réveil, pas par seconde, attentes, réveils en file. Aucun code ne vient d'un joueur : seulement des numéros de blocs connus d'ici.
 */
public final class Programme {
    /** `besoin` : ce qu'un composant doit savoir faire. Les durées sont en dixièmes de seconde ; 0 = sans fin. */
    public enum Sorte {
        SON(true, "Quand il entend", "son", 0, 0, 0), SECOUSSE(true, "Quand ça bouge", "mouvement", 0, 0, 0), BADGE(true, "Quand un badge passe", "badge", 0, 0, 0), BOUTON(true, "Quand on appuie", "bouton", 0, 0, 0),
        CONTACT(true, "Quand le cubion s'allume", "contact", 0, 0, 0), RECOIT(true, "Quand la radio reçoit", "reception", 1, 99, 1),
        ATTENDRE(false, "Attendre", "", 1, 36000, 10), COMPTER(false, "Compter jusqu'à", "", 2, 999, 3), SI(false, "Seulement si", "lumiere", 0, 1, 0),
        LUMIERE(false, "Allumer sa lumière", "lumiere", 0, 6000, 20), ETEINDRE(false, "Éteindre sa lumière", "lumiere", 0, 0, 0), SIGNAL(false, "Allumer le cubion", "contact", 5, 6000, 20), EMETTRE(false, "Envoyer par radio", "emission", 1, 99, 1), NOTE(false, "Jouer une note", "note", 0, 24, 12),
        // le portail à ses connecteurs (Portail) ; à la suite, pour ne pas déranger les autres : `partie` dit où chacun se range
        PORTAIL_OUVERT(true, "Quand le portail s'ouvre", "contact", 0, 0, 0), PORTAIL_FERME(true, "Quand le portail se ferme", "contact", 0, 0, 0), PORTAIL_PASSE(true, "Quand on y passe", "contact", 0, 0, 0), PORTAIL_PRET(true, "Quand il est prêt, avant de s'ouvrir", "contact", 0, 0, 0),
        SI_PORTAIL(false, "Seulement si le portail", "contact", 0, 10, 1), PORTAIL(false, "Commander le portail", "contact", 0, 2, 2),
        MACHINE(false, "Commander les machines", "contact", 0, 2, 2),
        OBJET(true, "Quand un objet passe", "contact", 0, 0, 0),
        // la valeur d'un capteur du cubion (Valeurs), dans son unité
        MESURE(true, "Quand la mesure dépasse", "contact", -60, 5000, 100), SOUS(true, "Quand la mesure passe sous", "contact", -60, 5000, 100), SI_MESURE(false, "Seulement si la mesure dépasse", "contact", -60, 5000, 100),
        TOUCHE(true, "Quand la touche est tapée", "contact", 0, 42, 0),
        // les broches d'une face ou d'une plaque d'essai du même groupe (Broches)
        BROCHE_APPUI(true, "Quand on appuie sur la broche", "contact", 1, 64, 1), BROCHE(false, "Allumer la broche", "contact", 1, 64, 1), BROCHE_ETEINT(false, "Éteindre la broche", "contact", 1, 64, 1), BROCHE_INVERSE(false, "Changer la broche", "contact", 1, 64, 1),
        // un robot (Robot) : à la suite, l'un après l'autre
        ARRIVE(true, "Quand il est arrivé", "contact", 0, 0, 0), BLOQUE(true, "Quand il est bloqué", "contact", 0, 0, 0), AVANCER(false, "Avancer", "contact", -64, 64, 3), TOURNER(false, "Tourner", "contact", -1, 2, 1);
        public final boolean quand; public final String nom, besoin; public final int min, max, defaut;
        Sorte(boolean q, String n, String b, int min, int max, int d) { quand = q; nom = n; besoin = b; this.min = min; this.max = max; defaut = d; }
        /** 0 : un départ, 1 : entre les deux, 2 : ce qu'il fait. */ public int partie() { return quand ? 0 : this == ATTENDRE || this == COMPTER || this == SI || this == SI_PORTAIL || this == SI_MESURE ? 1 : 2; }
        String id() { return name().toLowerCase(Locale.ROOT); }
        static Sorte de(String s) { for (Sorte x : values()) if (x.id().equals(s)) return x; return null; }
        public boolean duree() { return this == ATTENDRE || this == LUMIERE || this == SIGNAL; }
        /** Sa valeur, comme on la lit ; vide : il n'en a pas. */
        public String valeur(int p) { return switch (this) { case ATTENDRE, SIGNAL -> secondes(p); case LUMIERE -> p == 0 ? "sans fin" : secondes(p); case COMPTER, MESURE, SOUS, SI_MESURE -> "" + p; case SI -> p == 1 ? "allumée" : "éteinte"; case SI_PORTAIL -> List.of("est fermé", "est ouvert", "est chargé", "mène ici", "mène à un monde", "mène ailleurs", "se charge", "attend l'autre côté", "ira ici", "ira à un monde", "ira ailleurs").get(p); case PORTAIL -> List.of("fermer", "ouvrir", "l'inverse").get(p); case MACHINE -> List.of("arrêter", "en marche", "l'inverse").get(p); case BROCHE_APPUI, BROCHE, BROCHE_ETEINT, BROCHE_INVERSE -> "" + p; case AVANCER -> p == 0 ? "s'arrête" : p < 0 ? "recule de " + -p : p + (p > 1 ? " blocs" : " bloc"); case TOURNER -> List.of("à gauche", "au hasard", "à droite", "demi-tour").get(p + 1); case RECOIT, EMETTRE -> "canal " + p; case TOUCHE -> Commandes.nom(p); case NOTE -> List.of("fa♯", "sol", "sol♯", "la", "la♯", "si", "do", "do♯", "ré", "ré♯", "mi", "fa").get(p % 12) + (p >= 12 ? " aigu" : " grave"); default -> ""; }; }
        private static String secondes(int p) { return p >= 600 && p % 600 == 0 ? p / 600 + " min" : p % 10 == 0 ? p / 10 + " s" : p / 10 + "," + p % 10 + " s"; }
        String dire(int p) { String v = valeur(p); return v.isEmpty() ? nom : nom + " " + v; }
    }
    static final int PAS_PAR_REVEIL = 64, PAS_PAR_SECONDE = 100, ATTENTES = 16, FILE_MAX = 8192, PAS_PAR_TOUR = 4000, PORTEE_SON = 8;

    // --- les plans qui marchent ici --------------------------------------------------------------------------------------------------------
    /** Ce qu'on demande sans arrêt à un plan, calculé une fois. `quand` : les départs qu'il a, un bit chacun. */
    record Bion(Plan plan, long quand, int eclat, boolean micro, boolean gyro, boolean radio) { boolean a(Sorte s) { return (quand & 1L << s.ordinal()) != 0; } }
    private static final Map<String, Bion> BIONS = new ConcurrentHashMap<>();
    /** Un circuit sans puce ne se programme pas : son bouton coupe ou passe le courant. */
    private static Plan seul(Plan p) { if (!p.blocs.isEmpty() || !p.direct().equals("bouton")) return p; Plan q = p.copie(); q.blocs.add(new Plan.Bloc(Sorte.BOUTON, 0, 0, 0, List.of(1))); q.blocs.add(p.fait("lumiere") ? new Plan.Bloc(Sorte.LUMIERE, 10, 0, 0, List.of()) : new Plan.Bloc(Sorte.NOTE, 12, 0, 0, List.of())); return q; }
    /** Ce qu'il montre au repos : 1 éteint, 2 allumé. */ static byte repos(String id) { Bion b = de(id); return (byte) (b != null && b.plan.direct().equals("toujours") ? 2 : 1); }
    static void inscrire(String id, Plan de) { Liaison.oublier(id); Plan p = seul(de); long q = 0; for (var b : p.blocs) if (b.sorte().quand) q |= 1L << b.sorte().ordinal(); boolean e = q != 0; BIONS.put(id, new Bion(p, q, p.eclat(), p.sens("son"), p.sens("mouvement"), (q & 1L << Sorte.RECOIT.ordinal()) != 0)); }
    static void oublier() { BIONS.clear(); Liaison.oublier(); }
    static void oublier(String id) { BIONS.remove(id); Liaison.oublier(id); }
    /** null : pas un bion inventé, ou un que cet univers ne fait pas marcher. */
    static Bion de(String id) { return id.indexOf(':') < 0 ? null : BIONS.get(id); }
    /** Un plan d'ici attend-il ça ? */
    static boolean ecoute(Sorte s) { for (Bion b : BIONS.values()) if (b.a(s)) return true; return false; }
    static boolean cliquable(String id) { Bion b = de(id); return b != null && (b.a(Sorte.BOUTON) || b.a(Sorte.BADGE)); }
    /** Un tour sans attente bloquerait tout : le numéro d'un de ses blocs, ou -1. */
    static int boucle(Plan p) {
        int n = p.blocs.size(); int[] vu = new int[n]; for (int i = 0; i < n; i++) if (vu[i] == 0 && tourne(p, i, vu)) return i; return -1;
    }
    /** Fait-il quelque chose ? Un départ qui mène à une action, ou un circuit sans puce qui marche seul. */
    public static boolean agit(Plan de) { Plan p = seul(de); if (p.direct().equals("toujours")) return true; for (int i = 0; i < p.blocs.size(); i++) if (p.blocs.get(i).sorte().quand && mene(p, i, new java.util.BitSet())) return true; return false; }
    private static boolean mene(Plan p, int i, java.util.BitSet vu) { if (vu.get(i)) return false; vu.set(i); if (p.blocs.get(i).sorte().partie() == 2) return true; for (int k : p.blocs.get(i).vers()) if (mene(p, k, vu)) return true; return false; }
    private static boolean tourne(Plan p, int i, int[] vu) { if (p.blocs.get(i).sorte() == Sorte.ATTENDRE) return false; vu[i] = 1; for (int k : p.blocs.get(i).vers()) if (vu[k] == 1 || vu[k] == 0 && tourne(p, k, vu)) return true; vu[i] = 2; return false; }

    // --- les réveils ------------------------------------------------------------------------------------------------------------------------
    /** quand null : une attente est finie. */
    private record Reveil(long t, long n, ServerLevel l, BlockPos pos, Pose pose, Sorte quand, int p) {}
    private static final PriorityQueue<Reveil> FILE = new PriorityQueue<>(Comparator.comparingLong(Reveil::t).thenComparingLong(Reveil::n)); private static long numero;
    static void endormir() { FILE.clear(); }
    static void vider() { FILE.clear(); BIONS.clear(); }
    private static void prevoir(ServerLevel l, BlockPos pos, Pose pose, Sorte quand, int p, long t) { if (FILE.size() < FILE_MAX) FILE.add(new Reveil(t, numero++, l, pos, pose, quand, p)); }
    /** Il se passe quelque chose pour ce bion : il réagira au tour suivant, jamais pendant qu'un signal court. */
    static void evenement(CadreBE b, Posee x, Sorte quand, int p) {
        Bion k = de(x.pose.id()); if (k == null || !k.a(quand) || !(b.getLevel() instanceof ServerLevel l)) return; long t = l.getGameTime();
        // un bruit ou une secousse compte au plus deux fois par seconde
        if (quand == Sorte.SON || quand == Sorte.SECOUSSE) { if (x.entendu > t) return; x.entendu = t + 10; }
        // dix émetteurs dans le même tour ne font qu'une réception
        if (quand == Sorte.RECOIT) { long c = t * 128 + p; if (x.recu == c) return; x.recu = c; } prevoir(l, b.getBlockPos().immutable(), x.pose, quand, p, t);
    }
    /** La mesure est passée de l'une à l'autre : ceux qui attendaient ce passage se réveillent. */
    static void mesure(CadreBE b, Posee x, int avant, int v) { Bion k = de(x.pose.id()); if (k == null || avant == v || !k.a(Sorte.MESURE) && !k.a(Sorte.SOUS)) return; Set<Integer> vus = new HashSet<>(); for (var c : k.plan.blocs) if (c.sorte() == Sorte.MESURE && avant <= c.p() && v > c.p() || c.sorte() == Sorte.SOUS && avant >= c.p() && v < c.p()) if (vus.add(c.p())) evenement(b, x, c.sorte(), c.p()); }
    /** Un bloc revient en mémoire : ses attentes reprennent. */
    static void charge(CadreBE b) { if (b.getLevel() instanceof ServerLevel l) for (Posee x : b.poses()) if (de(x.pose.id()) != null && x.reglage.contains("m")) { long t = prochaine(x.reglage.getCompound("m")); if (t < Long.MAX_VALUE) prevoir(l, b.getBlockPos().immutable(), x.pose, null, 0, t); } }
    private static long prochaine(CompoundTag m) { long t = m.contains("l") ? m.getLong("l") : Long.MAX_VALUE; long[] a = m.getLongArray("a"); for (int i = 0; i < a.length; i += 2) t = Math.min(t, a[i]); return t; }
    /** Il conduit un robot : un simple signal n'y touche plus. */
    static boolean conduit(String id) { Bion b = de(id); if (b != null) for (var c : b.plan.blocs) if (c.sorte() == Sorte.AVANCER || c.sorte() == Sorte.TOURNER) return true; return false; }
    /** Son bloc a changé de place (Robot) : ce qui l'attendait le suit. Une attente est relue quand le nouveau bloc arrive ; sur place, tout de suite. */
    static void deplacer(ServerLevel l, BlockPos de, ServerLevel w, BlockPos vers, Map<Posee, Posee> neuves) {
        if (FILE.isEmpty()) return; List<Reveil> l0 = new ArrayList<>(); for (var i = FILE.iterator(); i.hasNext(); ) { Reveil r = i.next(); if (r.l == l && r.pos.equals(de)) { i.remove(); l0.add(r); } }
        for (Reveil r : l0) for (var e : neuves.entrySet()) if (e.getKey().pose.equals(r.pose)) FILE.add(new Reveil(r.t, r.n, w, vers.immutable(), e.getValue().pose, r.quand, r.p));
    }
    static void tour(MinecraftServer s) {
        if (FILE.isEmpty()) return; long t = s.overworld().getGameTime(), fin = numero; int reste = PAS_PAR_TOUR; List<Reveil> apres = new ArrayList<>();
        while (reste > 0 && !FILE.isEmpty() && FILE.peek().t <= t) { Reveil r = FILE.poll(); if (r.n >= fin) { apres.add(r); continue; } reste -= 1 + jouer(r, t); }   // né pendant ce tour : au prochain
        FILE.addAll(apres);
    }
    /** @return le nombre de pas faits */
    private static int jouer(Reveil r, long t) {
        if (!r.l.isLoaded(r.pos) || !(r.l.getBlockEntity(r.pos) instanceof CadreBE b)) return 0; Posee x = b.trouver(r.pose); Bion k = x == null ? null : de(x.pose.id()); if (k == null) return 0;
        // trop de pas dans cette seconde : ce qui arrive encore est ignoré tout de suite
        if (r.quand != null && t / 20 == x.seconde && x.pas > PAS_PAR_SECONDE) return 0;
        var blocs = k.plan.blocs; CompoundTag m = x.reglage.getCompound("m"); ArrayDeque<Integer> file = new ArrayDeque<>(); boolean avant = x.vue == 2;
        if (r.quand == null) {
            // tout ce qui est échu d'un coup ; un vieux rendez-vous déjà servi ne fait rien
            if (prochaine(m) > t) return 0; long[] a = m.getLongArray("a"); List<Long> garde = new ArrayList<>(); for (int i = 0; i + 1 < a.length; i += 2) if (a[i] <= t) { int n = (int) a[i + 1]; if (n >= 0 && n < blocs.size()) file.addAll(blocs.get(n).vers()); } else { garde.add(a[i]); garde.add(a[i + 1]); }
            m.putLongArray("a", garde); if (m.contains("l") && m.getLong("l") <= t) { m.remove("l"); x.vue = 1; }
        } else for (var n : blocs) if (n.sorte() == r.quand && (r.quand != Sorte.RECOIT && r.quand != Sorte.MESURE && r.quand != Sorte.SOUS && r.quand != Sorte.TOUCHE && r.quand != Sorte.BROCHE_APPUI || n.p() == r.p)) file.addAll(n.vers());
        int pas = 0; if (t / 20 != x.seconde) { x.seconde = t / 20; x.pas = 0; }
        while (!file.isEmpty() && pas < PAS_PAR_REVEIL) {
            if (x.pas >= PAS_PAR_SECONDE) { Vec3 v = x.pose.boite().getCenter().add(Vec3.atLowerCornerOf(r.pos)); if (x.pas == PAS_PAR_SECONDE && x.pas++ > 0) r.l.sendParticles(ParticleTypes.SMOKE, v.x, v.y, v.z, 6, .03, .03, .03, .01); break; }   // il chauffe : la suite de cette seconde est perdue
            pas++; x.pas++; int n = file.poll(); if (n < 0 || n >= blocs.size()) continue; var c = blocs.get(n); boolean suite = true;
            switch (c.sorte()) {
                case ATTENDRE -> { suite = false; long[] a = m.getLongArray("a"); if (a.length < 2 * ATTENTES) { a = Arrays.copyOf(a, a.length + 2); a[a.length - 2] = t + 2L * c.p(); a[a.length - 1] = n; m.putLongArray("a", a); } }
                case COMPTER -> { int[] q = Arrays.copyOf(m.getIntArray("c"), blocs.size()); suite = ++q[n] >= c.p(); if (suite) q[n] = 0; m.putIntArray("c", q); }
                case SI -> suite = x.vue == 2 == (c.p() == 1);
                case LUMIERE -> { x.vue = 2; if (c.p() > 0) m.putLong("l", t + 2L * c.p()); else m.remove("l"); }
                case ETEINDRE -> { x.vue = 1; m.remove("l"); }
                case SIGNAL -> { x.emet = true; try { b.impulsion(x, 2 * c.p()); } finally { x.emet = false; } }
                case SI_MESURE -> { Integer v = Valeurs.pour(b, x); suite = v != null && v > c.p(); }
                case SI_PORTAIL -> { var g = Portail.de(b, x); suite = g != null && g.portail.etat(r.l, g, c.p()); }
                case PORTAIL -> { var g = Portail.de(b, x); if (g != null) g.portail.presser(r.l, g, c.p() == 2 ? null : (Boolean) (c.p() == 1)); }
                case MACHINE -> Automate.commander(b.relies(x), c.p() == 2 ? null : (Boolean) (c.p() == 1));
                case AVANCER -> Robot.ordre(b, x, 0, c.p());
                case TOURNER -> Robot.ordre(b, x, 1, c.p());
                case BROCHE -> Broches.mettre(b, x, c.p(), true);
                case BROCHE_ETEINT -> Broches.mettre(b, x, c.p(), false);
                case BROCHE_INVERSE -> Broches.mettre(b, x, c.p(), null);
                case EMETTRE -> Radio.canal(r.l, r.pos, x, c.p());
                case NOTE -> { if (t >= x.note) { x.note = t + 2; Vec3 v = x.pose.boite().getCenter().add(Vec3.atLowerCornerOf(r.pos)); r.l.playSound(null, v.x, v.y, v.z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, .5f, (float) Math.pow(2, (c.p() - 12) / 12.0)); r.l.gameEvent(null, GameEvent.NOTE_BLOCK_PLAY, v); } }
                default -> {}
            }
            if (suite) file.addAll(c.vers());
        }
        // un signal a pu faire tomber ou changer ce bloc
        if (b.isRemoved() || b.trouver(r.pose) != x) return pas; if (m.getLongArray("a").length == 0) m.remove("a"); if (m.isEmpty()) x.reglage.remove("m"); else x.reglage.put("m", m); b.setChanged();
        long p = prochaine(m); if (p < Long.MAX_VALUE) prevoir(r.l, r.pos, r.pose, null, 0, p); if (avant != (x.vue == 2)) b.rafraichir(); return pas;
    }
    private Programme() {}
}
