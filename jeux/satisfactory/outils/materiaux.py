# materiaux.py : lancé DANS l'éditeur Unreal (outils/nxp.sh contenu). Fabrique les matières (Content/*.uasset), toutes à nous.
import unreal
mel, at, E, P = unreal.MaterialEditingLibrary, unreal.AssetToolsHelpers.get_asset_tools(), unreal, unreal.MaterialProperty
eal = unreal.EditorAssetLibrary
BLANC = unreal.load_asset("/Engine/EngineResources/WhiteSquareTexture")
if not eal.does_asset_exist("/NexusPortes/T_Nombres"):
    t = at.duplicate_asset("T_Nombres", "/NexusPortes", BLANC); t.set_editor_property("srgb", False); t.set_editor_property("compression_settings", E.TextureCompressionSettings.TC_VECTOR_DISPLACEMENTMAP); eal.save_loaded_asset(t)
NOMBRES = unreal.load_asset("/NexusPortes/T_Nombres")
ISM = E.MaterialUsage.MATUSAGE_INSTANCED_STATIC_MESHES
class Mat:
    def __init__(s, nom, nu=True, fondu=False, troue=False, double=False):
        c = "/NexusPortes/" + nom
        if eal.does_asset_exist(c): eal.delete_asset(c)
        s.m = at.create_asset(nom, "/NexusPortes", E.Material, E.MaterialFactoryNew()); s.y = 0; s.vus = {}
        if nu: s.m.set_editor_property("shading_model", E.MaterialShadingModel.MSM_UNLIT)
        if fondu: s.m.set_editor_property("blend_mode", E.BlendMode.BLEND_TRANSLUCENT)
        if troue: s.m.set_editor_property("blend_mode", E.BlendMode.BLEND_MASKED); s.m.set_editor_property("opacity_mask_clip_value", .5)
        if double: s.m.set_editor_property("two_sided", True)
    def n(s, cl, **k):
        s.y += 90; n = mel.create_material_expression(s.m, getattr(E, "MaterialExpression" + cl), -900, s.y)
        for a, b in k.items(): n.set_editor_property(a, b)
        return n
    def seul(s, cle, f):
        if cle not in s.vus: s.vus[cle] = f()
        return s.vus[cle]
    def v(s, nom, d=(1, 1, 1, 1)):    # les quatre nombres d'un coup : la première sortie d'un paramètre n'en donne que trois
        def f():
            p, a = s.n("VectorParameter", parameter_name=nom, default_value=E.LinearColor(*d)), s.n("AppendVector")
            mel.connect_material_expressions(p, "", a, "A"); mel.connect_material_expressions(p, "A", a, "B"); return a
        return s.seul(nom, f)
    def s(s, nom, d=0.0): return s.seul(nom, lambda: s.n("ScalarParameter", parameter_name=nom, default_value=d))
    def d(s, i, x=1.0): return s.seul("d%d" % i, lambda: s.n("PerInstanceCustomData", data_index=i, const_default_value=x))
    def uv(s, i): return s.seul("uv%d" % i, lambda: s.n("TextureCoordinate", coordinate_index=i))
    def hlsl(s, code, sortie, **e):
        t = E.CustomMaterialOutputType; n = s.n("Custom", code=code, output_type=[t.CMOT_FLOAT1, t.CMOT_FLOAT2, t.CMOT_FLOAT3, t.CMOT_FLOAT4][sortie - 1])
        l = []
        for k in e: i = E.CustomInput(); i.set_editor_property("input_name", k); l.append(i)
        n.set_editor_property("inputs", l)
        for k, x in e.items():
            a, o = x if isinstance(x, tuple) else (x, "")
            if not mel.connect_material_expressions(a, o, n, k): unreal.log_error("NEXUS lien raté %s %s.%s" % (s.m.get_name(), k, o))
        return n
    def image(s, uv):
        n = s.n("TextureSampleParameter2D", parameter_name="Image", texture=BLANC); mel.connect_material_expressions(uv, "", n, "UVs"); return n
    def va(s, x, p, o=""):
        if not mel.connect_material_property(x, o, p): unreal.log_error("NEXUS sortie ratée " + s.m.get_name())
    def fini(s):
        mel.set_material_usage(s.m, ISM); mel.recompile_material(s.m); eal.save_loaded_asset(s.m); unreal.log("NEXUS matière " + s.m.get_name())
SOMBRE = "float e = min(L + Clair, 1.0); if (Pe.x > 0.0) e = clamp(1.0 - Pe.x * (1.0 - e) + Pe.y / (1.0 + Pe.z * D), 0.04, 1.0); "
ECHELLE = "float3 t = T; float3 c = t <= 0.0031308 ? t * 12.92 : 1.055 * pow(max(t, 1e-6), 1.0 / 2.4) - 0.055; "    # l'image telle qu'elle est écrite : ces jeux multiplient les couleurs d'écran
CIEL = """float3 d = normalize(W - O); float h = atan2(d.z, length(d.xy));
if (Pano.w > 0.5) { float v = Pano.y - h / Pano.z; float2 q = float2(atan2(d.x, -d.y) / 6.2831853 * Pano.x, clamp(v, 0.004, 0.996)); float3 t = Image.SampleLevel(ImageSampler, q, 0).rgb; float3 c = pow(t, 1.0 / 2.2);
c = lerp(c, Haut.rgb, smoothstep(0.0, 1.0, saturate((0.12 - v) / 0.37))); c = lerp(c, Bas.rgb, smoothstep(0.0, 1.0, saturate((v - 0.98) / 0.22))); return pow(max(c, 0.0), 2.2); }
return d.z > 0.0 ? lerp(Horizon.rgb, Haut.rgb, sqrt(saturate(d.z))) : lerp(Horizon.rgb, Bas.rgb, saturate(-d.z * 6.0));"""
def monde(m): return m.seul("W", lambda: m.n("WorldPosition"))
def oeil(m): return m.seul("O", lambda: m.n("CameraPositionWS"))
def loin(m): return m.hlsl("return length(W - O) * 0.01;", 1, W=monde(m), O=oeil(m))
def ciel(m): return m.hlsl(CIEL, 3, W=monde(m), O=oeil(m), Image=m.n("TextureObjectParameter", parameter_name="Image", texture=BLANC), Pano=m.v("Pano", (1, .5, 1, 0)), Haut=m.v("Haut"), Horizon=m.v("Horizon"), Bas=m.v("Bas"))
def glisse(m): return m.hlsl("return U + float2(A, B);", 2, U=m.uv(0), A=m.d(3, 0.0), B=m.d(4, 0.0))
def teinte(m): return m.hlsl("return float3(A, B, C);", 3, A=m.d(0), B=m.d(1), C=m.d(2))
def sommet(m): return m.seul("vc", lambda: m.n("VertexColor"))
TROU = "return A * C.a >= max(S, 0.004) ? 1.0 : 0.0;"
# ---- ce que la lumière éclaire
for nom, k in (("M_S_Plein", {}), ("M_S_Double", dict(double=True)), ("M_S_Troue", dict(troue=True, double=True)), ("M_S_Fondu", dict(fondu=True, double=True))):
    m = Mat(nom, nu=False, **k); t = m.image(glisse(m)); v = sommet(m); c = m.v("Couleur"); te = teinte(m)
    m.va(m.hlsl("return T * C.rgb * pow(V, 2.2) * Te;", 3, T=(t, "RGB"), C=c, V=(v, ""), Te=te), P.MP_BASE_COLOR); m.va(m.s("Metal"), P.MP_METALLIC); m.va(m.s("Rugueux", .8), P.MP_ROUGHNESS)
    m.va(m.hlsl("return L.rgb * pow(V, 2.2) * Te;", 3, L=m.v("Lueur", (0, 0, 0, 1)), V=(v, ""), Te=te), P.MP_EMISSIVE_COLOR)
    if nom == "M_S_Troue": m.va(m.hlsl(TROU, 1, A=(t, "A"), C=c, S=m.s("Seuil", .5)), P.MP_OPACITY_MASK)
    if nom == "M_S_Fondu": m.m.set_editor_property("translucency_lighting_mode", E.TranslucencyLightingMode.TLM_SURFACE_PER_PIXEL_LIGHTING); m.va(m.hlsl("return A * C.a * V;", 1, A=(t, "A"), C=c, V=(v, "A")), P.MP_OPACITY)
    m.fini()
# ---- ce qui porte déjà sa lumière (les jeux d'avant), sans et avec horloges par sommet
def nu(nom, cases, **k):
    m = Mat(nom, **k); ci = cases and "Ciel" in nom
    if cases:
        h = m.n("TextureObjectParameter", parameter_name="Horloges", texture=NOMBRES, sampler_type=E.MaterialSamplerType.SAMPLERTYPE_LINEAR_COLOR)
        q = m.hlsl("#define H(a) Ho.Load(int3(int2(a + 0.5), 0)).r\nfloat m = H(A); return float4(m, (H(B) - m) * Vp, dot(C, 1) > 0.5 ? H(C) : 1.0, dot(D, 1) > 0.5 && H(D) < 0.5 ? 1.0 : 0.0);\n#undef H", 4, Ho=h, A=m.uv(1), B=m.uv(2), C=m.uv(3), D=m.uv(4), Vp=m.s("VParM"))
        m.va(m.hlsl("return float3(0, 0, Q.w > 0.5 ? -1000000.0 : Q.x * 100.0);", 3, Q=q), P.MP_WORLD_POSITION_OFFSET)
        i = m.n("VertexInterpolator"); mel.connect_material_expressions(q, "", i, ""); lum = m.hlsl("return Q.z;", 1, Q=i)
    if ci: m.va(ciel(m), P.MP_EMISSIVE_COLOR); m.fini(); return
    if cases: uv = m.hlsl("return U + float2(A, B + Q.y);", 2, U=m.uv(0), A=m.d(3, 0.0), B=m.d(4, 0.0), Q=i)
    else: uv = glisse(m); lum = m.n("Constant", r=1.0)
    t = m.image(uv); c = m.v("Couleur"); v = sommet(m)
    m.va(m.hlsl(ECHELLE + SOMBRE + "return pow(max(c * C.rgb * pow(V, 2.2) * Te * e, 0.0), 2.2);", 3, T=(t, "RGB"), L=lum, Clair=m.s("Clair"), Pe=m.v("Penombre", (0, 0, 0, 0)), D=loin(m), C=c, V=(v, ""), Te=teinte(m)), P.MP_EMISSIVE_COLOR)
    if k.get("troue"): m.va(m.hlsl(TROU, 1, A=(t, "A"), C=c, S=m.s("Seuil", .5)), P.MP_OPACITY_MASK)
    if k.get("fondu"): m.va(m.hlsl("return A * C.a;", 1, A=(t, "A"), C=c), P.MP_OPACITY)
    m.fini()
for l, c in (("N", False), ("C", True)):
    nu("M_%s_Plein" % l, c); nu("M_%s_Plein2" % l, c, double=True); nu("M_%s_Troue" % l, c, troue=True); nu("M_%s_Troue2" % l, c, troue=True, double=True); nu("M_%s_Fondu" % l, c, fondu=True, double=True)
nu("M_C_Ciel", True)
# ---- la voûte, les figures, la porte, son cadre
m = Mat("M_Ciel", double=True); m.va(ciel(m), P.MP_EMISSIVE_COLOR); m.fini()
m = Mat("M_Figure", troue=True, double=True); t = m.image(m.hlsl("return lerp(float2(A, B), float2(C, D), U);", 2, U=m.uv(0), A=m.d(0, 0.0), B=m.d(1, 0.0), C=m.d(2), D=m.d(3)))
# une figure « floue » (un spectre) : presque noire, un point sur deux
m.va(m.hlsl(ECHELLE + SOMBRE + "return pow(max(c * (F > 0.5 ? 0.15 : 1.0) * e, 0.0), 2.2);", 3, T=(t, "RGB"), L=m.d(4), F=m.d(5, 0.0), Clair=m.s("Clair"), Pe=m.v("Penombre", (0, 0, 0, 0)), D=loin(m)), P.MP_EMISSIVE_COLOR)
m.va(m.hlsl("return A >= 0.5 && (F < 0.5 || frac(dot(floor(Px.xy), 0.5)) < 0.25) ? 1.0 : 0.0;", 1, A=(t, "A"), F=m.d(5, 0.0), Px=(m.n("ScreenPosition"), "PixelPosition")), P.MP_OPACITY_MASK); m.fini()
m = Mat("M_Porte"); s = m.n("ScreenPosition"); t = m.n("TextureSampleParameter2D", parameter_name="Vue", texture=NOMBRES, sampler_type=E.MaterialSamplerType.SAMPLERTYPE_LINEAR_COLOR); mel.connect_material_expressions(s, "ViewportUV", t, "UVs")
# le moteur va encore courber et exposer cette image, déjà finie : on lui donne l'inverse. Éteinte : un voile sombre qui respire
q = m.hlsl("""T = T <= 0.04045 ? T / 12.92 : pow((T + 0.055) / 1.055, 2.4); float3 y = min(T, 0.985); float3 a = 2.51 - 2.43 * y, b = 0.03 - 0.59 * y; float3 x = (-b + sqrt(b * b + 0.56 * a * y)) / (2.0 * a); float3 vue = lerp(T, x, Courbe) * Force;
float r = length((U - 0.5) * float2(1.0, 1.4)); float3 att = lerp(float3(0.02, 0.05, 0.09), float3(0.10, 0.35, 0.55), 0.5 + 0.5 * sin(r * 26.0 - H * 2.4)) * saturate(1.1 - r); return lerp(att, vue, Allumee);""", 3, T=(t, "RGB"), U=m.uv(0), H=m.n("Time"), Courbe=m.s("Courbe", 1.0), Force=m.s("Force", 1.0), Allumee=m.s("Allumee"))
x = m.n("EyeAdaptationInverse"); mel.connect_material_expressions(q, "", x, "LightValueInput"); mel.connect_material_expressions(m.s("Adapte", 1.0), "", x, "AlphaInput"); m.va(x, P.MP_EMISSIVE_COLOR); m.fini()
m = Mat("M_Ecran"); m.m.set_editor_property("material_domain", E.MaterialDomain.MD_UI); t = m.n("TextureSampleParameter2D", parameter_name="Vue", texture=NOMBRES, sampler_type=E.MaterialSamplerType.SAMPLERTYPE_LINEAR_COLOR); m.va(m.hlsl("return T <= 0.04045 ? T / 12.92 : pow((T + 0.055) / 1.055, 2.4);", 3, T=(t, "RGB")), P.MP_EMISSIVE_COLOR); m.fini()
m = Mat("M_Cadre", nu=False); m.va(m.hlsl("return C.rgb;", 3, C=m.v("Couleur", (.035, .04, .05, 1))), P.MP_BASE_COLOR); m.va(m.n("Constant", r=.35), P.MP_ROUGHNESS); m.va(m.n("Constant", r=.8), P.MP_METALLIC); m.va(m.hlsl("return C.rgb;", 3, C=m.v("Lueur", (.0, .02, .03, 1))), P.MP_EMISSIVE_COLOR); m.fini()
unreal.log("NEXUS matières finies")
