class_name NexusPartage extends Node
## Notre partie, telle qu'elle est en ce moment, donnée au cœur : ce qui est posé une fois pour toutes, puis à chaque image la place de ce qui bouge.
## Rien n'est demandé au jeu : on lit ses nœuds. Ses règles restent chez lui ; ce que font les visiteurs revient par NexusPorte en signaux.
const Exporter := preload("exporter.gd")
const VISITEUR := "nexus_visiteur"; const EXCLU := "nexus_prive"; const COCHE := "nexus"

var vivant: RefCounted; var racine: Node; var seulement_coches := false; var ouvert := false
## Ce qu'on n'a pas su dire, et combien de fois.
var laisse := {}
var _formes := {}; var _images := {}; var _choses := {}; var _libres: Array = []; var _id := 0; var _bougent := {}; var _poses: Array = []; var _tour := 0; var _sons: Array = []; var _squelettes := {}; var _boites := {}; var _t := 0; var _codes := {}; var _mots: RegEx; var _os := {}; var _deja := false

# --- que partager, qu'est-ce qui bouge ------------------------------------------------------------------------------------
func _prive(n: Node) -> bool: return n.is_in_group(EXCLU) or n.is_in_group(VISITEUR) or n is NexusPorte or n is SubViewport
func _choisi(n: Node) -> bool:
	if not seulement_coches: return true
	var p := n
	while p and p != racine.get_parent():
		if p.is_in_group(COCHE): return true
		p = p.get_parent()
	return false

## Ce que les animations déplacent : leurs pistes le nomment.
func _animes(n: Node) -> void:
	if n is AnimationPlayer:
		var base := (n as AnimationPlayer).get_node_or_null(n.root_node)
		if base:
			for a in n.get_animation_list():
				var x: Animation = n.get_animation(a)
				for i in x.get_track_count():
					var c := base.get_node_or_null(NodePath(x.track_get_path(i).get_concatenated_names()))
					if c is Node3D: _bougent[c] = true
	for e in n.get_children(true): _animes(e)

## Ce code déplace, cache ou enlève peut-être quelque chose. Celui d'un niveau entier qui ne règle que la lumière ne rend pas ses murs mobiles. Sans son texte (jeu exporté) : peut-être.
func _agit(s) -> bool:
	if s == null: return false
	if not _codes.has(s):
		var t := ""; var x = s
		while x is Script:
			if x.source_code == "": t = "position"; break
			t += x.source_code; x = x.get_base_script()
		if _mots == null: _mots = RegEx.create_from_string("(?i)position|origin|transform|rotat|scale|basis|translate|look_at|velocity|move_|tween|visible|hide\\(|show\\(|free\\(|reparent|animation|impulse|force")
		_codes[s] = _mots.search(t) != null
	return _codes[s]

## Il bouge peut-être de lui-même : un corps qui n'est pas un mur, une animation, ou du code à lui.
func _bouge(n: Node) -> bool: return _bougent.has(n) or n != racine and n is Node3D and (n.is_in_group("nexus_bouge") or _agit(n.get_script()) or n is AnimatableBody3D or n is PhysicsBody3D and not n is StaticBody3D or n is Skeleton3D or n is PathFollow3D or n is RemoteTransform3D)

## La même scène, rechargée : les visiteurs ont déjà son décor et ses formes, seul ce qui bouge est à relire.
func reprendre(a: Dictionary) -> void:
	_deja = true
	for k in a: set(k, a[k])
func garder() -> Dictionary:
	for n in _choses: _libres.append(_choses[n].id)
	return {"_formes": _formes, "_images": _images, "_ondes": _ondes, "_codes": _codes, "_id": _id, "_libres": _libres, "laisse": laisse}

# --- ouvrir -----------------------------------------------------------------------------------------------------------------
## Tout ce qui est là, un peu à chaque image pour ne pas figer le jeu.
func preparer() -> void:
	_animes(racine); var l := []; _parcourir(racine, false, l); var murs := SurfaceTool.new(); murs.begin(Mesh.PRIMITIVE_TRIANGLES); var c := [0]; var corps := []; _t = Time.get_ticks_usec()
	for x in l:
		if Time.get_ticks_usec() - _t > 8000: await get_tree().process_frame; _t = Time.get_ticks_usec()
		if not is_instance_valid(x[0]): continue
		var n: Node = x[0]
		if x[2] == "mur":
			if not _deja: _mur(n, murs, c)
		elif x[2] == "corps": corps.append(n)
		elif x[1]: _ajouter(n)
		else: _fixer(n)
	for b in corps: _solidifier(b)
	var f := murs.commit().get_faces() if c[0] > 0 else PackedVector3Array()
	if not _deja: vivant.murs(f)

func _parcourir(n: Node, mobile: bool, l: Array) -> void:
	if _prive(n): return
	if n is Node3D: mobile = mobile or _bouge(n)
	if n is Node3D and not n.visible and not mobile: return
	if n is MeshInstance3D or n is MultiMeshInstance3D or n is GridMap or n is CSGShape3D and n.is_root_shape():
		if _choisi(n): l.append([n, mobile and n is MeshInstance3D, "vu"])
	elif n is Light3D and not mobile and n.visible: _lampe(n)
	elif n is AudioStreamPlayer3D or n is AudioStreamPlayer: _son(n)
	elif n is GPUParticles3D or n is CPUParticles3D: _laisse("particules")
	elif n is SpriteBase3D or n is Label3D: _laisse("images et textes plats")
	elif n is Decal: _laisse("décalcomanies")
	if (n is GridMap or not mobile and (n is CollisionShape3D and n.get_parent() is StaticBody3D or n is CSGShape3D)): l.append([n, false, "mur"])
	if mobile and n is PhysicsBody3D and not n is CharacterBody3D and _choisi(n): l.append([n, true, "corps"])
	for e in n.get_children(true): _parcourir(e, mobile, l)

func _laisse(quoi: String) -> void: if not _deja: laisse[quoi] = laisse.get(quoi, 0) + 1

func _mur(n: Node, s: SurfaceTool, c: Array) -> void:
	if n is CollisionShape3D:
		if n.shape and not n.disabled: Exporter._forme(n.shape, n.global_transform, s, c)
	else: Exporter._mur(n, s, c)

func _lampe(n: Light3D) -> void:
	if _deja or n is DirectionalLight3D and n.sky_mode == DirectionalLight3D.SKY_MODE_SKY_ONLY: return
	var c := n.light_color.srgb_to_linear()
	if n is DirectionalLight3D: vivant.lumiere(-n.global_basis.z, c, n.light_energy * PI / 1.3, 0.0, true)
	else: vivant.lumiere(n.global_position, c, n.light_energy * PI / 2.0, n.omni_range if n is OmniLight3D else n.spot_range, false)

# --- les formes -----------------------------------------------------------------------------------------------------------------
func _image(t: Texture2D) -> int:
	if t == null: return -1
	if not _images.has(t):
		var i := t.get_image(); var k := -1
		if i and not i.is_empty():
			i = i.duplicate()
			if i.is_compressed(): i.decompress()
			i.clear_mipmaps(); i.convert(Image.FORMAT_RGBA8); k = vivant.image(i)
		if k < 0: _laisse("images")
		_images[t] = k
	return _images[t]

## Quatorze nombres (coeur/src/lib.rs, forme).
func _matiere(m: Material, uv: Array) -> PackedFloat32Array:
	if m is BaseMaterial3D:
		var c: Color = m.albedo_color.srgb_to_linear(); var l: Color = (m.emission * m.emission_energy_multiplier).srgb_to_linear() if m.emission_enabled else Color.BLACK; uv[0] = Vector2(m.uv1_scale.x, m.uv1_scale.y); uv[1] = Vector2(m.uv1_offset.x, m.uv1_offset.y); uv[2] = m.vertex_color_use_as_albedo; uv[3] = m.vertex_color_is_srgb
		var troue: bool = m.transparency == BaseMaterial3D.TRANSPARENCY_ALPHA_SCISSOR or m.transparency == BaseMaterial3D.TRANSPARENCY_ALPHA_HASH or m.transparency == BaseMaterial3D.TRANSPARENCY_ALPHA_DEPTH_PRE_PASS
		return PackedFloat32Array([c.r, c.g, c.b, m.albedo_color.a, l.r, l.g, l.b, m.metallic, m.roughness, (m.alpha_scissor_threshold if m.transparency == BaseMaterial3D.TRANSPARENCY_ALPHA_SCISSOR else 0.5) if troue else 0.0, _image(m.albedo_texture), 1 if m.transparency == BaseMaterial3D.TRANSPARENCY_ALPHA else 0, 1 if m.cull_mode == BaseMaterial3D.CULL_DISABLED else 0, 1 if m.shading_mode == BaseMaterial3D.SHADING_MODE_UNSHADED else 0])
	# un shader est un programme du jeu : on n'en garde que sa première image et sa première couleur
	var i := -1; var c := Color.WHITE
	if m is ShaderMaterial and m.shader:
		_laisse("shaders (couleur et image seulement)")
		for u in m.shader.get_shader_uniform_list():
			var v = m.get_shader_parameter(u.name)
			if v is Texture2D and i < 0: i = _image(v)
			elif v is Color and c == Color.WHITE: c = v.srgb_to_linear()
	return PackedFloat32Array([c.r, c.g, c.b, 1, 0, 0, 0, 0, 0.8, 0, i, 0, 0, 0])

## Deux squelettes pareils sont le même : celui d'avant et celui d'après un « recommencer ».
func _repos(s: Skeleton3D) -> int:
	if not _os.has(s): var l := []; _repos_de(s, l); _os[s] = l.hash()
	return _os[s]
static func _repos_de(s: Skeleton3D, l: Array) -> void:
	for b in s.get_bone_count(): l.append_array([s.get_bone_name(b), s.get_bone_parent(b), s.get_bone_rest(b)])

## Une maille et ses matières, une seule fois. `etire` : gravé dans ses points quand l'échelle n'est pas la même partout. Rend son numéro, ou −1.
func _forme(maille: Mesh, matieres: Array, squelette: Skeleton3D = null, peau: Skin = null, etire := Vector3.ONE) -> int:
	var cle := [maille, matieres, peau, _repos(squelette) if squelette else 0, etire.snapped(Vector3.ONE * 0.001)]
	if _formes.has(cle): return _formes[cle]
	var p := PackedVector3Array(); var n := PackedVector3Array(); var uv := PackedVector2Array(); var c := PackedColorArray(); var ix := PackedInt32Array(); var parts := PackedInt32Array(); var ms := PackedFloat32Array(); var os := PackedFloat32Array(); var liens := PackedInt32Array(); var poids := PackedFloat32Array(); var vers := {}
	if squelette and peau:
		for i in peau.get_bind_count(): vers[i] = peau.get_bind_bone(i) if peau.get_bind_bone(i) >= 0 else squelette.find_bone(peau.get_bind_name(i))
		var inv := {}
		for i in vers: inv[vers[i]] = peau.get_bind_pose(i)
		for b in squelette.get_bone_count():
			var r := squelette.get_bone_rest(b); var q := r.basis.get_rotation_quaternion(); var e := r.basis.get_scale(); var m: Transform3D = inv.get(b, Transform3D.IDENTITY); var y := m.basis; os.append_array([squelette.get_bone_parent(b), r.origin.x, r.origin.y, r.origin.z, q.x, q.y, q.z, q.w, e.x, e.y, e.z, y.x.x, y.y.x, y.z.x, m.origin.x, y.x.y, y.y.y, y.z.y, m.origin.y, y.x.z, y.y.z, y.z.z, m.origin.z])
	for s in maille.get_surface_count():
		if maille is ArrayMesh and maille.surface_get_primitive_type(s) != Mesh.PRIMITIVE_TRIANGLES: _laisse("lignes et points"); continue
		var a := maille.surface_get_arrays(s); var de := p.size(); var v: PackedVector3Array = a[Mesh.ARRAY_VERTEX]; var u := [Vector2.ONE, Vector2.ZERO, false, false]; var mat := _matiere(matieres[s], u); var i0 := ix.size()
		for x in v: p.append(x * etire)
		if a[Mesh.ARRAY_NORMAL]:
			for x in a[Mesh.ARRAY_NORMAL]: n.append((x / etire).normalized())
		else:
			for x in v: n.append(Vector3.UP)
		if a[Mesh.ARRAY_TEX_UV]:
			for x in a[Mesh.ARRAY_TEX_UV]: uv.append(x * u[0] + u[1])
		else: uv.resize(p.size())
		if a[Mesh.ARRAY_COLOR] and u[2]:
			for x in a[Mesh.ARRAY_COLOR]: c.append(x.srgb_to_linear() if u[3] else x)
		else:
			var blanc := PackedColorArray(); blanc.resize(v.size()); blanc.fill(Color.WHITE); c.append_array(blanc)
		if a[Mesh.ARRAY_INDEX]:
			for x in a[Mesh.ARRAY_INDEX]: ix.append(x + de)
		else:
			for x in v.size(): ix.append(x + de)
		if etire.x * etire.y * etire.z < 0:
			for k in range(i0, ix.size() - 2, 3): var x := ix[k]; ix[k] = ix[k + 1]; ix[k + 1] = x
		if not os.is_empty():
			var b = a[Mesh.ARRAY_BONES]; var w = a[Mesh.ARRAY_WEIGHTS]; var par: int = (b.size() / v.size()) if b else 0
			for k in v.size():
				for j in 4: liens.append(maxi(0, vers.get(b[k * par + j], 0)) if par else 0); poids.append(w[k * par + j] if par else (1.0 if j == 0 else 0.0))
		parts.append_array([i0, ix.size() - i0, ms.size() / 14]); ms.append_array(mat)
	var r := -1
	if not ix.is_empty(): r = vivant.forme(p, n, uv, c, ix, parts, ms, os, liens, poids)
	if r < 0: _laisse("formes refusées (trop lourdes, ou plus de 500)")
	_formes[cle] = r; return r

static func _matieres(n: Node3D, m: Mesh) -> Array:
	var l := []
	for i in m.get_surface_count(): l.append(n.get_active_material(i) if n is MeshInstance3D else n.material_override if n is GeometryInstance3D and n.material_override else m.surface_get_material(i))
	return l

# --- ce qui est posé pour toujours ---------------------------------------------------------------------------------------------
func _fixer(n: Node) -> void:
	if n is MeshInstance3D:
		if n.mesh: _poser(n.mesh, _matieres(n, n.mesh), n.global_transform); _poses.append([n, n.global_transform])
	elif n is MultiMeshInstance3D:
		if n.multimesh and n.multimesh.mesh:
			for i in n.multimesh.instance_count if n.multimesh.visible_instance_count < 0 else n.multimesh.visible_instance_count: _poser(n.multimesh.mesh, _matieres(n, n.multimesh.mesh), n.global_transform * n.multimesh.get_instance_transform(i))
	elif n is CSGShape3D:
		var m: Array = n.get_meshes()
		if m.size() > 1: _poser(m[1], _matieres(n, m[1]), n.global_transform * m[0])
	elif n is GridMap and n.mesh_library:
		for k in n.get_used_cells():
			var i: int = n.get_cell_item(k); var m: Mesh = n.mesh_library.get_item_mesh(i)
			if m: _poser(m, _matieres(n, m), n.global_transform * Transform3D(n.get_cell_item_basis(k).scaled(Vector3.ONE * n.cell_scale), n.map_to_local(k)) * n.mesh_library.get_item_mesh_transform(i))

func _poser(m: Mesh, matieres: Array, t: Transform3D) -> void:
	if _deja: return
	var e := t.basis.get_scale(); var pareil := absf(e.x - e.y) < 0.001 * absf(e.x) and absf(e.x - e.z) < 0.001 * absf(e.x) and t.basis.determinant() > 0
	if pareil: vivant.fixe(_forme(m, matieres), t); return
	if t.basis.determinant() < 0: e.y = -absf(e.y)
	vivant.fixe(_forme(m, matieres, null, null, e), Transform3D(t.basis.orthonormalized() if t.basis.determinant() > 0 else Basis(t.basis.x.normalized(), -t.basis.y.normalized(), t.basis.z.normalized()), t.origin))

# --- ce qui bouge -------------------------------------------------------------------------------------------------------------------
class Chose:
	var n: MeshInstance3D
	var id: int
	var forme := -1
	var maille: Mesh
	var matieres: Array
	var corps: PhysicsBody3D
	var boite := AABB()
	var solide := false
	var squelette: Skeleton3D
	var avant := Vector3.INF

func _ajouter(n: MeshInstance3D) -> void:
	if _choses.has(n) or n.mesh == null: return
	var c := Chose.new(); c.n = n
	if _libres.is_empty(): _id += 1; c.id = _id
	else: c.id = _libres.pop_front()
	if c.id > 60000: return
	if n.skin and n.get_node_or_null(n.skeleton) is Skeleton3D: c.squelette = n.get_node(n.skeleton)
	_choses[n] = c; _former(c)

## Un corps qui bouge et sur lequel on tient : sa première maille, ou la plus proche à côté de lui, porte sa boîte.
func _solidifier(b: PhysicsBody3D) -> void:
	if _boites.has(b): return
	var p: Node = b; var c: Chose = null
	while p and c == null:
		for n in _choses:
			if is_instance_valid(n) and (p.is_ancestor_of(n) or p == n) and not _choses[n].solide: c = _choses[n]; break
		if p == racine: break
		p = p.get_parent()
	var a := _boite(b)
	if c and a.size != Vector3.ZERO: _boites[b] = true; c.corps = b; c.boite = a; c.solide = true

func _dur(b: PhysicsBody3D) -> bool:
	if b.collision_layer == 0: return false
	for e in b.get_children():
		if e is CollisionShape3D and not e.disabled: return true
	return false

func _former(c: Chose) -> void: c.maille = c.n.mesh; c.matieres = _matieres(c.n, c.n.mesh); c.forme = _forme(c.maille, c.matieres, c.squelette, c.n.skin if c.squelette else null)

## La boîte de toutes les formes d'un corps, dans son repère.
func _boite(b: PhysicsBody3D) -> AABB:
	var r := AABB(); var un := true
	for e in b.get_children():
		if e is CollisionShape3D and e.shape and not e.disabled:
			var a: AABB = e.transform * _etendue(e.shape)
			if un: r = a; un = false
			else: r = r.merge(a)
	return r

static func _etendue(f: Shape3D) -> AABB:
	if f is BoxShape3D: return AABB(-f.size / 2, f.size)
	if f is SphereShape3D: return AABB(-Vector3.ONE * f.radius, Vector3.ONE * f.radius * 2)
	if f is CapsuleShape3D or f is CylinderShape3D: var d := Vector3(f.radius, f.height / 2, f.radius); return AABB(-d, d * 2)
	var p: PackedVector3Array = f.points if f is ConvexPolygonShape3D else f.get_faces() if f is ConcavePolygonShape3D else PackedVector3Array()
	if p.is_empty(): return AABB()
	var r := AABB(p[0], Vector3.ZERO)
	for x in p: r = r.expand(x)
	return r

## À chaque image du jeu : tout ce qui bouge, là où c'est. Le cœur ne fait partir que ce qui a changé.
func dire() -> void:
	var ent := PackedInt32Array(); var nb := PackedFloat32Array(); var os := PackedFloat32Array(); var n_os := 0; _squelettes.clear(); var partis := []
	for n in _choses:
		var c: Chose = _choses[n]
		if not is_instance_valid(n) or not n.is_inside_tree(): partis.append(n); continue
		if not n.is_visible_in_tree() or n.transparency >= 1.0: c.avant = Vector3.INF; continue
		if n.mesh != c.maille or (_tour + c.id) % 30 == 0 and n.mesh and _matieres(n, n.mesh) != c.matieres:
			if n.mesh == null: continue
			_former(c)
		if c.forme < 0: continue
		var t: Transform3D = c.squelette.global_transform if c.squelette else n.global_transform; var e := t.basis.get_scale()
		if absf(e.x * e.y * e.z) < 1e-9: continue
		if t.basis.determinant() < 0: e = -e
		var q := t.basis.get_rotation_quaternion() if e.x > 0 else (t.basis * Basis.from_scale(-Vector3.ONE)).get_rotation_quaternion(); var p := t.origin; var d := 0; var bas := Vector3.ZERO; var haut := Vector3.ZERO; var de := 0; var combien := 0
		if c.solide and is_instance_valid(c.corps) and _dur(c.corps): var b: AABB = c.corps.global_transform * c.boite; bas = b.position - p; haut = b.end - p; d = 1
		if c.avant == Vector3.INF or c.avant.distance_squared_to(p) > 9.0: d |= 2
		c.avant = p
		if c.squelette:
			if not _squelettes.has(c.squelette):
				_squelettes[c.squelette] = n_os
				for b in c.squelette.get_bone_count(): var x: Vector3 = c.squelette.get_bone_pose_position(b); var y: Quaternion = c.squelette.get_bone_pose_rotation(b); os.append_array([x.x, x.y, x.z, y.x, y.y, y.z, y.w])
				n_os += c.squelette.get_bone_count()
			de = _squelettes[c.squelette]; combien = c.squelette.get_bone_count()
		ent.append_array([c.id, d, c.forme, de, combien]); nb.append_array([p.x, p.y, p.z, q.x, q.y, q.z, q.w, e.x, e.y, e.z, bas.x, bas.y, bas.z, haut.x, haut.y, haut.z])
	for n in partis: _libres.append(_choses[n].id); _choses.erase(n)
	vivant.choses(ent, nb, os); _ecouter(); _tour += 1
	# un décor cru immobile, qui bouge ou s'en va : le dire, on ne peut plus le reprendre aux visiteurs
	for k in mini(20, _poses.size()):
		var x: Array = _poses[(_tour * 20 + k) % _poses.size()]
		if x[1] != null and (not is_instance_valid(x[0]) or not x[0].is_visible_in_tree() or not x[0].global_transform.is_equal_approx(x[1])):
			if x[1] != null: _laisse("décor qui a bougé"); push_warning("nexus : « %s » bouge, mais il a été partagé comme un décor. Coche « Il bouge » dans son inspecteur (groupe nexus_bouge)." % (x[0].name if is_instance_valid(x[0]) else "?"))
			x[1] = null

## Né en cours de partie.
func arrive(n: Node) -> void:
	if not n is MeshInstance3D or not ouvert or not n.is_inside_tree() or not _choisi(n): return
	var p := n; var corps: PhysicsBody3D = null
	while p and p != racine:
		if _prive(p): return
		if corps == null and p is PhysicsBody3D and not p is CharacterBody3D: corps = p
		p = p.get_parent()
	if p == racine:
		_ajouter(n)
		if corps: _solidifier(corps)

func combien() -> int: return _choses.size()

# --- les bruits ----------------------------------------------------------------------------------------------------------------------
func _son(n: Node) -> void:
	if n.stream: _sons.append({"n": n, "k": _onde(n.stream), "ou": -1.0})
var _ondes := {}
## N'importe quel son du moteur, joué une fois dans le vide : dix secondes au plus, une voix.
func _onde(s: AudioStream) -> int:
	if _ondes.has(s): return _ondes[s]
	var k := -1; var d := s.get_length(); var p := s.instantiate_playback()
	if p and d > 0.0:
		var hz := int(AudioServer.get_mix_rate()); var n := int(minf(d, 10.0) * hz); var pas := 2 if hz > 32000 else 1; p.start(0.0); var f: PackedVector2Array = p.mix_audio(1.0, n); var b := PackedByteArray(); b.resize(f.size() / pas * 2)
		for i in f.size() / pas: b.encode_s16(i * 2, int(clampf((f[i * pas].x + f[i * pas].y) * 0.5, -1.0, 1.0) * 32767.0))
		if b.size() > 0: k = vivant.son(hz / pas, b)
	if k < 0: _laisse("sons")
	_ondes[s] = k; return k

func _ecouter() -> void:
	for x in _sons:
		if not is_instance_valid(x.n): continue
		var ou: float = x.n.get_playback_position() if x.n.playing and not x.n.stream_paused else -1.0
		if ou >= 0.0 and (x.ou < 0.0 or ou < x.ou - 0.05) and x.k >= 0: vivant.bruit(x.k, x.n.global_position if x.n is AudioStreamPlayer3D else Vector3.ZERO, clampf(db_to_linear(x.n.volume_db), 0.0, 1.0), (x.n.max_distance if x.n.max_distance > 0.0 else 40.0) if x.n is AudioStreamPlayer3D else 40.0, not x.n is AudioStreamPlayer3D)
		x.ou = ou
