package nexus;

import com.google.gson.JsonObject;
import java.util.*;

/** Les rayons du magasin. Une pièce d'univers va dans le sien toute seule, d'après ce qu'elle fait ; « famille » dans son fichier passe devant. */
public enum Famille {
    CAPTEURS("Capteurs", "bion-distance"), CONTROLES("Contrôles", "bion-bouton"), LUMIERE("Lumière et écrans", "face-couleur"), SON("Son", "haut-parleur"), ENERGIE("Énergie et chaleur", "batterie"), DONNEES("Radio, câbles, mémoire", "wifi"), ORDIS("Cerveaux et ordinateurs", "ecran-24"),
    BOUGE("Ce qui bouge", "roue-motrice"), ATELIER("Fabriquer et miner", "bobine"), PORTER("À porter", "tenue-veste"), STRUCTURE("Structure", "chassis-384"), COMPOSANTS("Composants", "xiao_s3");
    public final String nom, image; Famille(String nom, String image) { this.nom = nom; this.image = image; }
    /** Chez le joueur : le rayon de chaque pièce, tel que son serveur le dit. */ private static final Map<String, Famille> VUES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Famille> DU_MOD = Map.ofEntries(Map.entry("bion_micro", CAPTEURS), Map.entry("bion_gyro", CAPTEURS), Map.entry("bion_interface", CONTROLES), Map.entry("bion_nfc", CONTROLES), Map.entry("bion_radio", DONNEES), Map.entry("bion_ir", DONNEES), Map.entry("bion_lumiere", LUMIERE), Map.entry("face_rgb", LUMIERE), Map.entry("face_matrice", LUMIERE), Map.entry("face_matrice_16", LUMIERE), Map.entry("face_hologramme", LUMIERE), Map.entry("nid", LUMIERE),
        Map.entry("face_batterie", ENERGIE), Map.entry("dock", ENERGIE), Map.entry("face_tuyau_a", BOUGE), Map.entry("face_tuyau_b", BOUGE), Map.entry("cubion_tuyau", BOUGE), Map.entry("cubion", STRUCTURE));
    static void noter(String id, int n) { VUES.put(id, values()[Math.clamp(n, 0, values().length - 1)]); }
    public static Famille vue(String id) { return Catalogue.PIECES.containsKey(id) ? COMPOSANTS : DU_MOD.getOrDefault(id, VUES.getOrDefault(id, STRUCTURE)); }
    /** Du côté du serveur aussi, qui a les fiches des pièces. */
    static Famille ici(String id) { if (!net.neoforged.fml.util.thread.EffectiveSide.get().isServer() || Catalogue.PIECES.containsKey(id) || DU_MOD.containsKey(id)) return vue(id); var d = Univers.connue(id); return d == null ? vue(id) : lire(id, d.brut()); }
    private static boolean un(JsonObject o, String... l) { for (String k : l) if (o.has(k)) return true; return false; }
    static Famille lire(String id, JsonObject o) {
        String dit = Univers.texte(o, "famille", ""); if (!dit.isEmpty()) try { return valueOf(dit.toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { throw new IllegalStateException("famille parmi " + Arrays.toString(values()).toLowerCase(Locale.ROOT)); }
        JsonObject m = o.has("machine") && o.get("machine").isJsonObject() ? o.getAsJsonObject("machine") : new JsonObject(); String g = Univers.texte(m, "geste", "");
        if (un(o, "ordi", "cerveau")) return ORDIS; if (un(o, "tenue")) return PORTER; if (un(o, "mesure")) return CAPTEURS; if (un(o, "commande", "serrure", "carte", "manette", "telecommande") || un(m, "interrupteur", "redstone", "portail")) return CONTROLES; if (un(o, "son")) return SON;
        if (un(o, "affiche", "rayon", "lumiere", "socle") || un(m, "lampe", "projecteur")) return LUMIERE; if (un(o, "liaison") || un(m, "antenne", "passerelle", "donnee", "deplie") && !m.has("produit") || id.contains(":prise-") && m.size() == 0 || id.contains("dock-")  && m.size() == 0) return DONNEES;
        if (un(m, "appui", "amarrage", "jeu") || Set.of("roue", "moteur", "servo", "bras", "vibreur", "air", "aimant").contains(g)) return BOUGE; if (un(m, "reserve", "produit", "secteur", "chaud", "combustible", "douze", "abri") || Set.of("froid", "chaud", "souffle").contains(g)) return ENERGIE;
        if (un(m, "chaine", "tapis", "foreuse", "fer", "etain", "etabli", "comptoir", "pince", "poseuse", "plateau", "portique", "tete", "bobine", "cuivre", "coques") || un(o, "donne", "broche") || !g.isEmpty()) return ATELIER; return STRUCTURE;
    }
}
