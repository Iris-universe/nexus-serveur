package nexus;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/**
 * Le tapis libre : on y pose une carte, des composants, des fils, et on soude ce qu'on veut (Ouvrage). Il est écrit dans le réglage du fer, comme un modèle (Brasage) : `bra.l`.
 * Un geste est un mot et des nombres. Le serveur refait le geste sur sa propre copie, vérifie la place, prend dans le sac et rend au sac d'un coup : rien ne se perd, rien ne se double.
 */
public final class Paillasse {
    public static boolean est(CompoundTag b) { return b != null && b.contains("l"); }
    /** L'ouvrage de ce tapis, à ne pas modifier ; null : ce n'est pas un circuit libre. */
    public static Ouvrage lire(CompoundTag b) { return est(b) ? Ouvrage.deTexte(b.getString("l")) : null; }
    public static boolean alimente(CompoundTag b) { return b.getBoolean("v"); }
    /** Change quand les numéros changent : un geste parti avant ne vise plus la bonne chose. */ public static int serie(CompoundTag b) { return b == null ? 0 : b.getInt("r"); }

    // --- les cartes du sac ------------------------------------------------------------------------------------------------------------------------------
    /** Colonnes et rangées d'une plaque à trous, coupée ou pas ; null : ce n'en est pas une. */
    public static int[] trous(ItemStack s) { var k = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()); int[] m = k.getNamespace().equals("nexus") ? Ouvrage.PLAQUES.get(k.getPath()) : null; if (m == null) return null; int[] c = Paquet.de(s).copyTag().getCompound("r").getIntArray("trous"); return c.length == 2 && c[0] >= 1 && c[1] >= 1 && c[0] <= m[0] && c[1] <= m[1] ? c : m.clone(); }
    static ItemStack plaque(String id, int c, int r) { ItemStack s = new ItemStack(Registre.PIECES.get(id).get()); int[] m = Ouvrage.PLAQUES.get(id); if (c != m[0] || r != m[1]) { CompoundTag t = new CompoundTag(), q = new CompoundTag(); q.putIntArray("trous", new int[]{c, r}); t.put("r", q); s.set(Registre.DONNEES.get(), CustomData.of(t)); } return s; }
    /** Cet objet comme carte, au milieu de ce tapis ; null : ce n'en est pas une. */
    public static Ouvrage.Carte carte(ItemStack s, int[] t) {
        int[] c = trous(s); if (c != null) return c[0] < 2 || c[1] < 2 ? null : new Ouvrage.Carte(Ouvrage.TROUS, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(), c[0], c[1], null, t[0] / 2f, t[1] / 2f, 0, false);
        String k = s.is(Registre.PIECE.get()) && !s.has(Registre.ORIGINE.get()) ? s.getOrDefault(Registre.ID_PIECE.get(), "") : ""; if (k.isEmpty() || !Univers.ici(k)) return null; var r = Univers.role(k); if (r != null && r.cuivre()) { int[] m = Catalogue.bion(k).enMm(); return new Ouvrage.Carte(Ouvrage.CUIVRE, k, m[0], m[2], null, t[0] / 2f, t[1] / 2f, 0, false); }
        Circuit q = Circuit.brasee(k) ? null : Circuit.de(k); return q == null ? null : new Ouvrage.Carte(Ouvrage.PCB, k, q.mm[0], q.mm[1], q.json(), t[0] / 2f, t[1] / 2f, 0, false);
    }
    /** La carte nue, telle qu'elle était dans le sac. */
    private static ItemStack objet(Ouvrage.Carte c) { if (c.genre() == Ouvrage.TROUS) return plaque(c.objet(), c.l(), c.p()); String k = c.objet(); if (Univers.connue(k) == null && c.pcb() != null) { var o = new com.google.gson.JsonObject(); o.addProperty("nom", "Circuit nu"); o.addProperty("etat", "idee"); o.add("pcb", c.pcb()); k = Univers.adopter(k, o); Univers.annoncer(); } return CadreBE.objet(k); }
    /** Le circuit libre que porte cet objet ; null : aucun. */
    static Ouvrage dans(ItemStack s) { return !s.is(Registre.PIECE.get()) || s.has(Registre.ORIGINE.get()) || !Univers.ici(s.getOrDefault(Registre.ID_PIECE.get(), "")) ? null : Ouvrage.de(s.get(Registre.ID_PIECE.get())); }

    // --- un geste --------------------------------------------------------------------------------------------------------------------------------------------
    /** Ce que ce geste prend et rend. */
    private static final class Compte { final Map<Item, Integer> prend = new LinkedHashMap<>(); final List<ItemStack> rend = new ArrayList<>(); /** Une pile précise du sac. */ ItemStack une = ItemStack.EMPTY; void prendre(String k, int n) { prend.merge(Registre.PIECES.get(k).get(), n, Integer::sum); } void rendre(String k, int n) { if (n > 0) rend.add(new ItemStack(Registre.PIECES.get(k).get(), n)); } }
    /** "" : rien ne se passe ; null : c'est fait ; sinon pourquoi non. serie : ce que le jeu du joueur a vu. */
    static String geste(ServerPlayer j, Imprimante.Bloc h, String op, int serie) {
        Posee f = h.posee(); CompoundTag b = Brasage.ouvrage(f); if (b != null && !est(b)) return "Finis d'abord le modèle qui est sur le tapis"; if (Chaine.tient(h.monde(), h.pos(), h.tete())) return "Il travaille pour la ligne"; Ouvrage avant = lire(b); if (b != null && avant == null) return "Circuit illisible"; if (serie(b) != serie) return "";
        int[] t = Brasage.dessus(h); if (t == null) return "Il lui faut un tapis libre à côté"; Ouvrage w = avant == null ? new Ouvrage() : avant.copie(); w.tapis = t; String[] a = op.split(" ", 2); String reste = a.length > 1 ? a[1] : ""; Compte c = new Compte(); boolean[] neuf = {false}; String non;
        try { non = switch (a[0]) { case "finir" -> { yield finir(j, h, f, b, w, reste); } case "alim" -> alimenter(j, h, f, b, w, reste.equals("1")); case "soude", "dessoude", "pont" -> souder(j, h, f, b, w, a[0], nombres(reste)); case "ouvrir" -> { ItemStack s = pile(j, reste); Ouvrage o = dans(s); if (o == null) yield "Ce circuit n'est plus dans ton sac"; if (avant != null) yield "Débarrasse d'abord le tapis"; o = o.copie(); if (!o.installer(t)) yield "Trop grand pour ce tapis"; c.une = s; neuf[0] = true; yield ecrire(j, h, f, b, o, c, true); }
                default -> { String n = changer(j, w, a[0], reste, c, neuf); yield n != null ? n : ecrire(j, h, f, b, w, c, neuf[0]); } };
        } catch (NumberFormatException | IndexOutOfBoundsException e) { return ""; } return non;
    }
    private static float[] nombres(String s) { String[] p = s.isBlank() ? new String[0] : s.trim().split(" "); float[] v = new float[p.length]; for (int i = 0; i < v.length; i++) { v[i] = Float.parseFloat(p[i]); if (!Float.isFinite(v[i]) || Math.abs(v[i]) > 1.7e7f) throw new NumberFormatException(); } return v; }
    private static ItemStack pile(ServerPlayer j, String s) { return j.getInventory().items.get(Integer.parseInt(s.trim())); }
    private static int angle(float v) { return Math.floorMod(Math.round(v / 90) * 90, 360); }
    /** Les gestes qui ne demandent ni fer ni courant. neuf : les numéros ont changé. */
    private static String changer(ServerPlayer j, Ouvrage w, String quoi, String reste, Compte c, boolean[] neuf) {
        switch (quoi) {
            case "carte" -> { if (w.carte != null) return "Il y a déjà une carte"; if (!w.vide()) return "Pose la carte avant les composants"; ItemStack s = pile(j, reste); var k = carte(s, w.tapis); if (k == null) return "Ce n'est pas une carte"; w.changerCarte(k); if (w.bougerCarte(k.x(), k.z(), 0, false) != null) return "Trop grande pour ce tapis"; c.une = s; neuf[0] = true; return null; }
            case "pose" -> { String[] p = reste.split(" ", 2); float[] v = nombres(p[1]); if (!Trace.EMPREINTES.containsKey(p[0])) return ""; var k = w.caler(p[0], v[0], v[1], angle(v[2]), v[3] == 1, Ouvrage.valeur(p[0], (int) v[4]), -1); if (k == null) return "Ça ne tombe pas sur des trous libres"; c.prendre(p[0], 1); return w.ajouter(k); }
        }
        float[] v = nombres(reste); int i = v.length > 0 ? (int) v[0] : 0;
        switch (quoi) {
            case "bouge" -> { var o = w.composants.get(i); if (w.tenu(i)) return "Il est soudé : dessoude-le d'abord"; var k = w.caler(o.id(), v[1], v[2], angle(v[3]), v[4] == 1, o.v(), i); return k == null ? "Ça ne tombe pas sur des trous libres" : w.deplacer(i, k); }
            case "valeur" -> { var o = w.composants.get(i); int n = Ouvrage.valeur(o.id(), (int) v[1]); if (n == o.v()) return ""; w.composants.set(i, new Ouvrage.Compo(o.id(), o.x(), o.z(), o.angle(), o.dos(), o.sur(), n)); return null; }
            case "ote" -> { String k = w.composants.get(i).id(); int n = w.retirer(i); if (n < 0) return "Il est soudé : dessoude-le d'abord"; c.rendre(k, 1); c.rendre("fil", n); neuf[0] = true; return null; }
            case "fil" -> { c.prendre("fil", 1); return w.relier(i, (int) v[1], (int) v[2] & 0xFFFFFF); }
            case "defil" -> { if (w.couperFil(i) < 0) return "Il est soudé : dessoude ses bouts d'abord"; c.rendre("fil", 1); neuf[0] = true; return null; }
            case "va" -> { return w.carte == null ? "" : w.bougerCarte(v[0], v[1], w.carte.rot(), w.carte.dos()); }
            case "tourne" -> { return w.carte == null ? "" : w.bougerCarte(w.carte.x(), w.carte.z(), w.carte.rot() + 1, w.carte.dos()); }
            case "retourne" -> { return w.carte == null ? "" : w.bougerCarte(w.carte.x(), w.carte.z(), w.carte.rot(), !w.carte.dos()); }
            case "otecarte" -> { var k = w.carte; if (k == null) return ""; String non = w.enleverCarte(); if (non != null) return non; c.rend.add(objet(k)); neuf[0] = true; return null; }
            case "coupe" -> { var k = w.carte; if (k == null) return ""; Object o = w.couper(i == 0, (int) v[1]); if (o instanceof String s) return s; int[] q = (int[]) o; if (q[0] >= 2 && q[1] >= 2) c.rend.add(plaque(k.objet(), q[0], q[1])); neuf[0] = true; return null; }
            case "tout" -> { rendre(w, c); w.composants.clear(); w.fils.clear(); w.soudes.clear(); w.ponts.clear(); w.changerCarte(null); neuf[0] = true; return null; }
            default -> { return ""; }
        }
    }
    private static void rendre(Ouvrage w, Compte c) { w.materiaux().forEach((k, n) -> { if (w.carte == null || !k.equals(w.carte.objet())) c.rendre(k, n); }); if (w.carte != null) c.rend.add(objet(w.carte)); }
    /** La place, puis le sac, puis le tapis : tout ou rien. */
    private static String ecrire(ServerPlayer j, Imprimante.Bloc h, Posee f, CompoundTag b, Ouvrage w, Compte c, boolean neuf) {
        CompoundTag n = b == null ? new CompoundTag() : b.copy(); String texte = w.json().toString(); if (texte.length() > Ouvrage.TEXTE_MAX) return "Trop gros pour le tapis"; if (!w.vide()) { String non = Brasage.placer(h, n, w); if (non != null) return non; }
        if (!j.hasInfiniteMaterials()) { if (!c.prend.isEmpty() && !Etabli.prendre(j, c.prend)) { var k = c.prend.keySet().stream().filter(x -> Etabli.compter(j, x) < c.prend.get(x)).findFirst().orElse(null); return "Il te manque : " + (k == null ? "un composant" : new ItemStack(k).getHoverName().getString()); } if (!c.une.isEmpty()) c.une.shrink(1); } for (ItemStack s : c.rend) Registre.donner(j, s);
        n.putInt("r", serie(b) + (neuf ? 1 : 0)); n.putString("l", texte); if (w.vide()) { f.reglage.remove("bra"); } else f.reglage.put("bra", n); String mot = null; if (n.getBoolean("v") && !w.vide()) mot = secousse(h, n, w); h.monde().playSound(null, h.pos(), SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, .3f, 1.9f); h.redire(); return mot;
    }
    /** Alimenté, il vient de changer : un court-circuit coupe tout seul, et ça fume. */
    private static String secousse(Imprimante.Bloc h, CompoundTag b, Ouvrage w) {
        Mesure m = new Mesure(w, Set.of()); boolean fume = false; for (int i = 0; i < m.etats.size(); i++) if (m.etats.get(i).chaud()) { fume = true; Vec3 v = Brasage.point(b, w, w.point(w.lieu(i, 0))); h.monde().sendParticles(ParticleTypes.SMOKE, v.x, v.y + .01, v.z, 8, .006, .004, .006, .004); } if (fume) h.monde().playSound(null, h.pos(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .3f, 1.6f); if (m.court != null) { b.putBoolean("v", false); return m.court + ". J'ai coupé, rien n'est cassé"; } return null;
    }
    private static String alimenter(ServerPlayer j, Imprimante.Bloc h, Posee f, CompoundTag b, Ouvrage w, boolean oui) {
        if (b == null || oui == alimente(b)) return ""; String mot = null; if (oui) { Mesure m = new Mesure(w, Set.of()); if (m.source.isEmpty()) return "Rien pour l'alimenter : il faut une batterie, une puce ou un connecteur"; b.putBoolean("v", true); mot = secousse(h, b, w); if (mot == null) h.monde().playSound(null, h.pos(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, .5f, 1.5f); } else b.putBoolean("v", false); h.redire(); return mot;
    }
    /** Le fer touche un lieu : le même rythme, le même courant et le même étain que pour un modèle. */
    private static String souder(ServerPlayer j, Imprimante.Bloc h, Posee f, CompoundTag b, Ouvrage w, String quoi, float[] v) {
        if (b == null) return ""; long t = h.monde().getGameTime(); if (t >= b.getLong("t") && t - b.getLong("t") < Brasage.RYTHME) return ""; int l = (int) v[0]; if (alimente(b)) return "Coupe d'abord l'alimentation"; boolean met = !quoi.equals("dessoude");
        String non = switch (quoi) { case "soude" -> w.souder(l); case "pont" -> w.pont(l, (int) v[1]); default -> w.dessouder(l); }; if (non == null) non = Brasage.placer(h, b, w); if (non == null) non = Brasage.courant(h, f); if (non == null && met && !Brasage.etainer(h)) non = "Il n'y a plus d'étain"; if (non != null) return non;
        b.putString("l", w.json().toString()); b.putInt("n", l); b.putLong("t", t); Brasage.chauffer(h, f); Vec3 p = Brasage.point(b, w, w.point(w.existe(l) ? l : 0)); h.monde().playSound(null, p.x, p.y, p.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .12f, 1.9f + (float) j.getRandom().nextDouble() * .1f); h.redire(); return null;
    }

    // --- le finir, le refaire ---------------------------------------------------------------------------------------------------------------------------------------
    static String plein(ServerPlayer j, Ouvrage w) {
        if (Plans.regle.fabriquer().equals("personne") || Plans.regle.fabriquer().equals("admins") && !j.hasPermissions(2)) return "Cet univers n'accepte pas tes circuits"; if (Univers.connue(Ouvrage.id(w)) != null) return null;
        int tous = 0, moi = 0; String nom = Plan.propre(j.getScoreboardName(), 32); for (var d : Univers.connues().values()) if (Ouvrage.est(d)) { tous++; if (Univers.texte(d.brut().getAsJsonObject("libre"), "auteur", "").equals(nom)) moi++; } return moi >= Plans.regle.parJoueur() ? "Tu as fait trop de circuits différents" : tous >= Plans.regle.max() ? "Ce monde connaît trop de circuits" : null;
    }
    /** Ce circuit devient une pièce de ce monde. */
    static String inscrire(Ouvrage w, String auteur) { String k = Ouvrage.id(w); if (Univers.connue(k) != null && Univers.ici(k)) return k; var o = new com.google.gson.JsonObject(); var j = w.json(); j.addProperty("auteur", Plan.propre(auteur, 32)); o.add("libre", j); var d = Univers.def(k, o); Univers.apprendre(k, d); Circuit.connaitre(k, Circuit.lire(d.brut().getAsJsonObject("pcb"))); Plans.ecrire(k, d); Plans.dire(k, d); return k; }
    /** Ce qui tient devient un circuit à son nom ; ce qui n'était pas soudé revient dans le sac. */
    private static String finir(ServerPlayer j, Imprimante.Bloc h, Posee f, CompoundTag b, Ouvrage w, String nom) {
        if (b == null) return ""; Map<String, Integer> libre = w.trier(); if (w.composants.isEmpty()) return "Rien n'est soudé"; w.nom = Plan.propre(nom, 32); if (w.nom.isBlank()) w.nom = "Mon circuit"; w.ranger(); String non = plein(j, w); if (non != null) return non; String k; try { k = inscrire(w, j.getScoreboardName()); } catch (IllegalStateException e) { return "Ce circuit ne tient pas dans une pièce : " + Objects.requireNonNullElse(e.getMessage(), "trop gros"); }
        f.reglage.remove("bra"); Registre.donner(j, CadreBE.objet(k)); Progres.fait(j, "souder"); libre.forEach((x, n) -> Registre.donner(j, new ItemStack(Registre.PIECES.get(x).get(), n))); h.monde().playSound(null, h.pos(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, .6f, 1.4f); h.redire(); return null;
    }
    /** Repose tout, à sa place, avec ce qu'il y a dans le sac : il ne reste qu'à souder. */
    static String refaire(ServerPlayer j, Imprimante.Bloc h, Ouvrage de) {
        Posee f = h.posee(); CompoundTag b = Brasage.ouvrage(f); if (b != null) return "Débarrasse d'abord le tapis"; if (Chaine.tient(h.monde(), h.pos(), h.tete())) return "Il travaille pour la ligne"; if (de == null || de.vide()) return "Circuit illisible"; int[] t = Brasage.dessus(h); if (t == null) return "Il lui faut un tapis libre à côté"; Ouvrage w = de.nu(); if (!w.installer(t)) return "Trop grand pour ce tapis";
        Compte c = new Compte(); w.materiaux().forEach((k, n) -> { if (w.carte == null || !k.equals(w.carte.objet())) c.prendre(k, n); });
        if (w.carte != null) {
            var q = w.carte; ItemStack la = ItemStack.EMPTY; int reste = Integer.MAX_VALUE; for (ItemStack s : j.getInventory().items) { var k = carte(s, t); if (k == null || k.genre() != q.genre() || !k.objet().equals(q.objet()) || (q.genre() == Ouvrage.TROUS ? k.l() < q.l() || k.p() < q.p() : k.l() != q.l() || k.p() != q.p() || !Objects.equals(k.pcb(), q.pcb()))) continue; int r = k.l() * k.p() - q.l() * q.p(); if (r < reste) { reste = r; la = s; } }
            if (la.isEmpty() && !j.hasInfiniteMaterials()) return "Il te manque : " + (q.genre() == Ouvrage.TROUS ? new ItemStack(Registre.PIECES.get(q.objet()).get()).getHoverName().getString() : q.genre() == Ouvrage.CUIVRE ? "la plaque de cuivre" : "le PCB nu"); if (la.isEmpty() && q.genre() == Ouvrage.PCB && (Circuit.de(q.objet()) == null || !Circuit.de(q.objet()).json().equals(q.pcb()))) return "Ce PCB n'existe pas ici"; c.une = la;
            if (!la.isEmpty() && q.genre() == Ouvrage.TROUS) { int[] m = trous(la); if (m[0] - q.l() >= 2) c.rend.add(plaque(q.objet(), m[0] - q.l(), m[1])); if (m[1] - q.p() >= 2 && q.l() >= 2) c.rend.add(plaque(q.objet(), q.l(), m[1] - q.p())); if (j.hasInfiniteMaterials()) c.rend.clear(); }
        } return ecrire(j, h, f, null, w, c, true);
    }
    /** Un circuit qu'on dessoude revient tel quel sur le tapis. */
    static String etaler(ServerPlayer j, Imprimante.Bloc h, Ouvrage de, Runnable pris) { int[] t = Brasage.dessus(h); if (t == null) return "Il lui faut un tapis libre à côté"; Ouvrage w = de.copie(); if (!w.installer(t)) return "Trop grand pour ce tapis"; String non = Brasage.placer(h, new CompoundTag(), w); if (non != null) return non; pris.run(); return ecrire(j, h, h.posee(), null, w, new Compte(), true); }
    private Paillasse() {}
}
