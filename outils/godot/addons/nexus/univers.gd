class_name NexusUnivers extends Node3D
## Un autre univers, dessiné dans Godot : à chaque image on relit ce que le cœur donne (NexusVisite) et on le pose. Rien ici ne sait d'où il vient : usine, Minecraft, autre jeu.
signal pret
signal rompu(pourquoi: String)

var coeur: RefCounted; var entree := ""; var visite: RefCounted
var la := false; var infos := {}; var lieu := -1
## Dans l'univers, pas seulement devant sa porte.
var dedans := false
var _formes := {}; var _mats := {}; var _shaders := {}; var _images := {}; var _lots := {}; var _afaire: Array = []; var _suites := {}; var _lampes: Array = []; var _env: WorldEnvironment; var _soleil: DirectionalLight3D
var _horloges: Image; var _tex_horloges: ImageTexture; var _figures := {}; var _blocs := {}; var _mats_blocs: Array = []; var _blocs_afaire: Array = []; var _sons := {}; var _bruits: Array = []; var _decor: Node3D; var _brise := false; var _suit_horloges := false

func ouvrir(c: RefCounted, e: String) -> void:
	coeur = c; entree = e; visite = ClassDB.instantiate("NexusVisite"); visite.creer(c, e)

func fermer() -> void:
	if visite: visite.fermer(); visite = null

func _exit_tree() -> void: fermer()

func _process(_d: float) -> void:
	if visite == null or _brise: return
	var e: int = visite.tour()
	if e == 2: _brise = true; la = false; rompu.emit(visite.souci()); return
	if e != 1: return
	if visite.lieu() != lieu: lieu = visite.lieu(); _neuf()
	if not _afaire.is_empty(): _avancer(12.0 if not la else 4.0)
	if not la and _afaire.is_empty(): la = true; pret.emit()
	_bouger()

# --- un lieu tout neuf ---------------------------------------------------------------------------------------------------
func _neuf() -> void:
	if _decor: _decor.queue_free()
	_decor = Node3D.new(); add_child(_decor); infos = visite.infos(); _formes.clear(); _mats.clear(); _images.clear(); _lots.clear(); _suites.clear(); _lampes.clear(); _figures.clear(); _blocs.clear(); _sons.clear(); _bruits.clear(); _afaire.clear(); _blocs_afaire.clear(); la = false
	_horloges = Image.create(256, 256, false, Image.FORMAT_RF); _tex_horloges = ImageTexture.create_from_image(_horloges); _ciel(); _lumieres(); _mats_blocs = visite.morceaux_matieres()
	var f: Dictionary = visite.fixes()
	for k in f: _afaire.append([k, f[k]])

func _avancer(ms: float) -> void:
	var t := Time.get_ticks_usec()
	while not _afaire.is_empty() and Time.get_ticks_usec() - t < ms * 1000.0:
		var x: Array = _afaire.pop_back(); var m := _maille(x[0])
		if m == null: continue
		_poser(MultiMesh.new(), m, x[1], x[0])

func _poser(mm: MultiMesh, m: Mesh, places: PackedFloat32Array, k: int) -> MultiMeshInstance3D:
	mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_colors = true; mm.use_custom_data = true; mm.mesh = m; mm.instance_count = places.size() / 20; mm.buffer = places
	var i := MultiMeshInstance3D.new(); i.multimesh = mm; _decor.add_child(i)
	if _formes[k >> 8].cases: i.extra_cull_margin = 60.0
	return i

## La maille d'un morceau : ce que le cœur a lu, une surface par matière. null : pas encore arrivée, ou vide.
func _maille(k: int) -> ArrayMesh:
	var f := k >> 8
	if not _formes.has(f):
		var d: Dictionary = visite.forme(f)
		if d.is_empty(): return null
		var l := []
		for m in d.morceaux: l.append(_batir(m, d.matieres, d.cases))
		_formes[f] = {"mailles": l, "cases": d.cases}
	var l: Array = _formes[f].mailles
	return l[k & 255] if (k & 255) < l.size() else null

func _batir(m: Dictionary, matieres: Array, cases: bool) -> ArrayMesh:
	if m.indices.is_empty(): return null
	var r := ArrayMesh.new(); var parts: PackedInt32Array = m.parts
	for i in range(0, parts.size(), 3):
		if parts[i + 1] == 0: continue
		# seulement les points de cette part : une maille de Godot les garde par surface
		var ix: PackedInt32Array = m.indices.slice(parts[i], parts[i] + parts[i + 1]); var a := []; a.resize(Mesh.ARRAY_MAX)
		if parts.size() == 3: a[Mesh.ARRAY_VERTEX] = m.p; a[Mesh.ARRAY_NORMAL] = m.n; a[Mesh.ARRAY_TEX_UV] = m.uv; a[Mesh.ARRAY_COLOR] = m.c
		else:
			var vu := {}; var p := PackedVector3Array(); var n := PackedVector3Array(); var uv := PackedVector2Array(); var c := PackedColorArray(); var h := PackedFloat32Array(); var nx := PackedInt32Array(); nx.resize(ix.size())
			for j in ix.size():
				var s := ix[j]
				if not vu.has(s):
					vu[s] = p.size(); p.append(m.p[s]); n.append(m.n[s]); uv.append(m.uv[s]); c.append(m.c[s])
					if m.has("cases"): h.append_array(m.cases.slice(s * 4, s * 4 + 4))
				nx[j] = vu[s]
			ix = nx; a[Mesh.ARRAY_VERTEX] = p; a[Mesh.ARRAY_NORMAL] = n; a[Mesh.ARRAY_TEX_UV] = uv; a[Mesh.ARRAY_COLOR] = c
			if m.has("cases"): a[Mesh.ARRAY_CUSTOM0] = h
		if parts.size() == 3 and m.has("cases"): a[Mesh.ARRAY_CUSTOM0] = m.cases
		a[Mesh.ARRAY_INDEX] = ix; r.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, a, [], {}, (Mesh.ARRAY_CUSTOM_RGBA_FLOAT << Mesh.ARRAY_FORMAT_CUSTOM0_SHIFT) if a[Mesh.ARRAY_CUSTOM0] != null else 0)
		r.surface_set_material(r.get_surface_count() - 1, _matiere(matieres[parts[i + 2]], cases and m.has("cases")))
	return r if r.get_surface_count() > 0 else null

func _texture(i: int) -> Texture2D:
	if i < 0: return null
	if not _images.has(i):
		var d: Dictionary = visite.image(i)
		if d.is_empty(): return null
		var m: Image = d.image; m.generate_mipmaps(); _images[i] = ImageTexture.create_from_image(m); _images[i].set_meta("net", d.net); _images[i].set_meta("bord", d.bord); _images[i].set_meta("suite", d.suite)
	return _images[i]

func _matiere(m: Dictionary, cases: bool) -> ShaderMaterial:
	var cle := var_to_str(m) + str(cases)
	if _mats.has(cle): return _mats[cle]
	var t := _texture(m.image); var s := ShaderMaterial.new(); s.shader = _shader(m, cases, t); s.set_shader_parameter("couleur", Vector4(m.couleur.r, m.couleur.g, m.couleur.b, m.couleur.a)); s.set_shader_parameter("lueur", m.lueur); s.set_shader_parameter("metal", m.metal); s.set_shader_parameter("rugueux", m.rugueux); s.set_shader_parameter("seuil", m.seuil); s.set_shader_parameter("v_par_m", m.v_par_m)
	if t: s.set_shader_parameter("image", t)
	if t and t.get_meta("suite") > 0: _suites[s] = m.image
	if cases: s.set_shader_parameter("horloges", _tex_horloges); _suit_horloges = true
	if m.nu: var p: Color = infos.get("penombre", Color.BLACK); s.set_shader_parameter("penombre", Vector3(p.r, p.g, p.b))
	if m.ciel: _pano(s)
	_mats[cle] = s; return s

## Le rendu « compatibilité » de Godot calcule tout en sRGB, les deux autres en linéaire : une couleur `peint`e (à montrer telle quelle) ou `lineaire` (une quantité de lumière) y passe d'abord.
static func _brut() -> bool: return RenderingServer.get_current_rendering_method() == "gl_compatibility"
static func _teintes() -> String:
	var p := "max(c, vec3(0.0))"; var b := _brut()
	return "vec3 peint(vec3 c) { return %s; }\nvec3 lineaire(vec3 c) { return %s; }\n" % [p if b else "pow(%s, vec3(2.2))" % p, "pow(%s, vec3(1.0 / 2.2))" % p if b else "c"]
const CIEL := "uniform vec4 pano; uniform vec3 haut; uniform vec3 horizon; uniform vec3 bas;
vec3 ciel(vec3 d) { float h = atan(d.y, length(d.xz)); if (pano.w > 0.5) { float v = pano.y - h / pano.z; vec3 c = textureLod(image, vec2(atan(d.x, -d.z) / 6.2831853 * pano.x, clamp(v, 0.004, 0.996)), 0.0).rgb; c = mix(c, haut, smoothstep(0.0, 1.0, clamp((0.12 - v) / 0.37, 0.0, 1.0))); c = mix(c, bas, smoothstep(0.0, 1.0, clamp((v - 0.98) / 0.22, 0.0, 1.0))); return peint(c); } return lineaire(d.y > 0.0 ? mix(horizon, haut, sqrt(clamp(d.y, 0.0, 1.0))) : mix(horizon, bas, clamp(-d.y * 6.0, 0.0, 1.0))); }\n"
## Un shader par façon de se dessiner : opaque, troué ou fondu ; éclairé ou déjà peint avec sa lumière ; avec des horloges par sommet ou non.
func _shader(m: Dictionary, cases: bool, t: Texture2D) -> Shader:
	var net: bool = t != null and t.get_meta("net"); var bord: bool = t != null and t.get_meta("bord"); var cle := [m.nu, m.ciel, m.fondu, m.seuil > 0.0, m.double, cases, net, bord]
	if _shaders.has(cle): return _shaders[cle]
	var c := "shader_type spatial;\nrender_mode %s, %s%s;\n" % ["cull_disabled" if m.double else "cull_back", "depth_draw_opaque", ", unshaded" if m.nu or m.ciel else ""]
	c += "uniform sampler2D image : %s%s, %s, hint_default_white;\n" % ["" if m.nu or m.ciel else "source_color, ", "filter_nearest_mipmap" if net else "filter_linear_mipmap_anisotropic", "repeat_disable" if bord else "repeat_enable"]
	c += "uniform vec4 couleur; uniform vec3 lueur; uniform float metal; uniform float rugueux; uniform float seuil; uniform float v_par_m; uniform vec3 penombre; uniform float clair;\nvarying vec2 glisse; varying float lum; varying vec3 vers;\n"
	c += _teintes()
	if m.ciel: c += CIEL
	if cases: c += "uniform sampler2D horloges : filter_nearest, repeat_disable;\nfloat h(float a) { int i = int(a + 0.5); return texelFetch(horloges, ivec2(i & 255, i >> 8), 0).r; }\n"
	c += "void vertex() { glisse = INSTANCE_CUSTOM.xy; lum = 1.0; vers = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;\n"
	if cases: c += "float monte = h(CUSTOM0.x); glisse.y += (h(CUSTOM0.y) - monte) * v_par_m; if (CUSTOM0.z > 0.5) lum = h(CUSTOM0.z); VERTEX.y += monte; if (CUSTOM0.w > 0.5 && h(CUSTOM0.w) < 0.5) VERTEX.y = -1e6;\n"
	c += "}\nvoid fragment() {\n"
	if m.ciel: c += "ALBEDO = ciel(normalize(vers - CAMERA_POSITION_WORLD));\n"
	else:
		c += "vec4 t = texture(image, UV + glisse); float a = t.a * couleur.a * COLOR.a;\n"
		if m.seuil > 0.0: c += "if (a < max(seuil, 0.004)) discard;\n"
		if m.fondu: c += "ALPHA = a;\n"
		if m.nu: c += "float e = min(lum + clair, 1.0); if (penombre.x > 0.0) e = clamp(1.0 - penombre.x * (1.0 - e) + penombre.y / (1.0 + penombre.z * length(VERTEX)), 0.04, 1.0); ALBEDO = peint(t.rgb * couleur.rgb * COLOR.rgb * e);\n"
		else: c += "ALBEDO = t.rgb * lineaire(couleur.rgb * COLOR.rgb); EMISSION = lineaire(lueur * COLOR.rgb); METALLIC = metal; ROUGHNESS = rugueux;\n"
	var s := Shader.new(); s.code = c + "}\n"; _shaders[cle] = s; return s

# --- le ciel, la brume, les lampes ------------------------------------------------------------------------------------------
func _pano(s: ShaderMaterial) -> void:
	var v := func(c: Color) -> Vector3: return Vector3(c.r, c.g, c.b)
	s.set_shader_parameter("haut", v.call(infos.haut)); s.set_shader_parameter("horizon", v.call(infos.horizon)); s.set_shader_parameter("bas", v.call(infos.bas)); s.set_shader_parameter("pano", Vector4(infos.ciel_tours, infos.ciel_milieu, infos.ciel_hauteur, 1.0 if infos.ciel_image >= 0 else 0.0))
	if infos.ciel_image >= 0: s.set_shader_parameter("image", _texture(infos.ciel_image))

func _ciel() -> void:
	_env = WorldEnvironment.new(); var e := Environment.new(); e.background_mode = Environment.BG_SKY; var s := Sky.new(); var m := ShaderMaterial.new(); m.shader = Shader.new(); m.shader.code = "shader_type sky;\nuniform sampler2D image : filter_linear, repeat_enable;\n" + _teintes() + CIEL + "void sky() { COLOR = ciel(EYEDIR); }\n"; _pano(m); s.sky_material = m; s.radiance_size = Sky.RADIANCE_SIZE_128; e.sky = s
	e.ambient_light_source = Environment.AMBIENT_SOURCE_SKY; e.ambient_light_energy = 0.8 if _brut() and not infos.jeu else 1.0; e.tonemap_mode = Environment.TONE_MAPPER_LINEAR if infos.jeu else Environment.TONE_MAPPER_ACES
	if infos.brume_fin > 0.0: e.fog_enabled = true; e.fog_mode = Environment.FOG_MODE_DEPTH; e.fog_light_color = infos.brume.linear_to_srgb(); e.fog_density = 1.0; e.fog_depth_begin = infos.brume_debut; e.fog_depth_end = infos.brume_fin; e.fog_sky_affect = 0.0
	_env.environment = e; _decor.add_child(_env)

func _lumieres() -> void:
	var l: PackedFloat32Array = visite.lumieres()
	for i in range(0, l.size(), 10):
		var q: Light3D
		if l[i + 9] > 0.5: q = DirectionalLight3D.new(); var d := Vector3(l[i], l[i + 1], l[i + 2]).normalized(); q.basis = Basis.looking_at(d, Vector3.RIGHT if absf(d.y) > 0.99 else Vector3.UP); q.shadow_enabled = true; q.directional_shadow_max_distance = 120.0
		else: q = OmniLight3D.new(); q.position = Vector3(l[i], l[i + 1], l[i + 2]); q.omni_range = l[i + 7]
		q.light_color = Color(l[i + 3], l[i + 4], l[i + 5]).linear_to_srgb(); q.light_energy = l[i + 6] / PI * (1.3 if l[i + 9] > 0.5 else 2.0)
		if _brut(): q.light_energy = 0.62 * pow(q.light_energy, 1.0 / 2.2)   # en sRGB, deux lumières s'ajoutent plus fort : dosé à l'œil contre « Forward+ »
		_decor.add_child(q); _lampes.append(q)

# --- à chaque image -----------------------------------------------------------------------------------------------------------
func _bouger() -> void:
	var vus := {}; var m: Dictionary = visite.mobiles()
	for k in m:
		var b: PackedFloat32Array = m[k]; var n := b.size() / 20; var x = _lots.get(k)
		if x == null:
			var g := _maille(k)
			if g == null: continue
			x = _poser(MultiMesh.new(), g, b, k); x.extra_cull_margin = 4.0; _lots[k] = x
		else:
			if x.multimesh.instance_count < n: x.multimesh.instance_count = n + n / 2
			b.resize(x.multimesh.instance_count * 20); x.multimesh.buffer = b; x.multimesh.visible_instance_count = n
		x.visible = true; vus[k] = true
	for k in _lots:
		if not vus.has(k): _lots[k].visible = false
	for s in _suites: s.set_shader_parameter("image", _texture(visite.image_en_ce_moment(_suites[s])))
	var h: PackedFloat32Array = visite.horloges() if _suit_horloges else PackedFloat32Array()
	if h.size() > 1: h.resize(65536); _horloges.set_data(256, 256, false, Image.FORMAT_RF, h.to_byte_array()); _tex_horloges.update(_horloges)
	if infos.get("jeu", 0):
		var c: float = visite.clair()
		for s in _mats.values(): s.set_shader_parameter("clair", c)
	_blocs_neufs()
	if dedans: _entendre()

## Les figures plates (créatures d'un vieux jeu) face à `cam`.
func figures(cam: Transform3D) -> void:
	if not la: return
	var l: PackedFloat32Array = visite.dresses(cam.origin); var lots := {}
	for i in range(0, l.size(), 14):
		var ou := Vector3(l[i + 2], l[i + 3], l[i + 4]); var d := cam.origin - ou; d.y = 0.0; var b := Basis.looking_at(-d if d.length() > 0.01 else Vector3.FORWARD); var w := l[i + 8] - l[i + 6]; var h := l[i + 9] - l[i + 7]; var o := ou + b.x * (l[i + 6] + w / 2) + Vector3(0, l[i + 7] + h / 2, 0); var q: PackedFloat32Array = lots.get(int(l[i]), PackedFloat32Array())
		q.append_array([b.x.x * w, 0, b.z.x, o.x, 0, h, 0, o.y, b.x.z * w, 0, b.z.z, o.z, l[i + 5], 1.0 if int(l[i + 1]) & 2 else 0.0, 0, 1, l[i + 10], l[i + 11], l[i + 12], l[i + 13]]); lots[int(l[i])] = q
	for k in _figures:
		if not lots.has(k): _figures[k].visible = false
	for k in lots:
		var x = _figures.get(k); var b: PackedFloat32Array = lots[k]; var n := b.size() / 20
		if x == null:
			var t := _texture(k)
			if t == null: continue
			var s := ShaderMaterial.new(); s.shader = Shader.new(); s.shader.code = "shader_type spatial;\nrender_mode unshaded, cull_disabled;\nuniform sampler2D image : filter_nearest_mipmap, repeat_disable; varying vec4 uv; varying vec2 l;\n" + _teintes() + "void vertex() { uv = INSTANCE_CUSTOM; l = COLOR.rg; }\nvoid fragment() { vec4 t = texture(image, mix(uv.xy, uv.zw, UV)); if (t.a < 0.5 || (l.y > 0.5 && fract(dot(floor(FRAGCOORD.xy), vec2(0.5))) > 0.25)) discard; ALBEDO = peint(t.rgb * l.x * (l.y > 0.5 ? 0.15 : 1.0)); }\n"; s.set_shader_parameter("image", t)
			var g := QuadMesh.new(); g.material = s; var mm := MultiMesh.new(); mm.transform_format = MultiMesh.TRANSFORM_3D; mm.use_colors = true; mm.use_custom_data = true; mm.mesh = g; x = MultiMeshInstance3D.new(); x.multimesh = mm; x.extra_cull_margin = 4.0; _decor.add_child(x); _figures[k] = x
		if x.multimesh.instance_count < n: x.multimesh.instance_count = n + 8
		b.resize(x.multimesh.instance_count * 20); x.multimesh.buffer = b; x.multimesh.visible_instance_count = n; x.visible = true

func _blocs_neufs() -> void:
	if _mats_blocs.is_empty(): return
	_blocs_afaire.append_array(visite.morceaux()); var t := Time.get_ticks_usec()
	while not _blocs_afaire.is_empty() and Time.get_ticks_usec() - t < 5000:
		var id: int = _blocs_afaire.pop_front(); var m: Dictionary = visite.morceau(id)
		if _blocs.has(id): _blocs[id].queue_free(); _blocs.erase(id)
		if m.is_empty(): continue
		var g := _batir(m, _mats_blocs, false)
		if g: var i := MeshInstance3D.new(); i.mesh = g; i.position = m.origine; _decor.add_child(i); _blocs[id] = i

func _entendre() -> void:
	var l: PackedFloat32Array = visite.bruits()
	for i in range(0, l.size(), 7):
		var k := int(l[i]); var w = _sons.get(k)
		if w == null:
			var d: Dictionary = visite.son(k)
			if d.is_empty(): continue
			w = AudioStreamWAV.new(); w.format = AudioStreamWAV.FORMAT_16_BITS; w.mix_rate = d.hz; w.data = d.ondes; _sons[k] = w
		var a: Node
		if l[i + 1] > 0.5: a = AudioStreamPlayer.new()
		else: a = AudioStreamPlayer3D.new(); a.position = Vector3(l[i + 2], l[i + 3], l[i + 4]); a.max_distance = l[i + 6]; a.unit_size = maxf(1.0, l[i + 6] / 6.0)
		a.stream = w; a.volume_db = linear_to_db(clampf(l[i + 5], 0.001, 1.0)); _decor.add_child(a); a.finished.connect(a.queue_free); a.play()
