package nexus.pions;

import com.google.gson.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;

/**
 * Ce qu'un joueur ressent un moment : le son et l'image de SON jeu changent, personne d'autre n'en voit rien. L'univers l'écrit en données (`ressentis` dans regles.json) : quand, et combien, avec des formules.
 * Le jeu ne donne que des quantités de 0 à 1 à des traitements connus ; il les fait toujours entrer et sortir en fondu, et c'est lui qui tient les limites (client/Ressentis). Rien ici ne peut éblouir, clignoter ni monter le volume.
 */
public final class Ressenti {
    /** Ce qu'une formule peut lire. `force` : ce qu'il ressent déjà, une fois le fondu fait. `frisson` : la peur que l'univers met en scène (nexus.Frissons), de 0 à 1. */
    public static final List<String> NOMS = List.of("niveau", "age", "reste", "total", "temps", "musique", "grave", "medium", "aigu", "amis", "jour", "lumiere", "couvert", "eau", "y", "vie", "vitesse", "force", "frisson");
    /** Le son : aigus (étouffés), echo, salle (réverbération), hauteur (1 : normale). */ public static final List<String> SON = List.of("aigus", "echo", "salle", "hauteur");
    /** L'image, toujours de 0 à 1, sauf saturation (1 : normale). */
    public static final List<String> IMAGE = List.of("teinte", "saturation", "chaleur", "arc", "vague", "souffle", "double", "flou", "halo", "ciel", "plantes", "trainee", "voile", "roulis");
    public record Lointain(String son, Formule chance, double pres, double loin, double volume, Formule hauteur) {}

    public final ResourceLocation effet, dimension; public final Formule force; public final double entree, sortie, echoMs, salleS; public final boolean musique; public final int couleur; public final List<Lointain> lointains = new ArrayList<>();
    public final Map<String, Formule> son = new LinkedHashMap<>(), image = new LinkedHashMap<>();

    Ressenti(JsonObject o) {
        effet = nom(o, "effet"); dimension = nom(o, "dimension"); if (effet == null && dimension == null && !o.has("force")) throw non("un effet, une dimension ou une force"); force = f(o, "force", "1");
        entree = Regles.nombre(o, "entree", 3, 1, 600); sortie = Regles.nombre(o, "sortie", 4, 1, 600); JsonObject s = o.has("son") ? o.getAsJsonObject("son") : new JsonObject(), i = o.has("image") ? o.getAsJsonObject("image") : new JsonObject();
        echoMs = Regles.nombre(s, "echo_ms", 180, 40, 207); salleS = Regles.nombre(s, "salle_s", 3, .2, 12); musique = s.has("musique") && s.get("musique").getAsBoolean();
        for (String k : s.keySet()) if (!SON.contains(k) && !Set.of("echo_ms", "salle_s", "musique").contains(k)) throw non("son : « " + k + " » n'existe pas"); for (String k : i.keySet()) if (!IMAGE.contains(k) && !k.equals("couleur")) throw non("image : « " + k + " » n'existe pas");
        for (String k : SON) if (s.has(k)) son.put(k, f(s, k, "0")); for (String k : IMAGE) if (i.has(k)) image.put(k, f(i, k, "0"));
        String c = i.has("couleur") ? i.get("couleur").getAsString() : "#000000"; if (!c.matches("#[0-9a-fA-F]{6}")) throw non("couleur : #rrggbb"); couleur = Integer.parseInt(c.substring(1), 16);
        for (JsonElement e : Regles.liste(o, "lointains")) { JsonObject x = e.getAsJsonObject(); if (lointains.size() >= 16) throw non("16 sons lointains au plus"); double p = Regles.nombre(x, "pres", 8, 2, 64); lointains.add(new Lointain(ResourceLocation.parse(x.get("son").getAsString()).toString(), f(x, "chance", "0.05"), p, Math.max(p, Regles.nombre(x, "loin", 24, 2, 96)), Regles.nombre(x, "volume", .5, 0, 1), f(x, "hauteur", "1"))); }
    }
    private static IllegalArgumentException non(String m) { return new IllegalArgumentException("ressenti : " + m); }
    private static ResourceLocation nom(JsonObject o, String k) { return o.has(k) ? ResourceLocation.parse(o.get(k).getAsString()) : null; }
    private static Formule f(JsonObject o, String k, String d) { return Formule.lire(o.has(k) ? o.get(k).getAsString() : d, NOMS::indexOf); }
}
