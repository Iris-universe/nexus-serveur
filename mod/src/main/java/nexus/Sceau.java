package nexus;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/**
 * Le sceau : la seule façon de tenir un univers dehors. Un bion vierge et un objet venu de là-bas donnent un sceau à son nom ; posé, engagé par un admin et sous tension, plus aucune porte
 * ne s'ouvre entre nous. Le casser, le débrancher ou le relâcher lève tout. Nos joueurs rentrent toujours, les leurs repartent avec leur sac.
 */
public final class Sceau {
    /** Un sceau engagé, dans sa machine : `cle` = la clé publique de l'univers, `nom` = le sien. */
    record Cible(String cle, String nom) {
        CompoundTag ecrire() { CompoundTag t = new CompoundTag(); t.putString("o", cle); t.putString("u", nom); return t; }
        static Cible lire(CompoundTag t) { return Lien.cleBonne(t.getString("o")) ? new Cible(t.getString("o"), t.getString("u")) : null; }
    }
    /** Livré par le mod : il existe dans tout univers, même un monde solo sans fichiers. */
    static final String ID = "nexus:sceau";
    static com.google.gson.JsonObject piece() { try (var f = new java.io.InputStreamReader(Sceau.class.getResourceAsStream("/pieces/sceau.json"), java.nio.charset.StandardCharsets.UTF_8)) { return com.google.gson.JsonParser.parseReader(f).getAsJsonObject(); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); } }
    private static volatile Map<String, String> bannis = Map.of();
    static void vider() { bannis = Map.of(); }
    /** Un voisin de voisins.json dit lui-même sa clé : tant qu'on ne la sait pas, il attend. */
    static boolean banni(Voisins.Voisin v) { return !bannis.isEmpty() && (v.signe() == null || bannis.containsKey(v.signe())); }

    /** Ce que ce bion scelle, s'il est engagé là où il est : déplacé ou recopié, il faut le réengager. */
    static Cible engage(BlockPos p, Posee x) { CompoundTag s = x.reglage.getCompound("sceau"); return s.contains("la") && s.getLong("la") == p.asLong() ? Cible.lire(s) : null; }
    /** Clic droit : dit ce qu'il scelle ; un admin l'engage ou le relâche. */
    static void toucher(ServerPlayer j, BlockPos p, CadreBE b, Posee x) {
        CompoundTag s = x.reglage.getCompound("sceau"); Cible c = Cible.lire(s); if (c == null) { dire(j, "Sceau vierge : à l'établi, avec un objet venu de l'univers à sceller"); return; } boolean la = engage(p, x) != null; String nom = "« " + Origine.court(c.nom) + " »";
        if (!j.hasPermissions(2)) { dire(j, (la ? "Scelle " : "Pas engagé : ") + nom + ". Un admin de cet univers peut le changer"); return; }
        if (la) s.remove("la"); else { s.putLong("la", p.asLong()); Progres.fait(j, "sceller"); } x.reglage.put("sceau", s); b.setChanged(); Machines.change(b);
        j.level().playSound(null, p, la ? SoundEvents.RESPAWN_ANCHOR_DEPLETE.value() : SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, .7f, .7f);
        dire(j, la ? "Relâché : " + nom + " peut revenir" : Machines.sous(j.serverLevel(), p, x.pose) ? "Engagé : plus aucune porte avec " + nom : "Engagé, mais sans courant : il ne scelle rien");
    }
    private static void dire(ServerPlayer j, String m) { j.displayClientMessage(Component.literal(m).withColor(0xB7A6FF), true); }

    /** Une fois par seconde : qui est tenu dehors en ce moment. Au réveil, le réseau électrique a cinq secondes pour repartir. */
    static void tour(MinecraftServer s) { if (s.getTickCount() % 20 == 3) revoir(s); }
    static void revoir(MinecraftServer s) {
        Map<String, String> m = new HashMap<>(Multivers.bloques()); boolean reveil = s.getTickCount() < 100;
        for (ServerLevel l : s.getAllLevels()) if (!Miroir.cache(Acces.nom(l))) for (var x : Machines.de(l).machines) if (!x.sceaux.isEmpty() && (reveil || Machines.circuit(Courant.de(l), x) != null)) for (Cible c : x.sceaux) m.put(c.cle, c.nom);
        if (m.equals(bannis)) return; Set<String> avant = bannis.keySet(); bannis = Map.copyOf(m); Toile.changer(); if (!avant.containsAll(m.keySet())) for (var v : Voisins.tous()) if (banni(v)) Passager.renvoyer(v, "Cet univers a scellé ses portes au tien");
    }

    /** À l'établi : un sceau vierge et un objet venu d'ailleurs. L'objet y reste. */
    public static final class Recette extends CustomRecipe {
        public Recette(CraftingBookCategory c) { super(c); }
        private static ItemStack faire(CraftingInput g) {
            ItemStack sceau = null, venu = null; for (ItemStack s : g.items()) if (!s.isEmpty()) { if (sceau == null && vierge(s)) sceau = s; else if (venu == null) venu = s; else return ItemStack.EMPTY; }
            Cible c = sceau == null || venu == null ? null : Origine.source(venu); if (c == null) return ItemStack.EMPTY; ItemStack o = CadreBE.objet(sceau.get(Registre.ID_PIECE.get())); CompoundTag t = new CompoundTag(), r = new CompoundTag(); r.put("sceau", c.ecrire()); t.put("r", r); o.set(Registre.DONNEES.get(), CustomData.of(t)); return o;
        }
        private static boolean vierge(ItemStack s) { var r = Univers.role(s.getOrDefault(Registre.ID_PIECE.get(), "")); return r != null && r.sceau() && !Paquet.de(s).copyTag().getCompound("r").contains("sceau"); }
        @Override public boolean matches(CraftingInput g, Level l) { return !l.isClientSide && !faire(g).isEmpty(); }
        @Override public ItemStack assemble(CraftingInput g, HolderLookup.Provider r) { return faire(g); }
        @Override public boolean canCraftInDimensions(int l, int h) { return l * h >= 2; }
        @Override public RecipeSerializer<?> getSerializer() { return Registre.SCEAU_RECETTE.get(); }
    }
    private Sceau() {}
}
