package nexus.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import nexus.*;

/** Les deux écrans du mod : le magasin stellaire et l'étal. Fond nuit, traits fins, une seule couleur vive. */
public final class Ecrans {
    static final int NUIT = 0xF00B0E1A, TRAIT = 0xFF2A3350, CARTE = 0xFF141A2C, SURVOL = 0xFF1E2742, VIF = 0xFFFF9A3D, CLAIR = 0xFFE8ECF8, GRIS = 0xFF8791AD, VERT = 0xFF46BE78;

    public static void magasin(Reseau.MagasinVu v) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MagasinEcran e) e.recevoir(v); else mc.setScreen(new MagasinEcran(v));
    }
    public static void etal(Reseau.EtalVu v) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof EtalEcran e) e.recevoir(v); else mc.setScreen(new EtalEcran(v));
    }

    abstract static class Base extends Screen {
        record Zone(int x, int y, int l, int h, Runnable r) { boolean dans(double a, double b) { return a >= x && a < x + l && b >= y && b < y + h; } }
        final List<Zone> zones = new ArrayList<>();
        int gx, gy, larg, haut;
        Base(String t, int l, int h) { super(Component.literal(t)); larg = l; haut = h; }
        @Override protected void init() { gx = (width - larg) / 2; gy = (height - haut) / 2; }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void renderBackground(GuiGraphics g, int mx, int my, float p) {
            renderTransparentBackground(g);
            g.fill(gx, gy, gx + larg, gy + haut, NUIT); g.renderOutline(gx, gy, larg, haut, TRAIT);
            g.fill(gx, gy, gx + larg, gy + 1, VIF);
        }
        @Override public void render(GuiGraphics g, int mx, int my, float p) { zones.clear(); super.render(g, mx, my, p); dessin(g, mx, my); }
        abstract void dessin(GuiGraphics g, int mx, int my);
        void bouton(GuiGraphics g, int mx, int my, int x, int y, int l, int h, String t, boolean actif, boolean fort, Runnable r) {
            boolean s = actif && mx >= x && mx < x + l && my >= y && my < y + h;
            g.fill(x, y, x + l, y + h, !actif ? CARTE : fort ? (s ? 0xFFFFB56E : VIF) : s ? SURVOL : CARTE);
            if (!fort || !actif) g.renderOutline(x, y, l, h, TRAIT);
            g.drawString(font, t, x + (l - font.width(t)) / 2, y + (h - 8) / 2 + 1, !actif ? 0xFF4A5470 : fort ? 0xFF1A1020 : CLAIR, false);
            if (actif) zones.add(new Zone(x, y, l, h, r));
        }
        void t(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
        String court(String s, int l) { return font.width(s) <= l ? s : font.plainSubstrByWidth(s, l - font.width("…")).stripTrailing() + "…"; }
        /** En entier : un nom trop long s'écrit plus petit, et n'est coupé qu'en dernier. */
        void serre(GuiGraphics g, String s, int x, int y, int l, int c) { float k = Math.min(1, l / (float) Math.max(1, font.width(s))); if (k == 1) { t(g, s, x, y, c); return; } k = Math.max(.7f, k); var p = g.pose(); p.pushPose(); p.translate(x, y + 4 * (1 - k), 0); p.scale(k, k, 1); serre(g, s, 0, 0, (int) (l / k), c); p.popPose(); }
        void droite(GuiGraphics g, String s, int x, int y, int c) { t(g, s, x - font.width(s), y, c); }
        /** Le clic en cours : le droit enlève là où le gauche ajoute. */ static boolean droit;
        @Override public boolean mouseClicked(double x, double y, int b) {
            droit = b == 1; for (Zone z : List.copyOf(zones)) if (z.dans(x, y)) { minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.2f)); z.r.run(); return true; }
            return super.mouseClicked(x, y, b);
        }
        EditBox champ(int x, int y, int l, String v) {
            EditBox e = new EditBox(font, x, y, l, 14, Component.empty()); e.setMaxLength(9); e.setFilter(s -> s.matches("-?\\d*")); e.setValue(v); return addRenderableWidget(e);
        }
        static Integer nombre(EditBox e) { try { return Integer.valueOf(e.getValue()); } catch (NumberFormatException x) { return null; } }
    }

    static class MagasinEcran extends Base {
        Reseau.MagasinVu v; final Map<String, Integer> panier = new LinkedHashMap<>(); EditBox cx, cz, cherche; /** 0 les ensembles, 1 de quoi faire un bion, 2 les pièces, 3 vendre, 4 les demandes du vaisseau. */ int onglet; long recu; int haut0; /** La demande qu'on lit. */ String lue = ""; /** Le rayon ouvert ; null : tout. */ Famille rayon;
        MagasinEcran(Reseau.MagasinVu v) { super("Magasin stellaire", 344, 222); this.v = v; recu = System.currentTimeMillis(); if (Ensembles.tous().isEmpty()) onglet = 1; if (contrats()) onglet = 4; kits = kits(); }
        private boolean contrats() { return v.contrats().contains("offres"); }
        private String pris() { for (var t : v.contrats().getList("offres", 10)) if (((net.minecraft.nbt.CompoundTag) t).getBoolean("pris")) return ((net.minecraft.nbt.CompoundTag) t).getString("id"); return ""; }
        private Set<Famille> fermes() { Set<Famille> f = EnumSet.noneOf(Famille.class); for (String k : v.contrats().getCompound("fermes").getAllKeys()) f.add(Famille.valueOf(k)); return f; }
        /** Le contrat qui ouvre ce rayon. */ private String cle(Famille f) { String c = v.contrats().getCompound("fermes").getString(f.name()); return c.isEmpty() ? "Rayon fermé" : "S'ouvre avec le contrat « " + c + " »"; }
        void recevoir(Reseau.MagasinVu n) { if (n.mot().equals("Commande partie")) panier.clear(); v = n; recu = System.currentTimeMillis(); }
        @Override protected void init() {
            var la = minecraft.player.blockPosition().relative(minecraft.player.getDirection().getClockWise(), 2);   // à sa droite, bien en vue
            String x = cx != null ? cx.getValue() : "" + la.getX(), z = cz != null ? cz.getValue() : "" + la.getZ();
            super.init(); cx = champ(gx + 236, gy + 128, 46, x); cz = champ(gx + 290, gy + 128, 46, z);
            String m = cherche == null ? "" : cherche.getValue(); cherche = new EditBox(font, gx + 8, gy + 26, 214, 14, Component.empty()); cherche.setMaxLength(40); cherche.setHint(Component.literal("Chercher : souder, imprimer, lumière…").withColor(0xFF4A5470)); cherche.setValue(m); cherche.setResponder(q -> haut0 = 0); addRenderableWidget(cherche);
        }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            droite(g, v.solde() + " crédits", gx + larg - 10, gy + 9, VIF); cherche.visible = onglet < 3; cx.visible = cz.visible = onglet < 4; Set<Famille> fermes = fermes();
            String[] noms = {"Ensembles", "En kit", "Pièces", "Vendre", "Contrats"}; int[] l = {60, 38, 42, 46, 52}; int bx = gx + 8; for (int o : contrats() ? new int[]{4, 2, 0, 1, 3} : new int[]{0, 2, 1, 3}) { if (o != (contrats() ? 4 : 0)) bx += 2; int ici = bx; bx += l[o]; int k = o; bouton(g, mx, my, ici, gy + 5, l[o], 15, noms[o], true, onglet == o, () -> { onglet = k; haut0 = 0; }); }
            g.fill(gx + 228, gy + 26, gx + 229, gy + haut - 8, TRAIT);
            if (onglet == 4) { demandes(g, mx, my); return; } ItemStack bulle = ItemStack.EMPTY; Kit kit = null; Famille sous = null; String q = cherche.getValue(); if (onglet < 3) rayons(g, mx, my); /* chercher, c'est dans tout le magasin */ Famille f = q.isBlank() ? rayon : null;
            List<Ensembles.Def> ens = Ensembles.tous().values().stream().filter(e -> e.prix() > 0 && dedans(e, f) && trouve(q, e.nbt().getString("nom") + " " + e.nbt().getString("mots") + " " + e.nbt().getString("effet"))).sorted(Comparator.comparing((Ensembles.Def e) -> Contrats.ferme(fermes, "=" + e.id()) != null).thenComparing(e -> rang(q, e.nbt().getString("nom")))).toList(); List<String> pieces = Catalogue.articles().stream().filter(p -> (f == null || Famille.vue(p) == f) && trouve(q, Catalogue.nom(p) + " " + (Catalogue.bion(p) == null ? "" : Catalogue.bion(p).effet()))).sorted(Comparator.comparing((String p) -> Contrats.ferme(fermes, p) != null).thenComparing(p -> rang(q, Catalogue.nom(p))).thenComparing(Catalogue.PIECES::containsKey)).toList();   // ce qui marche tout de suite d'abord, les composants après
            List<Kit> bions = kits.stream().filter(k -> (f == null || Famille.vue(k.id) == f) && trouve(q, k.nom() + " " + k.effet())).sorted(Comparator.comparing(k -> rang(q, k.nom()))).toList(); int[] combien = {ens.size(), bions.size(), pieces.size()};
            int i = 0, vus = onglet == 0 ? ENS : RANGS, rangs = onglet == 0 ? ens.size() : onglet == 1 ? (bions.size() + 1) / 2 : (pieces.size() + 1) / 2; haut0 = Math.clamp(haut0, 0, Math.max(0, rangs - vus));
            if (onglet < 3 && rangs > vus) { int h = 152, b = h * vus / rangs; g.fill(gx + 224, gy + H0, gx + 226, gy + H0 + h, CARTE); g.fill(gx + 224, gy + H0 + (h - b) * haut0 / (rangs - vus), gx + 226, gy + H0 + (h - b) * haut0 / (rangs - vus) + b, VIF); }
            // rien dans ce rayon, mais dans l'autre oui : un clic y mène
            if (onglet < 3 && rangs == 0) { int y = gy + H0 + 2; for (int o = 0; o < 3; o++) if (combien[o] > 0) { int k = o; bouton(g, mx, my, gx + 8, y, 214, 17, combien[o] + " dans « " + noms[o] + " »", true, false, () -> onglet = k); y += 20; } if (y == gy + H0 + 2) t(g, "Rien de ce nom", gx + 10, gy + H0 + 6, GRIS); }
            if (onglet == 0) for (Ensembles.Def d : ens) { int y = gy + H0 + (i++ - haut0) * 43; if (y < gy + H0 || y > gy + 170) continue; Famille x = Contrats.ferme(fermes, "=" + d.id()); if (ensemble(g, mx, my, gx + 8, y, d)) { bulle = d.objet(); sous = x; } if (x != null) verrou(g, gx + 8, y, 214, 41); }
            else if (onglet == 1) for (Kit k : bions) {
                int x = gx + 8 + i % 2 * 109, y = gy + H0 + (i / 2 - haut0) * 24, rang = i++ / 2 - haut0; if (rang < 0 || rang >= RANGS) continue;
                if (carte(g, mx, my, x, y, k.objet, k.nom(), k.prix + " cr" + (k.reste.isEmpty() ? ", à monter" : " + " + String.join(", ", k.reste.keySet())), 0)) kit = k;
                zones.add(new Zone(x, y, 106, 23, () -> k.achat.forEach(this::mettre)));
            }
            else if (onglet == 2) for (String p : pieces) {
                int x = gx + 8 + i % 2 * 109, y = gy + H0 + (i / 2 - haut0) * 24, rang = i++ / 2 - haut0; if (rang < 0 || rang >= RANGS) continue;
                ItemStack s = CadreBE.objet(p);
                if (carte(g, mx, my, x, y, s, Catalogue.nom(p), Catalogue.prix(p) + (Catalogue.PIECES.containsKey(p) ? " cr, composant" : " cr"), panier.getOrDefault(p, 0))) { bulle = s; sous = Contrats.ferme(fermes, p); }
                if (Contrats.ferme(fermes, p) != null) verrou(g, x, y, 106, 23); else zones.add(new Zone(x, y, 106, 23, () -> ajouter(p)));
            }
            else for (var e : Magasin.RACHAT.entrySet()) {
                int x = gx + 8 + i % 2 * 109, y = gy + 27 + i / 2 * 24; i++;
                ItemStack s = new ItemStack(Magasin.rachete(e.getKey()));
                carte(g, mx, my, x, y, s, s.getHoverName().getString(), e.getValue() + " cr", minecraft.player.getInventory().countItem(s.getItem()));
                zones.add(new Zone(x, y, 106, 23, () -> PacketDistributor.sendToServer(new Reseau.Vendre(e.getKey()))));
            }
            if (onglet == 3) t(g, "Encore " + v.aVendre() + " cr aujourd'hui", gx + 10, gy + haut - 14, GRIS);
            int x = gx + 236, y = gy + 28, n = 0;
            t(g, "Panier", x, y, GRIS);
            for (var e : List.copyOf(panier.entrySet())) {
                if (n >= 6 && panier.size() > 7) { t(g, "… " + (panier.size() - 6) + " autres", x, y + 12 + n * 11, GRIS); break; }
                int yy = y + 12 + n++ * 11; boolean s = mx >= x && mx < x + 100 && my >= yy && my < yy + 11;
                serre(g, e.getValue() + " " + Catalogue.nom(e.getKey()), x, yy, 98, s ? VIF : CLAIR);
                zones.add(new Zone(x, yy, 100, 11, () -> panier.computeIfPresent(e.getKey(), (k, o) -> o > 1 && !hasShiftDown() ? o - 1 : null)));
            }
            if (panier.isEmpty()) t(g, "vide", x, y + 12, 0xFF4A5470);
            t(g, "Livrer en X", x, gy + 117, GRIS); t(g, "Z", gx + 298, gy + 117, GRIS);
            long prix = Magasin.prix(panier); Integer ax = nombre(cx), az = nombre(cz);
            bouton(g, mx, my, x, gy + 147, 100, 17, panier.isEmpty() ? "Commander" : "Commander · " + prix, !panier.isEmpty() && prix <= v.solde() && ax != null && az != null, true, () -> PacketDistributor.sendToServer(new Reseau.Commander(new LinkedHashMap<>(panier), ax, az)));
            int k = 0, ecoule = (int) ((System.currentTimeMillis() - recu) / 1000);
            for (var r : v.routes()) { if (k >= 4) break; int s = r.secondes() - ecoule; t(g, "▲ " + (s > 0 ? s / 60 + ":" + String.format("%02d", s % 60) : "arrive") + " · " + r.x() + " " + r.z(), x, gy + 170 + k++ * 10, s > 0 ? GRIS : VERT); }
            if (!v.mot().isEmpty() && System.currentTimeMillis() - recu < 4000) t(g, font.plainSubstrByWidth(v.mot(), 102), x, gy + haut - 12, VIF);
            if (kit != null) g.renderComponentTooltip(font, kit.bulle(), mx, my); if (sous != null) { var lignes = new ArrayList<Component>(getTooltipFromItem(minecraft, bulle)); lignes.add(1, Component.literal(cle(sous)).withColor(VIF)); g.renderComponentTooltip(font, lignes, mx, my); } else if (!bulle.isEmpty()) g.renderTooltip(font, bulle, mx, my);
        }
        /** Un voile et un cadenas : on voit ce que c'est, on ne l'achète pas encore. Un clic ne fait rien. */
        private void verrou(GuiGraphics g, int x, int y, int l, int h) { var ps = g.pose(); ps.pushPose(); ps.translate(0, 0, 250); g.fill(x + 1, y + 1, x + l - 1, y + h - 1, 0xA00B0E1A); int a = x + l - 13, b = y + h - 12; g.renderOutline(a + 2, b, 5, 6, GRIS); g.fill(a, b + 4, a + 9, b + 10, GRIS); g.fill(a + 4, b + 6, a + 5, b + 8, 0xFF0B0E1A); ps.popPose(); zones.add(0, new Zone(x, y, l, h, () -> {})); }
        /** Ce que le vaisseau demande : la liste à gauche, à droite celle qu'on lit, avec ce que le plateau va faire. */
        private void demandes(GuiGraphics g, int mx, int my) {
            List<net.minecraft.nbt.CompoundTag> l = new ArrayList<>(); for (var t : v.contrats().getList("offres", 10)) l.add((net.minecraft.nbt.CompoundTag) t); String pris = pris(); if (l.stream().noneMatch(t -> t.getString("id").equals(lue))) lue = !pris.isEmpty() ? pris : l.isEmpty() ? "" : l.getFirst().getString("id"); haut0 = Math.clamp(haut0, 0, Math.max(0, l.size() - 4)); int i = 0; net.minecraft.nbt.CompoundTag c = null;
            for (var t : l) { String id = t.getString("id"); if (id.equals(lue)) c = t; int y = gy + 26 + (i++ - haut0) * 43; if (y < gy + 26 || y > gy + 160) continue; boolean sur = mx >= gx + 8 && mx < gx + 222 && my >= y && my < y + 41, a = id.equals(lue);
                g.fill(gx + 8, y, gx + 222, y + 41, a || sur ? SURVOL : CARTE); g.renderOutline(gx + 8, y, 214, 41, t.getBoolean("pris") ? VIF : a ? GRIS : TRAIT); g.fill(gx + 10, y + 2, gx + 47, y + 39, 0xFF4A5578); objet(g, t.getString("image"), gx + 11, y + 3, 2.2f); String prix = "+ " + t.getInt("paie");
                serre(g, t.getString("nom"), gx + 52, y + 4, 164 - font.width(prix), t.getBoolean("pris") ? VIF : CLAIR); droite(g, prix, gx + 218, y + 4, VERT); Component dit = Component.literal(t.getString("demande")); boolean long_ = font.split(dit, 164).size() > 2; float e = long_ ? .75f : 1; int k = 0; var ps = g.pose(); ps.pushPose(); ps.translate(gx + 52, y + 16, 0); ps.scale(e, e, 1); for (var s : font.split(dit, (int) (164 / e))) { if (k == (long_ ? 3 : 2)) break; g.drawString(font, s, 0, 11 * k++, GRIS, false); } ps.popPose(); zones.add(new Zone(gx + 8, y, 214, 41, () -> lue = id)); }
            if (l.isEmpty()) t(g, "Il ne demande rien pour l'instant", gx + 10, gy + 32, GRIS); if (l.size() > 4) { int h = 170, b = h * 4 / l.size(), y = gy + 26 + (h - b) * haut0 / (l.size() - 4); g.fill(gx + 224, y, gx + 226, y + b, VIF); }
            int faits = v.contrats().getList("faits", 8).size(), livres = v.contrats().getInt("livres"); t(g, "Livrés : " + faits + " / " + v.contrats().getInt("tous") + (livres > 0 ? ", et " + livres + " de plus" : ""), gx + 10, gy + haut - 14, GRIS); if (c == null) return;
            int x = gx + 236, y = gy + 28; for (var s : font.split(Component.literal(c.getString("nom")), 100)) { g.drawString(font, s, x, y, CLAIR, false); y += 10; } y += 3; var ps = g.pose(); Set<String> vus = new LinkedHashSet<>(); for (var s : c.getList("cas", 8)) vus.add(Epreuve.clair(s.getAsString())); for (String s : c.getString("aide").split("\\. ")) if (!s.isEmpty()) vus.add(s);
            ps.pushPose(); ps.translate(x, y, 0); ps.scale(.75f, .75f, 1); int n = 0; for (String s : vus) { boolean un = true; for (var q : font.split(Component.literal(s), 124)) { if (n > 110) break; if (un) g.fill(0, n + 2, 3, n + 5, VIF); un = false; g.drawString(font, q, 7, n, GRIS, false); n += 10; } n += 3; } if (!c.getString("limites").isEmpty()) for (var q : font.split(Component.literal(c.getString("limites")), 130)) { g.drawString(font, q, 0, n, VIF, false); n += 10; } ps.popPose();
            int[] o = c.getIntArray("ouvre"); int bas = gy + 150; if (o.length > 0) { t(g, "Ouvre", x, bas + 5, GRIS); for (int k = 0; k < o.length && k < 3; k++) { Famille f = Famille.values()[o[k]]; int px = x + 36 + k * 20; g.fill(px, bas, px + 18, bas + 18, 0xFF333C5C); g.renderItem(image(f), px + 1, bas + 1); if (mx >= px && mx < px + 18 && my >= bas && my < bas + 18) g.renderTooltip(font, Component.literal(f.nom), mx, my); } }
            var pret = c.getCompound("pret"); if (!pret.isEmpty() && !c.getBoolean("pris")) { int k = 0; t(g, "Prêté", x, bas - 15, GRIS); for (String p : pret.getAllKeys()) if (k < 3) { ItemStack s = CadreBE.objet(p); int px = x + 36 + k++ * 20; g.renderItem(s, px + 1, bas - 19); if (mx >= px && mx < px + 18 && my >= bas - 19 && my < bas - 2) g.renderTooltip(font, s, mx, my); } }
            String id = c.getString("id"); boolean ici = c.getBoolean("pris"); bouton(g, mx, my, x, gy + 174, 100, 17, ici ? "Laisser" : "Prendre", true, !ici, () -> PacketDistributor.sendToServer(new Reseau.Prendre(ici ? "" : id)));
            if (ici) { int k = 0; for (var s : font.split(Component.literal(c.getBoolean("geste") ? "Fais-le : il le verra" : "Monte-la sur le plateau d'essai, puis clic dessus"), 130)) { ps.pushPose(); ps.translate(x, gy + 195 + 8 * k++, 0); ps.scale(.75f, .75f, 1); g.drawString(font, s, 0, 0, VERT, false); ps.popPose(); } }
            else { if (!v.mot().isEmpty()) t(g, court(v.mot(), 102), x, gy + haut - 14, VIF); }
        }
        private void objet(GuiGraphics g, String id, int x, int y, float k) { ItemStack s = id.startsWith("minecraft:") ? new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id))) : CadreBE.objet(id); if (s.isEmpty()) return; var ps = g.pose(); ps.pushPose(); ps.translate(x, y, 0); ps.scale(k, k, 1); g.renderItem(s, 0, 0); ps.popPose(); }
        /** Un bion qui se fait à la table : ce que le magasin en vend, et ce qu'on apporte. Lu dans les recettes du jeu, donc rien à tenir à jour. */
        private record Kit(String id, ItemStack objet, Map<String, Integer> achat, Map<String, Integer> reste, long prix) {
            String nom() { return objet.getHoverName().getString(); }
            String effet() { var b = objet.getItem() instanceof BionItem i ? i.bion(objet) : null; return b == null ? "" : b.effet(); }
            List<Component> bulle() {
                List<Component> l = new ArrayList<>(); l.add(objet.getHoverName()); if (!effet().isEmpty()) l.addAll(BionItem.lignes(effet()));
                achat.forEach((k, n) -> l.add(Component.literal(n + " × " + Catalogue.nom(k)).withColor(CLAIR))); reste.forEach((k, n) -> l.add(Component.literal(n + " × " + k + " · à toi de l'apporter").withColor(VIF))); l.add(Component.literal("Puis tout ensemble, à la table").withColor(GRIS)); return l;
            }
        }
        private List<Kit> kits;
        private static List<Kit> kits() {
            Map<String, Kit> m = new LinkedHashMap<>(); var jeu = Minecraft.getInstance();
            for (var r : jeu.level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING)) {
                ItemStack o = r.value().getResultItem(jeu.level.registryAccess()); if (!(o.getItem() instanceof BionItem b) || b.bion(o) == null || r.value().isSpecial()) continue; Map<String, Integer> achat = new LinkedHashMap<>(), reste = new LinkedHashMap<>(); long prix = 0; boolean simple = true;
                for (var i : r.value().getIngredients()) { if (i.isEmpty()) continue; ItemStack[] l = i.getItems(); if (l.length != 1 || l[0].getItem() instanceof BionItem) { simple = false; break; } var k = BuiltInRegistries.ITEM.getKey(l[0].getItem()); int p = k.getNamespace().equals("nexus") ? Catalogue.prix(k.getPath()) : 0; if (p > 0) { achat.merge(k.getPath(), 1, Integer::sum); prix += p; } else reste.merge(l[0].getHoverName().getString(), 1, Integer::sum); }
                if (simple && !achat.isEmpty()) m.putIfAbsent(b.id(o), new Kit(b.id(o), o, achat, reste, prix));
            }
            List<Kit> l = new ArrayList<>(m.values()); l.sort(Comparator.comparing((Kit k) -> !k.reste.isEmpty()).thenComparing(k -> !k.nom().startsWith("Bion")).thenComparingLong(Kit::prix)); return l;
        }
        private static final int RANGS = 6, ENS = 3;
        /** Le haut de la liste, sous les rayons. */ private static final int H0 = 63;
        /** Un ensemble est dans tous les rayons où il a une pièce ; les pièces de structure ne comptent que s'il n'a que ça. */
        private static final Map<String, Set<Famille>> ENSEMBLES = new HashMap<>();
        private static boolean dedans(Ensembles.Def d, Famille f) { if (f == null) return true; Ensemble e = d.ensemble(); if (e == null) return false; return ENSEMBLES.computeIfAbsent(d.id(), k -> { Set<Famille> s = EnumSet.noneOf(Famille.class); for (String m : e.materiaux().keySet()) s.add(Famille.vue(m)); if (s.size() > 1) s.remove(Famille.STRUCTURE); return s; }).contains(f); }
        /** Une image par rayon ; son nom sous la souris. */
        private void rayons(GuiGraphics g, int mx, int my) {
            Famille[] l = Famille.values(); for (int i = -1; i < l.length; i++) { Famille k = i < 0 ? null : l[i]; int x = gx + 8 + (i + 1) * 214 / (l.length + 1), y = gy + 43, w = 214 / (l.length + 1); boolean sur = mx >= x && mx < x + w && my >= y && my < y + 17; g.fill(x, y, x + w - 1, y + 17, rayon == k ? VIF : sur ? 0xFF4A5578 : 0xFF333C5C);
                if (k == null) t(g, "∞", x + (w - font.width("∞")) / 2, y + 5, rayon == k ? 0xFF1A1020 : CLAIR); else { var ps = g.pose(); ps.pushPose(); ps.translate(x + (w - 14) / 2f, y + 1.5f, 0); ps.scale(.875f, .875f, 1); g.renderItem(image(k), 0, 0); ps.popPose(); } boolean clos = k != null && v.contrats().getCompound("fermes").contains(k.name()); if (clos) { var ps = g.pose(); ps.pushPose(); ps.translate(0, 0, 200); g.fill(x, y, x + w - 1, y + 17, 0xA00B0E1A); g.renderOutline(x + w - 8, y + 9, 4, 4, CLAIR); g.fill(x + w - 9, y + 11, x + w - 3, y + 16, CLAIR); ps.popPose(); } zones.add(new Zone(x, y, w, 17, () -> { rayon = k; haut0 = 0; cherche.setValue(""); })); if (sur) g.renderComponentTooltip(font, clos ? List.of(Component.literal(k.nom), Component.literal(cle(k)).withColor(VIF)) : List.of(Component.literal(k == null ? "Tout" : k.nom)), mx, my); }
        }
        private static ItemStack image(Famille f) { if (Catalogue.PIECES.containsKey(f.image)) return CadreBE.objet(f.image); for (String p : Catalogue.venues().keySet()) if (p.endsWith(":" + f.image)) return CadreBE.objet(p); return ItemStack.EMPTY; }
        private void ajouter(String cle) { mettre(cle, 1); }
        /** Clic : n de plus ; clic droit : n de moins ; Maj : huit fois. */
        private void mettre(String cle, int n) { int k = Math.min(Magasin.PAR_LIGNE, panier.getOrDefault(cle, 0) + (droit ? -n : n) * (hasShiftDown() ? 8 : 1)); if (k > 0) panier.put(cle, k); else panier.remove(cle); }
        /** Sans accents ni majuscules, tous les mots tapés doivent y être. */
        /** Ce qu'on cherche est dans son nom : d'abord. « air » n'est pas « éclaire ». -1 : son nom exact, 0 : des mots entiers du nom, 1 : dans le nom, 2 : ailleurs. */
        private static int rang(String q, String nom) { String n = simple(nom).replaceFirst("^bion ", ""), s = simple(q).strip().replaceFirst("^bion ", ""); /* « buzzer » ou « bion buzzer » : le bion, pas le composant */ if (s.isEmpty()) return 0; if (n.equals(s)) return -1; List<String> mots = List.of(n.split("[^a-z0-9]+")); int r = 0; for (String m : s.split("\\s+")) r = Math.max(r, mots.contains(m) ? 0 : n.contains(m) ? 1 : 2); return r; }
        private static boolean trouve(String q, String ou) { String t = simple(ou); for (String m : simple(q).split("\\s+")) if (!t.contains(m)) return false; return true; }
        private static String simple(String s) { return java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").strip(); }
        /** Son image, son nom, ce qu'il y a dedans, son prix. Avec toutes ses pièces dans le sac, on peut le monter sans payer. */
        private boolean ensemble(GuiGraphics g, int mx, int my, int x, int y, Ensembles.Def d) {
            Ensemble e = d.ensemble(); if (e == null) return false; String cle = "=" + d.id(); int n = panier.getOrDefault(cle, 0); boolean sur = mx >= x && mx < x + 214 && my >= y && my < y + 41, monte = e.manque(minecraft.player).isEmpty(), dans = monte && mx >= x + 168 && mx < x + 211 && my >= y + 26;
            g.fill(x, y, x + 214, y + 41, sur && !dans ? SURVOL : CARTE); g.renderOutline(x, y, 214, 41, n > 0 ? VIF : TRAIT); g.fill(x + 2, y + 2, x + 39, y + 39, 0xFF4A5578); var ps = g.pose(); ps.pushPose(); ps.translate(x + 3, y + 3, 0); ps.scale(2.2f, 2.2f, 1); g.renderItem(d.objet(), 0, 0); ps.popPose();
            serre(g, e.nom(), x + 42, y + 4, 164 - font.width(d.prix() + " cr"), CLAIR); droite(g, d.prix() + " cr", x + 210, y + 4, VIF); StringJoiner l = new StringJoiner(", "); e.materiaux().forEach((k, q) -> { String z = Ensemble.nomDe(k).replaceFirst("^Bion ", ""); l.add((q > 1 ? q + " × " : "") + (l.length() == 0 ? z.substring(0, 1).toUpperCase(Locale.ROOT) : z.substring(0, 1).toLowerCase(Locale.ROOT)) + z.substring(1)); }); var t = font.split(Component.literal(l.toString()), monte ? 122 : n > 0 ? 146 : 166);
            for (int i = 0; i < Math.min(2, t.size()); i++) { g.drawString(font, t.get(i), x + 42, y + 16 + 11 * i, GRIS, false); if (i == 1 && t.size() > 2) t(g, "…", x + 44 + font.width(t.get(1)), y + 27, GRIS); }
            if (monte) bouton(g, mx, my, x + 168, y + 25, 43, 13, "Monter", true, false, () -> PacketDistributor.sendToServer(new Reseau.EnsembleGeste(4, net.minecraft.core.BlockPos.ZERO, 0, d.id()))); if (n > 0) droite(g, "×" + n, x + 210, monte ? y + 15 : y + 28, VIF); zones.add(new Zone(x, y, 214, 41, () -> ajouter(cle))); return sur && !dans;
        }
        @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { haut0 -= (int) Math.signum(dy); return true; }
        boolean carte(GuiGraphics g, int mx, int my, int x, int y, ItemStack s, String nom, String prix, int n) {
            boolean sur = mx >= x && mx < x + 106 && my >= y && my < y + 23;
            g.fill(x, y, x + 106, y + 23, sur ? SURVOL : CARTE); g.renderOutline(x, y, 106, 23, n > 0 ? VIF : TRAIT); g.renderItem(s, x + 4, y + 3);
            serre(g, nom, x + 24, y + 3, 80, CLAIR); t(g, prix, x + 24, y + 13, GRIS); if (n > 0) droite(g, "×" + n, x + 102, y + 13, VIF);
            return sur;
        }
    }

    static class EtalEcran extends Base {
        Reseau.EtalVu v; EditBox prix; int n = 1;
        EtalEcran(Reseau.EtalVu v) { super("Étal", 200, 118); this.v = v; }
        void recevoir(Reseau.EtalVu x) { v = x; n = Math.max(1, Math.min(n, Math.min(64, v.stock()))); }
        @Override protected void init() { super.init(); if (v.aMoi()) prix = champ(gx + 12, gy + 78, 60, "" + v.prix()); }
        @Override void dessin(GuiGraphics g, int mx, int my) {
            t(g, v.aMoi() ? "Ton étal" : "Étal de " + v.nom(), gx + 12, gy + 10, CLAIR); droite(g, v.solde() + " cr", gx + larg - 12, gy + 10, VIF);
            if (v.article().isEmpty()) t(g, v.aMoi() ? "Clique avec un objet en main" : "Rien à vendre", gx + 12, gy + 40, GRIS);
            else {
                g.fill(gx + 12, gy + 28, gx + 40, gy + 56, CARTE); g.renderOutline(gx + 12, gy + 28, 28, 28, TRAIT); g.renderItem(v.article(), gx + 18, gy + 34);
                t(g, font.plainSubstrByWidth(v.article().getHoverName().getString(), 138), gx + 48, gy + 31, CLAIR);
                t(g, v.prix() + " cr l'unité · " + v.stock() + " en stock", gx + 48, gy + 44, GRIS);
                if (mx >= gx + 12 && mx < gx + 40 && my >= gy + 28 && my < gy + 56) g.renderTooltip(font, v.article(), mx, my);
            }
            if (v.aMoi()) {
                t(g, "Prix", gx + 12, gy + 66, GRIS); Integer p = nombre(prix);
                bouton(g, mx, my, gx + 80, gy + 76, 60, 17, "Changer", p != null && p >= 1 && p <= 1_000_000, true, () -> PacketDistributor.sendToServer(new Reseau.Etal(v.pos(), 0, p)));
                t(g, "Accroupi + clic : reprendre", gx + 12, gy + 102, GRIS);
            } else if (v.stock() > 0) {
                bouton(g, mx, my, gx + 12, gy + 76, 17, 17, "-", n > 1, false, () -> n = Math.max(1, n - (hasShiftDown() ? 8 : 1)));
                t(g, "" + n, gx + 40 - font.width("" + n) / 2, gy + 81, CLAIR);
                bouton(g, mx, my, gx + 51, gy + 76, 17, 17, "+", n < Math.min(64, v.stock()), false, () -> n = Math.min(Math.min(64, v.stock()), n + (hasShiftDown() ? 8 : 1)));
                bouton(g, mx, my, gx + 80, gy + 76, 108, 17, "Acheter · " + v.prix() * n, v.prix() * n <= v.solde(), true, () -> PacketDistributor.sendToServer(new Reseau.Etal(v.pos(), n, v.prix())));
            }
            if (!v.mot().isEmpty()) droite(g, v.mot(), gx + larg - 12, gy + 102, VIF);
        }
    }
    static ItemStack objet(String m, String id) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(m, id))); }
    private Ecrans() {}
}
