package nexus.pions;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Un carré de 64 × 64 colonnes de VRAIS blocs, à une finesse donnée : niveau 0, un bloc par maille ; puis 2, 4, 8, 16. Chaque colonne est une suite de tronçons (la même matière sur une hauteur), du bas vers le haut ;
 * au-dessus du dernier, l'air du plein jour. Une matière est un état de bloc et la lumière qu'il y fait. Ce que personne ne peut voir (roche enterrée, grottes sans jour) devient {@link #PLEIN} : il ne reste que des surfaces.
 */
public final class Volume {
    public static final int COTE = 64, NIVEAUX = 5, /** De la matière qu'on ne voit pas. */ PLEIN = -1, /** Une colonne pas encore fabriquée. */ RIEN = -2, AIR = 0xF0, HAUT_MAX = 1024;
    public static int pas(int n) { return 1 << n; } public static int cote(int n) { return COTE << n; }
    /** État de bloc (numéro d'ici) et lumière (ciel << 4 | blocs). */ public static int cle(int etat, int lumiere) { return etat << 8 | lumiere; }
    public final int niveau, x, z, /** Le bas du monde et sa hauteur, en blocs. */ bas, haut;
    int[] matieres; char[] quoi, combien; int[] debut; String[] biomes; byte[] biome;
    /** Niveau 0 : une empreinte par chunk, 0 s'il n'existe pas ; sert à savoir si un bloc a changé. */ long[] empreintes = new long[16];
    Volume(int n, int x, int z, int bas, int haut) { niveau = n; this.x = x; this.z = z; this.bas = bas; this.haut = haut; }
    int mailles() { return haut >> niveau; }
    /** Le même paysage, bloc pour bloc : ni l'ordre des matières ni ce qui est caché ne comptent. */
    boolean pareil(Volume v) {
        if (bas != v.bas || haut != v.haut || !Arrays.equals(debut, v.debut) || !Arrays.equals(combien, v.combien) || quoi.length != v.quoi.length) return false;
        for (int i = 0; i < quoi.length; i++) if (matieres[quoi[i]] != v.matieres[v.quoi[i]]) return false;
        for (int i = 0; i < biome.length; i++) if (!biomes[biome[i] & 255].equals(v.biomes[v.biome[i] & 255])) return false; return true;
    }

    // --- ce qu'est un état de bloc, vu de loin ----------------------------------------------------------------------------------
    public static final byte VIDE = 0, /** Cache tout ce qui est derrière. */ OPAQUE = 1, /** Du volume, mais ajouré ou pas tout à fait un cube : feuilles, verre, dalles. */ GROS = 2, EAU = 3, /** Fleurs, torches, barrières : visibles de près seulement. */ MENU = 4;
    private static byte[] natures = new byte[0]; private static boolean[] troncs = new boolean[0];
    static synchronized void apprendre() {
        int n = Block.BLOCK_STATE_REGISTRY.size(); if (natures.length == n) return; byte[] t = new byte[n]; boolean[] b = new boolean[n]; for (int i = 0; i < n; i++) { BlockState s = Block.BLOCK_STATE_REGISTRY.byId(i); if (s == null) continue; try { t[i] = nature(s); b[i] = s.is(BlockTags.LOGS); } catch (RuntimeException e) { t[i] = MENU; } } troncs = b; natures = t;
    }
    private static byte nature(BlockState s) {
        if (s.getBlock() instanceof LiquidBlock) return EAU; if (s.isAir() || s.getRenderShape() == RenderShape.INVISIBLE) return VIDE; if (s.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) return OPAQUE;
        double v = 0; for (var a : s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) v += a.getXsize() * a.getYsize() * a.getZsize(); return v >= .4 && s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) || v >= .4 && !s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() ? GROS : MENU;
    }
    static byte nature(int cle) { return cle == PLEIN ? OPAQUE : cle == RIEN ? VIDE : natures[cle >>> 8]; }
    private static boolean tronc(int cle) { return cle >= 0 && troncs[cle >>> 8]; }

    // --- d'une grille à des tronçons, et retour -----------------------------------------------------------------------------------
    /** Toutes les mailles, colonne par colonne : [(z * 64 + x) * mailles + y]. */
    int[] grille() { int h = mailles(); int[] g = new int[COTE * COTE * h]; for (int c = 0; c < COTE * COTE; c++) colonne(c, g, c * h); return g; }
    void colonne(int c, int[] g, int o) { int fin = o + mailles(); for (int i = debut[c]; i < debut[c + 1]; i++) { int m = matieres[quoi[i]]; for (int k = combien[i]; k > 0; k--) g[o++] = m; } Arrays.fill(g, o, fin, AIR); }
    boolean vide(int c) { return debut[c + 1] > debut[c] && matieres[quoi[debut[c]]] == RIEN; }
    void ranger(int[] g) {
        int h = mailles(); var ids = new LinkedHashMap<Integer, Integer>(); debut = new int[COTE * COTE + 1]; char[] q = new char[1 << 14], n = new char[1 << 14]; int t = 0;
        for (int c = 0; c < COTE * COTE; c++) { debut[c] = t; int o = c * h, f = o + h; while (f > o && g[f - 1] == AIR) f--; for (int i = o; i < f; ) { int j = i + 1; while (j < f && g[j] == g[i]) j++; if (t == q.length) { q = Arrays.copyOf(q, 2 * t); n = Arrays.copyOf(n, 2 * t); } q[t] = (char) (int) ids.computeIfAbsent(g[i], k -> ids.size()); n[t++] = (char) (j - i); i = j; } }
        debut[COTE * COTE] = t; quoi = Arrays.copyOf(q, t); combien = Arrays.copyOf(n, t); matieres = ids.keySet().stream().mapToInt(i -> i).toArray();
    }
    /** Les grottes sans jour deviennent de la matière, sauf leur entrée : à {@link #ENTREE} blocs du jour, on y voit encore quelque chose. */
    private static void boucher(int[] g, int h) {
        int l = COTE, dz = l * h; int[] f = new int[1 << 14]; int n = 0; byte[] vu = new byte[g.length]; for (int i = 0; i < g.length; i++) if (g[i] >= 0 && nature(g[i]) != OPAQUE) { if ((g[i] & 0xF0) != 0) vu[i] = 1; else vu[i] = 2; }
        for (int i = 0; i < g.length; i++) if (vu[i] == 1) { int c = i / h, y = i % h, x = c % l, z = c / l; if (y > 0 && vu[i - 1] == 2 || y < h - 1 && vu[i + 1] == 2 || x > 0 && vu[i - h] == 2 || x < l - 1 && vu[i + h] == 2 || z > 0 && vu[i - dz] == 2 || z < l - 1 && vu[i + dz] == 2) { if (n == f.length) f = Arrays.copyOf(f, 2 * n); f[n++] = i; } }
        for (int a = 0, pas = 0; pas < ENTREE && a < n; pas++) for (int fin = n; a < fin; a++) { int i = f[a], c = i / h, y = i % h, x = c % l, z = c / l; if (n + 6 > f.length) f = Arrays.copyOf(f, 2 * f.length); if (y > 0 && vu[i - 1] == 2) { vu[i - 1] = 1; f[n++] = i - 1; } if (y < h - 1 && vu[i + 1] == 2) { vu[i + 1] = 1; f[n++] = i + 1; } if (x > 0 && vu[i - h] == 2) { vu[i - h] = 1; f[n++] = i - h; } if (x < l - 1 && vu[i + h] == 2) { vu[i + h] = 1; f[n++] = i + h; } if (z > 0 && vu[i - dz] == 2) { vu[i - dz] = 1; f[n++] = i - dz; } if (z < l - 1 && vu[i + dz] == 2) { vu[i + dz] = 1; f[n++] = i + dz; } }
        for (int i = 0; i < g.length; i++) if (vu[i] == 2) g[i] = PLEIN;
    }
    private static final int ENTREE = 14;
    /** La matière entourée de matière ne se voit pas. l, h : colonnes par côté et mailles de haut ; au bord on garde. */
    static void cacher(int[] g, int l, int h) {
        boolean[] o = new boolean[g.length]; for (int i = 0; i < g.length; i++) o[i] = nature(g[i]) == OPAQUE; int dz = l * h;
        for (int z = 1; z < l - 1; z++) for (int x = 1; x < l - 1; x++) { int c = (z * l + x) * h; for (int y = 0; y < h; y++) { int i = c + y; if (o[i] && (y == 0 || o[i - 1]) && y < h - 1 && o[i + 1] && o[i - h] && o[i + h] && o[i - dz] && o[i + dz]) g[i] = PLEIN; } }
    }

    // --- niveau 0 : seize chunks tels qu'ils sont sur le disque ---------------------------------------------------------------------
    /** modele : le même carré venu d'ailleurs, pour les chunks qui n'existent pas encore ici ; null s'il n'y en a pas. Rend null si rien n'existe. */
    static Volume lire(int x, int z, int bas, int haut, CompoundTag[] chunks, Volume modele) {
        apprendre(); Volume v = new Volume(0, x, z, bas, haut); int[] g = new int[COTE * COTE * haut]; var noms = new ArrayList<String>(); v.biome = new byte[256]; boolean un = false;
        for (int k = 0; k < 16; k++) {
            int cx = (k & 3) * 16, cz = (k >> 2) * 16; CompoundTag t = chunks[k]; if (t != null && fini(t)) { v.chunk(g, cx, cz, t, noms); v.empreintes[k] = empreinte(t); un = true; continue; }
            boolean la = modele != null && !modele.vide(cz * COTE + cx); un |= la; for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) { int c = (cz + j) * COTE + cx + i; if (la) modele.colonne(c, g, c * haut); else Arrays.fill(g, c * haut, (c + 1) * haut, RIEN); }
            if (la) { v.empreintes[k] = modele.empreintes[k]; for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) { int b = (cz / 4 + j) * 16 + cx / 4 + i; v.biome[b] = (byte) nom(noms, modele.biomes[modele.biome[b] & 255]); } }
        }
        if (!un) return null; if (noms.isEmpty()) noms.add("minecraft:plains"); v.biomes = noms.toArray(new String[0]); boucher(g, haut); cacher(g, COTE, haut); v.ranger(g); return v;
    }
    static boolean fini(CompoundTag t) { String s = t.getString("Status"); return s.equals("minecraft:full") || s.equals("full"); }
    private static int nom(List<String> l, String n) { int i = l.indexOf(n); if (i < 0 && l.size() < 256) { i = l.size(); l.add(n); } return Math.max(i, 0); }
    /** Les blocs d'un chunk, sans la lumière ni rien qui bouge tout seul. Bloc par bloc : en relisant un chunk, le jeu change l'ordre de sa palette. */
    static long empreinte(CompoundTag t) {
        long h = 1; ListTag l = t.getList("sections", Tag.TAG_COMPOUND); for (int i = 0; i < l.size(); i++) { CompoundTag b = l.getCompound(i).getCompound("block_states"); ListTag p = b.getList("palette", Tag.TAG_COMPOUND); if (p.isEmpty()) continue; int[] n = new int[p.size()]; for (int k = 0; k < n.length; k++) n[k] = p.getCompound(k).hashCode(); long[] d = b.getLongArray("data"); boolean un = true; for (int k = 1; k < n.length; k++) un &= n[k] == n[0];
            h = h * 31 + l.getCompound(i).getByte("Y"); if (d.length == 0 || un) { h = (h ^ n[0]) * 0x9E3779B97F4A7C15L; h ^= h >>> 29; continue; } int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(n.length - 1)), par = 64 / bits, m = (1 << bits) - 1, avant = n[0], fois = 0; for (int k = 0; k < 4096; k++) { int w = (int) (d[k / par] >>> (k % par) * bits) & m, v = w < n.length ? n[w] : 0; if (v == avant) { fois++; continue; } h = (h ^ avant * 31L + fois) * 0x9E3779B97F4A7C15L; h ^= h >>> 29; avant = v; fois = 1; } if (fois == 4096) h = (h ^ avant) * 0x9E3779B97F4A7C15L; else h = (h ^ avant * 31L + fois) * 0x9E3779B97F4A7C15L; h ^= h >>> 29; } return h == 0 ? 1 : h;
    }
    private void chunk(int[] g, int cx, int cz, CompoundTag t, List<String> noms) {
        var blocs = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(); ListTag l = t.getList("sections", Tag.TAG_COMPOUND); int n = haut >> 4; CompoundTag[] s = new CompoundTag[n + 1]; for (int i = 0; i < l.size(); i++) { CompoundTag q = l.getCompound(i); int k = q.getByte("Y") - (bas >> 4); if (k >= 0 && k <= n) s[k] = q; }
        // le jour descend : une tranche sans lumière écrite prolonge celle du dessus, jusqu'au premier bloc opaque
        int[] jour = new int[256]; Arrays.fill(jour, 15); int[] etats = new int[4096];
        for (int k = n - 1; k >= 0; k--) {
            CompoundTag q = s[k]; Arrays.fill(etats, 0); byte[] ciel = null, feu = null;
            if (q != null) {
                CompoundTag b = q.getCompound("block_states"); ListTag p = b.getList("palette", Tag.TAG_COMPOUND); int[] pal = new int[Math.max(1, p.size())]; for (int i = 0; i < p.size(); i++) { BlockState e = NbtUtils.readBlockState(blocs, p.getCompound(i)); if (!e.getFluidState().isEmpty() && natures[Block.BLOCK_STATE_REGISTRY.getId(e)] == MENU) e = e.getFluidState().createLegacyBlock(); pal[i] = Block.BLOCK_STATE_REGISTRY.getId(e); }
                long[] d = b.getLongArray("data"); if (d.length == 0) Arrays.fill(etats, pal[0]); else { int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(pal.length - 1)), par = 64 / bits; long m = (1L << bits) - 1; for (int i = 0; i < 4096; i++) { int w = (int) (d[i / par] >>> (i % par) * bits & m); etats[i] = w < pal.length ? pal[w] : 0; } }
                if (q.contains("SkyLight", Tag.TAG_BYTE_ARRAY)) ciel = q.getByteArray("SkyLight"); if (q.contains("BlockLight", Tag.TAG_BYTE_ARRAY)) feu = q.getByteArray("BlockLight"); if (ciel != null && ciel.length != 2048) ciel = null; if (feu != null && feu.length != 2048) feu = null;
            }
            for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) {
                int c = ((cz + j) * COTE + cx + i) * haut + k * 16, o = j << 4 | i, a = jour[o];
                for (int y = 15; y >= 0; y--) { int w = y << 8 | o, e = etats[w]; boolean dur = natures[e] == OPAQUE; if (ciel != null) a = ciel[w >> 1] >> (w & 1) * 4 & 15; else if (dur) a = 0; int f = feu == null ? 0 : feu[w >> 1] >> (w & 1) * 4 & 15; g[c + y] = natures[e] == VIDE ? a << 4 | f : dur ? e << 8 : e << 8 | a << 4 | f; } jour[o] = a;
            }
        }
        // le biome de ce qu'on voit d'en haut
        for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) { int c = ((cz + j * 4 + 2) * COTE + cx + i * 4 + 2) * haut, y = haut - 1; while (y > 0 && nature(g[c + y]) == VIDE) y--; biome[(cz / 4 + j) * 16 + cx / 4 + i] = (byte) nom(noms, biome(s[y >> 4], i, y >> 2 & 3, j)); }
    }
    private static String biome(CompoundTag s, int i, int y, int j) { if (s == null) return "minecraft:plains"; CompoundTag b = s.getCompound("biomes"); ListTag p = b.getList("palette", Tag.TAG_STRING); long[] d = b.getLongArray("data"); if (p.isEmpty()) return "minecraft:plains"; if (d.length == 0) return p.getString(0); int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(p.size() - 1)), par = 64 / bits, k = y << 4 | j << 2 | i, w = (int) (d[k / par] >>> (k % par) * bits & (1L << bits) - 1); return p.getString(Math.min(w, p.size() - 1)); }

    // --- plus gros : quatre carrés en un, huit mailles en une -----------------------------------------------------------------------
    static Volume reunir(int n, int x, int z, Volume[] q) {
        Volume un = null; for (Volume v : q) if (v != null) un = v; if (un == null) return null; Volume r = new Volume(n, x, z, un.bas, un.haut); int h = r.mailles(), h2 = un.mailles(); int[] g = new int[COTE * COTE * h], huit = new int[8]; var noms = new ArrayList<String>(); r.biome = new byte[256];
        for (int k = 0; k < 4; k++) {
            int ox = (k & 1) * 32, oz = (k >> 1) * 32; Volume v = q[k]; if (v == null) { for (int j = 0; j < 32; j++) for (int i = 0; i < 32; i++) { int c = ((oz + j) * COTE + ox + i) * h; Arrays.fill(g, c, c + h, RIEN); } continue; } int[] f = v.grille();
            for (int j = 0; j < 8; j++) for (int i = 0; i < 8; i++) r.biome[(oz / 4 + j) * 16 + ox / 4 + i] = (byte) nom(noms, v.biomes[v.biome[j * 32 + i * 2] & 255]);
            for (int j = 0; j < 32; j++) for (int i = 0; i < 32; i++) { int c = ((oz + j) * COTE + ox + i) * h; if (v.vide(j * 2 * COTE + i * 2)) { Arrays.fill(g, c, c + h, RIEN); continue; } for (int y = 0; y < h; y++) { for (int m = 0; m < 8; m++) huit[m] = f[((j * 2 + (m >> 1 & 1)) * COTE + i * 2 + (m & 1)) * h2 + y * 2 + (m >> 2)]; g[c + y] = fondre(huit, n); } }
        }
        if (noms.isEmpty()) noms.add("minecraft:plains"); r.biomes = noms.toArray(new String[0]); cacher(g, COTE, h); r.ranger(g); return r;
    }
    /** Huit mailles (les quatre du bas d'abord) en une : pleine si la moitié l'est ; sa matière est celle du dessus. Un tronc compte double une fois, sinon les arbres flottent. */
    static int fondre(int[] m, int n) {
        int plein = 0, eau = 0, jour = 0, feu = 0; boolean tronc = false; for (int k : m) { byte t = nature(k); if (t == OPAQUE || t == GROS) { plein++; tronc |= tronc(k); } else { if (t == EAU) eau++; if (k >= 0) { jour = Math.max(jour, k >> 4 & 15); feu = Math.max(feu, k & 15); } } }
        if (plein < 4 && !(tronc && n == 1 && plein >= 2)) { int l = jour << 4 | feu; if (plein + eau >= 4) for (int i = 7; i >= 0; i--) if (nature(m[i]) == EAU) return m[i] & ~0xFF | l; return l; }
        // de l'eau peu profonde reste de l'eau : c'est elle qu'on voit
        int dessus = 0, sec = 0, une = 0; for (int i = 4; i < 8; i++) { byte t = nature(m[i]); if (t == EAU) { dessus++; une = m[i]; } else if (t == OPAQUE || t == GROS) sec++; } if (dessus >= 2 && dessus >= sec) return une & ~0xFF | jour << 4 | feu;
        // la matière la plus fréquente de l'étage du haut qui en a une
        for (int e = 4; e >= 0; e -= 4) { int mieux = PLEIN, fois = 0; for (int i = e; i < e + 4; i++) { byte t = nature(m[i]); if (m[i] == PLEIN || t != OPAQUE && t != GROS) continue; int f = 0; for (int j = e; j < e + 4; j++) if (m[j] >= 0 && m[j] >>> 8 == m[i] >>> 8) f++; if (f > fois) { fois = f; mieux = m[i]; } } if (mieux != PLEIN) return nature(mieux) == GROS ? mieux & ~0xFF | Math.max(mieux & 0xF0, jour << 4) | Math.max(mieux & 15, feu) : mieux; } return PLEIN;
    }

    // --- pour le jeu du joueur : une colonne de plus tout autour ----------------------------------------------------------------------
    public static final int BORD = COTE + 2;
    /** Ce qui part : les états de blocs à part (leurs numéros changent d'un bout à l'autre), le reste compressé. voisins : 3 × 3, soi au milieu. */
    static Envoi envoyer(Volume[] voisins) {
        Volume v = voisins[4]; int h = v.mailles(); int[] g = new int[BORD * BORD * h];
        for (int j = 0; j < BORD; j++) for (int i = 0; i < BORD; i++) { int o = (j * BORD + i) * h, a = (i + 63) / 64, b = (j + 63) / 64; Volume w = voisins[b * 3 + a]; int c = (j + 63 & 63) * COTE + (i + 63 & 63); if (w == null || w.vide(c)) { w = v; c = Math.clamp(j - 1, 0, 63) * COTE + Math.clamp(i - 1, 0, 63); if ((a != 1 || b != 1) && !v.vide(c)) { v.colonne(c, g, o); continue; } } w.colonne(c, g, o); }
        cacher(g, BORD, h); if (v.niveau > 0) habiller(g, h);
        var ids = new LinkedHashMap<Integer, Integer>(); var etats = new LinkedHashMap<Integer, Integer>(); var corps = new ByteArrayOutputStream(); var q = new ByteArrayOutputStream(); var n = new ByteArrayOutputStream(); var t = new ByteArrayOutputStream();
        for (int c = 0; c < BORD * BORD; c++) { int o = c * h, f = o + h, k = 0; while (f > o && g[f - 1] == AIR) f--; for (int i = o; i < f; k++) { int j = i + 1; while (j < f && g[j] == g[i]) j++; court(q, ids.computeIfAbsent(g[i], y -> ids.size())); court(n, j - i); i = j; } court(t, k); }
        try (var o = new DataOutputStream(new DeflaterOutputStream(corps, new Deflater(6)))) {
            o.writeInt(v.bas); o.writeInt(v.haut); o.writeByte(v.biomes.length - 1); for (String s : v.biomes) o.writeUTF(s); o.write(v.biome); o.writeInt(ids.size()); for (int k : ids.keySet()) { o.writeShort(k < 0 ? k : etats.computeIfAbsent(k >>> 8, y -> etats.size())); o.writeByte(k); } o.writeInt(q.size()); o.writeInt(n.size()); o.writeInt(t.size()); t.writeTo(o); q.writeTo(o); n.writeTo(o);
        } catch (IOException e) { throw new UncheckedIOException(e); }
        return new Envoi(etats.keySet().stream().map(Block.BLOCK_STATE_REGISTRY::byId).toList(), corps.toByteArray());
    }
    record Envoi(List<BlockState> etats, byte[] corps) {}
    /** En simplifiant, de la matière enterrée peut se retrouver dehors : elle prend l'habit d'une voisine. */
    private static void habiller(int[] g, int h) { int[] d = {1, -1, h, -h, BORD * h, -BORD * h}; for (int z = 1; z < BORD - 1; z++) for (int x = 1; x < BORD - 1; x++) for (int y = 1; y < h - 1; y++) { int i = (z * BORD + x) * h + y; if (g[i] != PLEIN) continue; boolean vu = false; int habit = PLEIN; for (int k : d) { int m = g[i + k]; byte t = nature(m); if (t != OPAQUE) vu = true; else if (m != PLEIN && habit == PLEIN) habit = m; } if (vu && habit != PLEIN) g[i] = habit; } }
    private static void court(ByteArrayOutputStream o, int v) { while (v > 127) { o.write(v & 127 | 128); v >>>= 7; } o.write(v); }

    /** Côté joueur. Venu d'un serveur inconnu : tout est borné, null si ce n'est pas un carré. */
    public static final class Recu {
        public int niveau, bas, haut, mailles; public String[] biomes; public byte[] biome; /** Par matière : son état (null : {@link #PLEIN} ou {@link #RIEN}) et sa lumière. */ public BlockState[] etats; public int[] lumieres; public boolean[] rien; /** [(z * 66 + x) * mailles + y] ; une de plus que les matières : l'air du plein jour. */ public char[] grille;
    }
    public static Recu recevoir(int niveau, List<BlockState> etats, byte[] corps) {
        if (niveau < 0 || niveau >= NIVEAUX) return null; Recu r = new Recu(); r.niveau = niveau;
        try (var o = new DataInputStream(new BufferedInputStream(new InflaterInputStream(new ByteArrayInputStream(corps))))) {
            r.bas = o.readInt(); r.haut = o.readInt(); if (r.haut <= 0 || r.haut > HAUT_MAX || Math.abs(r.bas) > 4096 || r.haut % 16 != 0) return null; int h = r.mailles = r.haut >> niveau; r.biomes = new String[o.readUnsignedByte() + 1]; for (int i = 0; i < r.biomes.length; i++) r.biomes[i] = o.readUTF(); r.biome = new byte[256]; o.readFully(r.biome);
            int m = o.readInt(); if (m < 0 || m > 65000) return null; r.etats = new BlockState[m + 1]; r.lumieres = new int[m + 1]; r.rien = new boolean[m + 1]; for (int i = 0; i < m; i++) { int e = o.readShort(); r.lumieres[i] = o.readUnsignedByte(); if (e == RIEN) r.rien[i] = true; else if (e != PLEIN) { e &= 0xFFFF; if (e >= etats.size()) return null; r.etats[i] = etats.get(e); } } r.etats[m] = Blocks.AIR.defaultBlockState(); r.lumieres[m] = AIR;
            int a = o.readInt(), b = o.readInt(), c = o.readInt(), max = BORD * BORD * h; if (a < 0 || b < 0 || c < 0 || a > max * 3L || b > max * 3L || c > max) return null; int[] n = {0, 0, 0}; byte[] t = new byte[c], q = new byte[a], l = new byte[b]; o.readFully(t); o.readFully(q); o.readFully(l);
            r.grille = new char[max]; Arrays.fill(r.grille, (char) m); for (int k = 0; k < BORD * BORD; k++) { int p = k * h, fin = p + h; for (int s = court(t, n, 0); s > 0; s--) { int w = court(q, n, 1), d = court(l, n, 2); if (w >= m || d <= 0 || p + d > fin) return null; Arrays.fill(r.grille, p, p + d, (char) w); p += d; } } return r;
        } catch (IOException | IndexOutOfBoundsException e) { return null; }
    }
    private static int court(byte[] t, int[] n, int k) { int v = 0; for (int d = 0; d < 28; d += 7) { byte b = t[n[k]++]; v |= (b & 127) << d; if (b >= 0) return v; } throw new IndexOutOfBoundsException(); }

    // --- sur le disque : les états par leur nom, qui survit à un changement de mods ------------------------------------------------------
    private static final int VERSION = 4;
    byte[] ecrire() {
        var s = new ByteArrayOutputStream(); try (var o = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(s, new Deflater(6))))) {
            o.writeInt(VERSION); o.writeByte(niveau); o.writeInt(x); o.writeInt(z); o.writeInt(bas); o.writeInt(haut); for (long e : empreintes) o.writeLong(e); o.writeInt(biomes.length); for (String b : biomes) o.writeUTF(b); o.write(biome); var noms = new LinkedHashMap<Integer, Integer>(); for (int m : matieres) if (m >= 0) noms.computeIfAbsent(m >>> 8, k -> noms.size());
            o.writeInt(noms.size()); for (int e : noms.keySet()) o.writeUTF(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(Block.BLOCK_STATE_REGISTRY.byId(e))); o.writeInt(matieres.length); for (int m : matieres) { o.writeInt(m < 0 ? m : noms.get(m >>> 8)); o.writeByte(m); }
            for (int c = 0; c < COTE * COTE; c++) o.writeShort(debut[c + 1] - debut[c]); for (char c : quoi) o.writeChar(c); for (char c : combien) o.writeChar(c);
        } catch (IOException e) { throw new UncheckedIOException(e); } return s.toByteArray();
    }
    static Volume relire(byte[] b) throws IOException {
        apprendre(); try (var o = new DataInputStream(new BufferedInputStream(new InflaterInputStream(new ByteArrayInputStream(b))))) {
            if (o.readInt() != VERSION) return null; Volume v = new Volume(o.readByte(), o.readInt(), o.readInt(), o.readInt(), o.readInt()); for (int i = 0; i < 16; i++) v.empreintes[i] = o.readLong(); v.biomes = new String[o.readInt()]; for (int i = 0; i < v.biomes.length; i++) v.biomes[i] = o.readUTF(); v.biome = new byte[256]; o.readFully(v.biome);
            int[] e = new int[o.readInt()]; for (int i = 0; i < e.length; i++) try { e[i] = Block.BLOCK_STATE_REGISTRY.getId(net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), o.readUTF(), false).blockState()); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException x) { e[i] = Block.BLOCK_STATE_REGISTRY.getId(Blocks.STONE.defaultBlockState()); }
            v.matieres = new int[o.readInt()]; for (int i = 0; i < v.matieres.length; i++) { int m = o.readInt(), l = o.readUnsignedByte(); v.matieres[i] = m < 0 ? m : cle(e[m], l); } v.debut = new int[COTE * COTE + 1]; for (int c = 0; c < COTE * COTE; c++) v.debut[c + 1] = v.debut[c] + o.readUnsignedShort(); int n = v.debut[COTE * COTE]; v.quoi = new char[n]; v.combien = new char[n]; for (int i = 0; i < n; i++) v.quoi[i] = o.readChar(); for (int i = 0; i < n; i++) v.combien[i] = o.readChar(); return v;
        }
    }
    /** Pour les essais : le carré où est ce chunk, seul de son espèce, passé par le disque puis préparé pour un joueur à cette finesse. */
    public static Recu essaiCarre(CompoundTag t, int cx, int cz, int bas, int haut, int niveau) throws IOException { CompoundTag[] c = new CompoundTag[16]; c[(cz & 3) << 2 | cx & 3] = t; Volume v = relire(lire(cx >> 2, cz >> 2, bas, haut, c, null).ecrire()); for (int n = 1; n <= niveau; n++) { Volume[] q = new Volume[4]; q[(v.z & 1) << 1 | v.x & 1] = v; v = reunir(n, v.x >> 1, v.z >> 1, q); } Volume[] neuf = new Volume[9]; neuf[4] = v; var e = envoyer(neuf); return recevoir(niveau, e.etats(), e.corps()); }
    public static byte[] essaiCorps(CompoundTag t, int cx, int cz, int bas, int haut, List<BlockState> etats) { CompoundTag[] c = new CompoundTag[16]; c[(cz & 3) << 2 | cx & 3] = t; Volume[] neuf = new Volume[9]; neuf[4] = lire(cx >> 2, cz >> 2, bas, haut, c, null); var e = envoyer(neuf); etats.addAll(e.etats()); return e.corps(); } public static long essaiEmpreinte(CompoundTag t) { return empreinte(t); }
    /** Pour les essais. */ public static int essaiFondre(int[] m, int n) { apprendre(); return fondre(m, n); }
}
