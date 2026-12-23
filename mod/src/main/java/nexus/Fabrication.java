package nexus;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Comment une ligne fait un exemplaire : ce qui s'imprime, se taille, se brase et s'assemble. Déduit du modèle qu'on lui donne (un plan, un bion, un cubion garni).
 * Une clé nomme ce qu'on met dans la ligne : l'id d'un composant ou d'une pièce, `forme:…` une coque imprimée, `#filament`, `#etain`, `#cuivre`.
 */
final class Fabrication {
    static final String FILAMENT = "#filament", ETAIN = "#etain", CUIVRE = "#cuivre", FORME = "forme:"; static final int PIECES_MAX = 128;
    /** La forme imprimée qui sert de coque à un bion du mod, et combien (réglage de la régie). */
    record Coque(String piece, int n) {}

    /** Un ensemble : rien ne s'y fabrique, la ligne l'assemble. */ private Ensemble ensemble;
    final CompoundTag modele; final String nom, vu; /** Le bion inventé, sans circuit ni teinte choisie. */ private Plan plan; private String bion; private Coque moule;
    /** Un cubion : sa cage et ce qu'elle contient. */ private String cage; private final List<Posee> dedans = new ArrayList<>(); private int moities = 1;
    /** Ce qui sort de l'imprimante, par id, pour un cubion. */ private final Map<String, Integer> moules = new LinkedHashMap<>();
    /** Plastique d'un exemplaire. 0 : rien à imprimer. */ int grammes; /** Coques toutes faites, à défaut d'imprimante. */ private int coques;
    /** Ce qui se brase ; null : rien. */ Electronique elec; /** Le circuit choisi, ou "". */ String circuit = "";
    /** Ce qui se met à la main, d'un coup, à l'assemblage. */ private final Map<String, Integer> reste = new LinkedHashMap<>();

    /** Lève une phrase si ça ne se fait pas à la chaîne. */
    Fabrication(CompoundTag m, Map<String, Coque> coques) {
        modele = m; Brasage.Fer fer = Univers.fer();
        if (m.contains("ensemble")) { ensemble = Ensemble.lire(m.getCompound("ensemble")); nom = ensemble.nom(); vu = ""; reste.putAll(ensemble.materiaux()); return; }
        if (m.contains("libre")) { libre = Ouvrage.de(m.getString("libre")); if (libre == null || !Univers.ici(m.getString("libre"))) throw new IllegalStateException("Ce circuit n'existe pas ici"); nom = libre.nom; vu = circuit = m.getString("libre"); elec = Electronique.carte(circuit); return; }
        if (m.contains("plan")) {
            plan = Plan.deballer(m.getByteArray("plan")); if (plan == null) throw new IllegalStateException("Plan illisible"); String non = Plan.refus(plan); if (non == null && plan.libre()) { plan = plan.copie(); non = plan.relire(); } if (non != null) throw new IllegalStateException(non);
            nom = plan.nom; vu = Univers.connue(Plans.nom(plan)) != null ? Plans.nom(plan) : ""; grammes = (int) Math.ceil(plan.plastique()); this.coques = plan.coques(); Map<String, Integer> b = plan.besoin(); b.remove("coque"); reste.putAll(b);
        } else if (m.contains("bion")) {
            bion = m.getString("bion"); var b = Catalogue.BIONS.get(bion); if (b == null || b.recette().isEmpty()) throw new IllegalStateException("Ce bion ne se fait pas à la chaîne"); nom = b.nom(); vu = bion; reste.putAll(b.recette()); Integer n = reste.remove("coque"); this.coques = n == null ? 0 : n;
            moule = this.coques == 0 ? null : coques.get(bion); if (moule != null) { var d = Univers.connue(moule.piece); grammes = d == null ? 0 : moule.n * Imprimante.grammes(d.brut()); if (grammes == 0) moule = null; }
        } else {
            cage = m.getString("cubion"); var c = Catalogue.bion(cage); if (c == null || !c.creux() && !cage.equals("cubion")) throw new IllegalStateException("Cubion inconnu ici"); for (Tag t : m.getList("dedans", Tag.TAG_COMPOUND)) { Posee p = Posee.lire((CompoundTag) t); if (p != null) dedans.add(p); }
            if (dedans.isEmpty()) throw new IllegalStateException("Ce cubion est vide"); if (dedans.size() > PIECES_MAX) throw new IllegalStateException(PIECES_MAX + " pièces au plus"); nom = m.contains("nom") ? m.getString("nom") : c.nom(); vu = cage;
            var demi = Montage.moitie(cage); if (demi != null) moities = 2; List<String> l = new ArrayList<>(Collections.nCopies(moities, demi != null ? demi.id() : cage)); for (Posee p : dedans) l.add(p.pose.id());
            for (String k : l) { var d = Univers.connue(k); int g = d == null || !Univers.ici(k) ? 0 : Imprimante.grammes(d.brut()); if (g > 0) { moules.merge(k, 1, Integer::sum); grammes += g; } else reste.merge(k, 1, Integer::sum); } return;
        }
        if (plan != null && plan.libre()) { circuit = plan.dessin.carte.cle(); libre = Ouvrage.de(circuit); elec = Electronique.carte(circuit); plan.dessin.carte.ids().forEach(k -> reste.merge(k, -1, Integer::sum)); reste.values().removeIf(v -> v <= 0); return; }
        // ce qui a des broches se brase ; un seul composant, ou rien à relier, se met à la main
        if (fer != null) { List<String> ids = bion != null ? fer.recettes().getOrDefault(bion, List.of()) : Electronique.aBraser(reste, fer.broches()); if (Electronique.refus(ids) == null) { elec = Electronique.de(ids, fer.broches()); ids.forEach(k -> reste.merge(k, -1, Integer::sum)); reste.values().removeIf(v -> v <= 0); } }
        if (elec != null) chercherCircuits(); String c = m.getString("circuit"); if (circuits.get(c) instanceof Map<String, Integer> r) { circuit = c; elec = Electronique.carte(c); reste.clear(); reste.putAll(r); libre = Ouvrage.de(c); }
    }
    /** Les circuits d'ici qui peuvent remplacer les fils, et ce qui se met alors à la main : ceux faits des mêmes composants, et ceux qu'une recette de montage accepte pour ce bion. */
    private final Map<String, Map<String, Integer>> circuits = new TreeMap<>();
    private void chercherCircuits() {
        for (String k : Univers.connues().keySet()) {
            if (circuits.size() >= 32 || !Univers.ici(k) || Circuit.brasee(k) && !k.contains(Ouvrage.LIBRE) || Circuit.de(k) == null) continue; if (Ouvrage.de(k) instanceof Ouvrage w) { if (w.utiles().equals(elec.ids) || w.bilan().tout() && w.ids().equals(elec.ids)) circuits.put(k, new LinkedHashMap<>(reste)); continue; } var e = Electronique.carte(k); if (e == null) continue; if (e.ids.equals(elec.ids)) { circuits.put(k, new LinkedHashMap<>(reste)); continue; } if (bion == null) continue; List<ItemStack> o = List.of(CadreBE.objet(e.id()), CadreBE.objet(Circuit.finie(k)));
            for (var h : Univers.serveur().getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING)) {
                if (!(h.value() instanceof net.minecraft.world.item.crafting.ShapelessRecipe r) || !(r.getResultItem(Univers.serveur().registryAccess()).getItem() instanceof BionItem i) || !i.id(r.getResultItem(Univers.serveur().registryAccess())).equals(bion) || r.getIngredients().stream().noneMatch(g -> o.stream().anyMatch(g))) continue;
                Map<String, Integer> m = new LinkedHashMap<>(); boolean bon = true, vu = false; for (var g : r.getIngredients()) { if (!vu && o.stream().anyMatch(g)) { vu = true; continue; } List<String> l = new ArrayList<>(); for (ItemStack s : g.getItems()) { String q = cle(s); if (q != null) l.add(q); } if (l.contains("coque")) continue; if (l.isEmpty()) bon = false; else m.merge(l.get(0), 1, Integer::sum); } if (bon) { circuits.put(k, m); break; }
            }
        }
    }
    List<String> circuits() { return List.copyOf(circuits.keySet()); }

    /** Un exemplaire demande quoi, avec ces postes-là. Sans imprimante, on lui donne les coques ; sans fer, l'électronique ; sans fraise, le circuit nu. */
    Map<String, Integer> besoin(boolean imprime, boolean taille, boolean brase) {
        Map<String, Integer> m = new LinkedHashMap<>(); if (imprime && grammes > 0) m.put(FILAMENT, grammes); else { if (coques > 0) m.put("coque", coques); m.putAll(moules); }
        if (elec != null) { if (!brase) m.merge(idElec(), 1, Integer::sum); else { if (!nu().isEmpty()) m.merge(taille ? CUIVRE : circuit, 1, Integer::sum); composants().forEach((k, n) -> m.merge(k, n, Integer::sum)); m.put(ETAIN, elec.points.size()); } }
        reste.forEach((k, n) -> m.merge(k, n, Integer::sum)); return m;
    }
    /** Câblé à la main : il se refait avec sa carte et ses fils. */ private Ouvrage libre;
    /** Le circuit nu que les composants attendent ; "" : aucun. */ String nu() { return libre != null ? "" : circuit; }
    Map<String, Integer> composants() { Map<String, Integer> m = new LinkedHashMap<>(); if (libre != null) { libre.materiaux().forEach((k, n) -> m.put(libre.carte != null && libre.carte.genre() == Ouvrage.CUIVRE && k.equals(libre.carte.objet()) ? CUIVRE : k, n)); return m; } for (String k : elec.ids) m.merge(k, 1, Integer::sum); return m; }
    /** Ce que prend l'assemblage, en plus de ce qui arrive des autres postes. */
    Map<String, Integer> assembler(boolean imprime, boolean brase) { Map<String, Integer> m = new LinkedHashMap<>(reste); if (!imprime || grammes == 0) { if (coques > 0) m.merge("coque", coques, Integer::sum); moules.forEach((k, n) -> m.merge(k, n, Integer::sum)); } if (elec != null && !brase) m.merge(idElec(), 1, Integer::sum); return m; }
    int gestes() { return reste.values().stream().mapToInt(i -> i).sum() + moules.values().stream().mapToInt(i -> i).sum() + (elec == null ? 0 : 1) + (coques > 0 ? 1 : 0); }
    String idElec() { return !circuit.isEmpty() ? Circuit.finie(circuit) : elec.id(); }
    String forme() { return plan == null ? "" : FORME + plan.forme(); }

    // --- les objets -------------------------------------------------------------------------------------------------------------------------
    private static ItemStack regler(ItemStack s, String k, Object v) { CompoundTag t = Paquet.de(s).copyTag(), r = t.getCompound("r"); if (v instanceof Integer i) r.putInt(k, i); else r.putString(k, (String) v); t.put("r", r); s.set(Registre.DONNEES.get(), CustomData.of(t)); return s; }
    /** Ce que l'imprimante sort pour un exemplaire, dans cette teinte. */
    List<ItemStack> coque(int teinte) {
        if (plan != null) return List.of(regler(CadreBE.objet(Plans.inscrire(plan.coque(teinte), false)), "coque", plan.forme())); List<ItemStack> l = new ArrayList<>();
        (moule != null ? Map.of(moule.piece, moule.n) : moules).forEach((k, n) -> { ItemStack s = regler(CadreBE.objet(k), "teinte", teinte); s.setCount(n); l.add(s); }); return l;
    }
    /** Le filament à prendre : la couleur du bion s'il n'en a qu'une et qu'elle est là, sinon la bobine la plus pleine. -1 : pas assez. */
    int teinte(Map<Integer, Integer> f) { if (plan != null && plan.couleurs.length == 1 && f.getOrDefault(plan.couleurs[0], 0) >= grammes) return plan.couleurs[0]; int t = -1, g = grammes - 1; for (var e : f.entrySet()) if (e.getValue() > g) { g = e.getValue(); t = e.getKey(); } return t; }
    boolean cubion() { return cage != null; }
    /** Il sort garni : l'objet entier est envoyé pour le dessin. */ boolean garni() { return cage != null || ensemble != null; }
    String idCoque(int teinte) { return plan != null ? Plans.inscrire(plan.coque(teinte), false) : moule != null ? moule.piece : moules.keySet().iterator().next(); }
    /** Le bion fini. teinte : celle de la coque imprimée, -1 sans ; pris : ce que l'assemblage a consommé. */
    ItemStack finir(int teinte, Map<String, List<ItemStack>> pris) {
        if (ensemble != null) return ensemble.assembler(pris.values().stream().flatMap(List::stream).toList());
        if (seul()) return CadreBE.objet(circuit); if (bion != null) { ItemStack s = CadreBE.objet(bion); if (!circuit.isEmpty()) CarteRecette.noter(s, Circuit.finie(circuit)); return s; }
        if (plan != null) {
            Plan p = plan; if (teinte >= 0) p = plan.dans(plan.coque(teinte)); else for (ItemStack s : pris.getOrDefault(forme(), List.of())) if (Univers.connue(s.getOrDefault(Registre.ID_PIECE.get(), "")) instanceof Univers.Def d && Plans.est(d) && plan.dans(Plan.lire(d.brut().getAsJsonObject("plan"))) instanceof Plan q) p = q;
            // le monde connaît déjà trop de plans : ses couleurs d'origine
            if (Univers.connue(Plans.nom(p)) == null && Plans.compte("")[0] >= Plans.regle.max()) p = plan; ItemStack s = CadreBE.objet(Plans.inscrire(p, false)); if (!circuit.isEmpty()) CarteRecette.noter(s, Circuit.finie(circuit)); return s;
        }
        Map<String, Deque<CompoundTag>> r = new HashMap<>(); pris.forEach((k, l) -> { for (ItemStack s : l) for (int i = 0; i < s.getCount(); i++) r.computeIfAbsent(k, x -> new ArrayDeque<>()).add(Paquet.de(s).copyTag().getCompound("r")); });
        java.util.function.Function<String, CompoundTag> un = k -> { var q = r.get(k); if (q != null && !q.isEmpty()) return q.poll(); CompoundTag t = new CompoundTag(); if (teinte >= 0 && moules.containsKey(k)) t.putInt("teinte", teinte); return t; };
        CompoundTag t = new CompoundTag(), a = un.apply(moities == 2 ? Montage.moitie(cage).id() : cage); if (moities == 2) a = Montage.marier(a, un.apply(Montage.moitie(cage).id())); if (!a.isEmpty()) t.put("r", a); ListTag l = new ListTag();
        // d'un modèle on ne recopie que son dessin : le reste (filament, étain, ouvrage) vient de la vraie pièce
        for (Posee p : dedans) { CompoundTag q = un.apply(p.pose.id()).copy(); if (p.reglage.contains("dessin")) q.put("dessin", p.reglage.get("dessin").copy()); l.add(new Posee(p.pose, q).ecrire()); } t.put("dedans", l); ItemStack s = CadreBE.objet(cage); s.set(Registre.DONNEES.get(), CustomData.of(t)); return s;
    }
    /** La ligne ne fait que ce circuit. */ private boolean seul() { return libre != null && bion == null && plan == null; }
    /** Pour l'écran et le dessin : ce qui sortira. */
    ItemStack apercu() { if (seul()) return CadreBE.objet(circuit); if (ensemble != null) return ensemble.objet(); if (bion != null) return CadreBE.objet(bion); if (plan != null) return Etabli.PlanItem.de(plan, modele.getByteArray("plan")); ItemStack s = CadreBE.objet(cage); CompoundTag t = new CompoundTag(); t.put("dedans", modele.getList("dedans", Tag.TAG_COMPOUND)); s.set(Registre.DONNEES.get(), CustomData.of(t)); return s; }

    // --- lire un objet ------------------------------------------------------------------------------------------------------------------------
    /** Le modèle que cet objet montre ; un texte : pourquoi non ; null : rien à voir. */
    static Object modele(ItemStack s) {
        CompoundTag m = new CompoundTag(); if (Ensemble.de(s) instanceof Ensemble e) { m.put("ensemble", e.nu().ecrire()); return m; } byte[] z = Etabli.PlanItem.octets(s); if (z.length > 0) { if (!Chaine.connu(Plan.deballer(z))) return "Fabrique-le ou essaie-le d'abord une fois à l'établi"; m.putByteArray("plan", z); return m; }
        if (!(s.getItem() instanceof BionItem i) || s.has(Registre.ORIGINE.get()) || i.bion(s) == null) return null; String k = i.id(s); var d = Univers.connue(k); CompoundTag t = Paquet.de(s).copyTag(); String c = t.getCompound("r").getString("circuit");
        if (Paillasse.dans(s) != null) { m.putString("libre", k); return m; } if (d != null && Plans.est(d)) { if (!Univers.ici(k) || !t.getCompound("r").getString("coque").isEmpty()) return null; m.putByteArray("plan", Plan.lire(d.brut().getAsJsonObject("plan")).emballer()); }
        else if (!Paquet.contenu(Paquet.de(s)).isEmpty()) { m.putString("cubion", k); m.put("dedans", t.getList("dedans", Tag.TAG_COMPOUND)); if (s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) m.putString("nom", Plan.propre(s.getHoverName().getString(), 48)); }
        else if (Catalogue.BIONS.containsKey(k) && !Catalogue.BIONS.get(k).recette().isEmpty()) m.putString("bion", k); else return null;
        if (!c.isEmpty()) m.putString("circuit", Circuit.nue(c)); return m;
    }
    /** La clé de cet objet dans une ligne ; null : rien à y faire. */
    static String cle(ItemStack s) {
        if (s.isEmpty()) return null; if (s.getItem() instanceof BionItem i) {
            String k = i.id(s); if (k.isEmpty() || s.has(Registre.ORIGINE.get()) || !Paquet.contenu(Paquet.de(s)).isEmpty()) return null; String f = Etabli.coqueDe(s); if (!f.isEmpty()) return FORME + f; var r = Univers.role(k);
            if (k.startsWith("nexus:elec-") && !Electronique.dans(s).isEmpty()) return Electronique.id(Electronique.dans(s)); if (k.startsWith("nexus:elec-")) return null; return r != null && r.cuivre() ? CUIVRE : r != null && r.bobine() > 0 ? FILAMENT : r != null && r.etain() > 0 ? ETAIN : k; }
        int[] tr = Paillasse.trous(s); if (tr != null && !Arrays.equals(tr, Ouvrage.PLAQUES.get(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()))) return null; var q = BuiltInRegistries.ITEM.getKey(s.getItem()); return q.getNamespace().equals("nexus") && Catalogue.PIECES.containsKey(q.getPath()) ? q.getPath() : null;
    }
    /** Ce qui montre cette clé : une icône. */
    static ItemStack icone(String k) {
        if (k.equals(FILAMENT) || k.equals(ETAIN) || k.equals(CUIVRE)) { String p = Univers.avec(r -> k.equals(FILAMENT) ? r.bobine() > 0 : k.equals(ETAIN) ? r.etain() > 0 : r.cuivre()); return p == null ? ItemStack.EMPTY : CadreBE.objet(p); }
        return Catalogue.PIECES.containsKey(k) ? new ItemStack(Registre.PIECES.get(k).get()) : k.startsWith(FORME) ? new ItemStack(Registre.PIECES.get("coque").get()) : CadreBE.objet(k);
    }
    static String nomDe(String k) { return k.equals(FILAMENT) ? "Filament" : k.equals(ETAIN) ? "Étain" : k.equals(CUIVRE) ? "Plaque de cuivre" : Ensemble.nomDe(k); }
}
