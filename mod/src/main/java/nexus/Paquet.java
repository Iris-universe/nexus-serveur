package nexus;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Un bion repris en main garde ses réglages ; un cubion garde aussi tout ce qu'il contient, à sa place. */
public final class Paquet {
    /** Posée + contenu → objet. Le contenu est noté comme si le cubion n'était pas tourné. */
    static ItemStack fermer(Posee p, List<Posee> dedans) {
        ItemStack s = CadreBE.objet(Ordi.ferme(p.pose.id())); if (s.isEmpty()) return s; CompoundTag t = new CompoundTag();   // un prototype ne se garde pas
        if (!propre(p).isEmpty()) t.put("r", propre(p));
        ListTag l = new ListTag(); int inv = Rot.inverse(p.pose.rot()); int[] mm = p.pose.bion().boiteMm(), pose = tournee(mm, p.pose.rot());
        for (Posee o : dedans) if (!Etabli.prototype(o.pose.id())) l.add(new Posee(Rot.tourner(o.pose.bouger(-p.pose.x(), -p.pose.y(), -p.pose.z()), inv, pose, mm), propre(o)).ecrire());
        if (!l.isEmpty()) t.put("dedans", l);
        if (!t.isEmpty()) s.set(Registre.DONNEES.get(), CustomData.of(t));
        return s;
    }
    /** Repris en main, un bion inventé redémarre : ses compteurs et ses attentes ne suivent pas, et ses pareils s'empilent. */
    private static CompoundTag propre(Posee p) { CompoundTag t = p.reglage.copy(); for (String k : List.of("m", "imp", "bouge", "chaud", "ouvert", "signal", "arret", "fore", "t0", "vu", "compte", "client", "val", "pct", "vr", "noir", "force", "md", "me", "sgt", "sgc", "ray", "vif", "vu", "ent", "env", "envt", "recu", "casse", "quart", "mv", "mp", "mi", "gel", "film", "fy", "maitre", "apprend", "doigts", "ecoute", "rb", "vif", "img", "zone", "W", "marche", "web", "balle", "cookie", "am")) t.remove(k); if (t.contains("sceau")) t.getCompound("sceau").remove("la"); return t; }
    public static List<Posee> ouvrir(Pose p, CustomData d) {
        CompoundTag t = d.copyTag(); List<Posee> l = new ArrayList<>(List.of(new Posee(p, t.getCompound("r")))); if (p.bion() == null) return l; int[] mm = p.bion().boiteMm(), pose = tournee(mm, p.rot());
        for (Posee o : contenu(d)) l.add(new Posee(Rot.tourner(o.pose, p.rot(), mm, pose).bouger(p.x(), p.y(), p.z()), o.reglage));
        return l;
    }
    private static int[] tournee(int[] d, int r) { int[] o = new int[3]; for (var a : net.minecraft.core.Direction.Axis.values()) o[a.ordinal()] = Rot.dim(r, d, a); return o; }
    /** Ce qu'il y a dans un cubion en main (cases 0 à 8). */
    public static List<Posee> contenu(CustomData d) {
        List<Posee> l = new ArrayList<>();
        for (Tag x : d.copyTag().getList("dedans", Tag.TAG_COMPOUND)) { Posee o = Posee.lire((CompoundTag) x); if (o != null) l.add(o); }
        return l;
    }
    public static CustomData de(ItemStack s) { return s.getOrDefault(Registre.DONNEES.get(), CustomData.EMPTY); }
    private Paquet() {}
}
