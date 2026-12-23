package nexus;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Pour fabriquer en vrai le bion dessiné à l'établi : les pièces à imprimer, le circuit, la liste de ce qu'il faut (vis comprises) et l'ordre des gestes. Tout sort du même plan. */
public final class Fiche {
    /** Quelques secondes : jamais sur le fil du jeu. */
    public static void ecrire(Plan p, Path d, String nom, Circuit circuit) throws IOException {
        Files.createDirectories(d); for (String f : List.of("coque.stl", "corps.stl", "couvercle.stl", "connecteur.stl", "circuit.kicad_pcb")) Files.deleteIfExists(d.resolve(f));
        List<Runnable> l = new ArrayList<>(); if (p.ouvre()) { l.add(() -> poser(d.resolve("corps.stl"), p.stl(Croquis.CORPS))); l.add(() -> poser(d.resolve("couvercle.stl"), p.stl(Croquis.COUVERCLE))); } else l.add(() -> poser(d.resolve("coque.stl"), p.stl())); if (p.connecteurs().stream().anyMatch(Connecteur::plaque)) l.add(() -> poser(d.resolve("connecteur.stl"), Connecteur.corps().peau(.4, 4_000_000).stl())); l.parallelStream().forEach(Runnable::run);
        if (circuit != null) Files.writeString(d.resolve("circuit.kicad_pcb"), circuit.libre != null ? Dossier.kicad(circuit.libre) : Kicad.ecrire(circuit, p.dessin.carte.nom())); if (circuit != null && circuit.libre != null) { Files.writeString(d.resolve("schema.svg"), Dossier.svg(circuit.libre)); Files.writeString(d.resolve("circuit.txt"), Dossier.texte(circuit.libre)); } Files.writeString(d.resolve("a-lire.txt"), texte(p, circuit != null)); JsonObject o = new JsonObject(); o.add("plan", p.json()); Files.writeString(d.resolve(nom + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(o));
    }
    private static void poser(Path p, byte[] b) { try { Files.write(p, b); } catch (IOException e) { throw new java.io.UncheckedIOException(e); } }
    /** Les vis, aimants et pieds, avec leur nombre : ce qu'on achète ou qu'on sort du tiroir. */
    public static Map<String, Integer> quincaillerie(Plan p) {
        Map<String, Integer> m = new LinkedHashMap<>(); int plaques = 0, petits = 0; for (Connecteur c : p.connecteurs()) if (c.plaque()) plaques++; else petits++;
        if (plaques > 0) { m.put("vis M2 x 6 à tête fraisée, en acier (connecteurs)", 4 * plaques); m.put("aimants Ø 5 x 2", 4 * plaques); } if (petits > 0) m.put("aimants Ø 2 x 2", 8 * petits);
        if (p.dessin != null) { if (p.dessin.carte != null) for (float[] t : p.dessin.carte.trous()) m.merge("vis " + Croquis.vis(t[2]) + " x 6 (circuit)", 1, Integer::sum); int n = 0; var z = new Croquis.Masse(p); for (var a : p.dessin.surFaces(p.mm)) if (a.genre().equals(Croquis.PIEDS)) n += Croquis.pieds(z, a.face()).size(); if (n > 0) m.put("pieds autocollants Ø 8", n); } return m;
    }
    static String texte(Plan p, boolean circuit) {
        Croquis d = p.dessin; boolean ouvre = p.ouvre(), clips = !p.connecteurs().isEmpty(); StringBuilder s = new StringBuilder(p.nom + "\n" + p.mm + " mm, version " + p.version + ", " + String.join(", puis ", p.auteurs) + "\n\nÀ imprimer (en mm, PLA)\n");
        if (ouvre) s.append("- corps.stl, l'ouverture en haut, sans support\n- couvercle.stl, le dehors sur le plateau ; sa lèvre entre dans le corps avec 0,2 mm de jeu de chaque côté\n"); else s.append("- coque.stl\n"); if (p.connecteurs().stream().anyMatch(Connecteur::plaque)) s.append("- connecteur.stl, une fois par connecteur de 28 mm, la face plate sur le plateau\n"); s.append(String.format(Locale.FRENCH, "En plein : %.0f g.%n", p.plastique()));
        s.append("\nComposants\n"); for (var e : p.besoin().entrySet()) if (!e.getKey().equals("coque")) s.append("- ").append(e.getValue()).append(" x ").append(Catalogue.PIECES.get(e.getKey()).nom()).append("\n"); if (d != null && d.carte != null) s.append("- 1 x circuit « ").append(d.carte.nom()).append(" »").append(circuit ? " (circuit.kicad_pcb, à ouvrir et vérifier dans KiCad avant de le commander)" : "").append("\n");
        var q = quincaillerie(p); if (!q.isEmpty()) { s.append("\nVis et aimants\n"); q.forEach((k, n) -> s.append("- ").append(n).append(" x ").append(k).append("\n")); }
        s.append("\nDans l'ordre\n"); int n = 1; s.append(n++).append(". Imprime les pièces et essaie-les à vide, l'une dans l'autre.\n"); if (!p.pieces().isEmpty()) s.append(n++).append(". Soude le circuit et essaie-le sur la table.\n"); if (clips) s.append(n++).append(". Connecteurs : aimants par derrière, plaque dans son logement, 4 vis, puis les 3 fils +5V, DATA et GND.\n"); if (d != null && d.carte != null && !d.carte.trous().isEmpty()) s.append(n++).append(". Visse le circuit sur ses plots : la vis taille son filet, sans forcer.\n"); if (!p.composants.isEmpty()) s.append(n++).append(". Mets chaque composant dans son logement ; un point de colle s'il bouge.\n"); if (ouvre) s.append(n++).append(". Ferme le couvercle et rallume : tout doit marcher comme avant.\n"); if (clips) s.append(n).append(". Approche-le d'un autre bion, dans les quatre sens.\n");
        s.append(String.format(Locale.FRENCH, "%nMasse : %d g · consommation au plus : %d mA%n%nComportement%n%s%n%nPlaces, en mm depuis le coin (largeur, hauteur, profondeur)%n", p.grammes(), p.mA(), p.resume())); for (var c : p.composants) s.append("- ").append(c.piece().nom()).append(" : ").append(c.x()).append(", ").append(c.y()).append(", ").append(c.z()).append(" ; prend ").append(c.dim(0)).append(" x ").append(c.dim(1)).append(" x ").append(c.dim(2)).append("\n");
        s.append(p.connecteursTexte()); var m = p.soucis(); if (!m.isEmpty()) { s.append("\nÀ surveiller\n"); for (var x : m) s.append("- ").append(x.texte()).append("\n"); }
        return s.append("\nPas encore essayé en vrai. Les cotes des composants sont celles de modèles courants : mesure les tiens avant d'imprimer. Les fils et les soudures prennent de la place, le jeu ne la compte pas.\n").toString();
    }
    private Fiche() {}
}
