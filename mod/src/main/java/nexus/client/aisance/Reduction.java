package nexus.client.aisance;

import java.util.*;

/** Combien de fois couper chaque image en deux pour que tout tienne dans ce que ce PC accepte. Rien du jeu ici : la règle s'essaie seule. */
public final class Reduction {
    /** @param l largeur, puis hauteur @param pas largeur et hauteur doivent rester multiples de ça une fois réduites (les pas d'une animation) */ public record Image(String nom, int l, int h) { long points() { return (long) l * h; } }
    private static boolean divisible(Image i, int n) { int k = 1 << n; return i.l % k == 0 && i.h % k == 0 && i.l / k >= 16 && i.h / k >= 16; }
    private static long points(Image i, int n) { return i.points() >> 2 * n; }
    /** nom → nombre de moitiés ; absente : telle quelle. Les plus grandes d'abord : une petite image réduite se voit, une grande presque pas. */
    public static Map<String, Integer> plan(List<Image> images, int cote, long budget) {
        Map<String, Integer> r = new HashMap<>(); long total = 0;
        for (Image i : images) { int n = 0; while (Math.min(i.l, i.h) >> n > cote && divisible(i, n + 1)) n++; if (n > 0) r.put(i.nom, n); total += points(i, n); }
        var file = new PriorityQueue<Image>(Comparator.comparingLong((Image i) -> -points(i, r.getOrDefault(i.nom, 0))).thenComparing(Image::nom));
        for (Image i : images) if (divisible(i, r.getOrDefault(i.nom, 0) + 1)) file.add(i);
        while (total > budget && !file.isEmpty()) { Image i = file.poll(); int n = r.getOrDefault(i.nom, 0); total -= points(i, n) - points(i, n + 1); r.put(i.nom, n + 1); if (divisible(i, n + 2)) file.add(i); }
        return r;
    }
    private Reduction() {}
}
