## Une scène Godot 4 devient un univers du nexus : un dossier avec monde.glb, que « univers DOSSIER » ouvre à tous.
## En ligne de commande : godot --headless --path PROJET --script addons/nexus/exporter.gd -- res://scene.tscn DOSSIER
## Pose un Marker3D nommé « Porte » pour choisir où l'on arrive (il regarde vers +Z), sinon le nexus choisit un endroit dégagé.
extends SceneTree

func _init() -> void:
	var a := OS.get_cmdline_user_args()
	if a.size() < 2:
		print("exporter.gd -- res://scene.tscn DOSSIER"); quit(2); return
	_aller.call_deferred(a[0], a[1])

func _aller(chemin: String, sortie: String) -> void:
	var p := load(chemin) as PackedScene
	if p == null: print("pas de scène : ", chemin); quit(1); return
	var s := p.instantiate()
	_sans_code(s); root.add_child(s); await process_frame
	var e := exporter(s, sortie); print("exporté dans ", sortie) if e == OK else print("raté : ", error_string(e)); quit(0 if e == OK else 1)

## Rien du jeu ne tourne pendant l'export : seulement ce qui est posé dans la scène.
static func _sans_code(n: Node) -> void:
	n.set_script(null)
	for e in n.get_children(): _sans_code(e)

static func exporter(scene: Node, sortie: String) -> Error:
	DirAccess.make_dir_recursive_absolute(sortie)
	var copie := Node3D.new(); copie.name = "monde"; var solides := SurfaceTool.new(); solides.begin(Mesh.PRIMITIVE_TRIANGLES); var n := [0]; var perdus := {}
	var tout := scene.duplicate(0) as Node; copie.add_child(tout); _nettoyer(tout, perdus)
	_collisions(scene, solides, n)
	if n[0] > 0:
		var m := MeshInstance3D.new(); m.name = "murs-colonly"; m.mesh = solides.commit(); copie.add_child(m)
	var d := GLTFDocument.new(); var st := GLTFState.new(); var e := d.append_from_scene(copie, st)
	if e == OK: e = d.write_to_filesystem(st, sortie.path_join("monde.glb"))
	copie.free(); print(n[0], " triangles de collision")
	for k in perdus: print("laissé : ", k, " (", perdus[k], ")")
	if e == OK and not FileAccess.file_exists(sortie.path_join("univers.json")):
		var f := FileAccess.open(sortie.path_join("univers.json"), FileAccess.WRITE); f.store_string(JSON.stringify({"nom": str(ProjectSettings.get_setting("application/config/name", "Un monde")).left(40), "decor": _ciel(scene)}, "\t"))
	return e

## Ce que glTF ne sait pas dire s'en va ; on le signale.
static func _nettoyer(n: Node, perdus: Dictionary) -> void:
	for e in n.get_children():
		var quoi := ""
		if e is CanvasItem or e is CanvasLayer: quoi = "l'interface"
		elif e is GPUParticles3D or e is CPUParticles3D: quoi = "les particules"
		elif e is AudioStreamPlayer3D or e is AudioStreamPlayer: quoi = "les sons"
		elif e is AnimationPlayer or e is AnimationTree: quoi = "les animations"
		elif e is Camera3D: quoi = "les caméras"
		if quoi != "": perdus[quoi] = perdus.get(quoi, 0) + 1; n.remove_child(e); e.free(); continue
		if e is Node3D and not e.visible and not e.name.to_lower().begins_with("porte"): n.remove_child(e); e.free(); continue
		if e is MeshInstance3D and e.mesh:
			for i in e.mesh.get_surface_count():
				if e.get_active_material(i) is ShaderMaterial: perdus["les shaders (couleur unie à la place)"] = perdus.get("les shaders (couleur unie à la place)", 0) + 1
		_nettoyer(e, perdus)

## Les murs et les sols tels que le jeu les connaît : ce qui ne bouge pas.
static func _collisions(n: Node, s: SurfaceTool, c: Array) -> void:
	if n is CollisionShape3D and n.shape and not n.disabled and n.get_parent() is StaticBody3D: _forme(n.shape, n.global_transform, s, c)
	else: _mur(n, s, c)
	for e in n.get_children(): _collisions(e, s, c)

static func _mur(n: Node, s: SurfaceTool, c: Array) -> void:
	if n is CSGShape3D and n.use_collision and n.is_root_shape():
		var m = n.get_meshes()
		if m.size() > 1: _faces(m[1].get_faces(), n.global_transform * m[0], s, c)
	elif n is GridMap and n.mesh_library:
		for k in n.get_used_cells():
			var i: int = n.get_cell_item(k); var t: Transform3D = n.global_transform * Transform3D(n.get_cell_item_basis(k).scaled(Vector3.ONE * n.cell_scale), n.map_to_local(k)); var l: Array = n.mesh_library.get_item_shapes(i)
			for j in range(0, l.size() - 1, 2): _forme(l[j], t * l[j + 1], s, c)

static func _forme(f: Shape3D, t: Transform3D, s: SurfaceTool, c: Array) -> void:
	var m: PrimitiveMesh = null
	if f is ConcavePolygonShape3D: _faces(f.get_faces(), t, s, c); return
	if f is ConvexPolygonShape3D:
		if f.points.size() > 3: _faces(_enveloppe(f.points), t, s, c)
		return
	if f is HeightMapShape3D:
		var w: int = f.map_width; var q := PackedVector3Array(); var g := func(x: int, z: int) -> Vector3: return Vector3(x - (w - 1) / 2.0, f.map_data[z * w + x], z - (f.map_depth - 1) / 2.0)
		for z in f.map_depth - 1:
			for x in w - 1: q.append_array([g.call(x, z), g.call(x + 1, z), g.call(x, z + 1), g.call(x + 1, z), g.call(x + 1, z + 1), g.call(x, z + 1)])
		_faces(q, t, s, c); return
	if f is WorldBoundaryShape3D: m = PlaneMesh.new(); m.size = Vector2(400, 400); t = t * Transform3D(Basis(Quaternion(Vector3.UP, f.plane.normal)), f.plane.normal * f.plane.d)
	elif f is BoxShape3D: m = BoxMesh.new(); m.size = f.size
	elif f is SphereShape3D: m = SphereMesh.new(); m.radius = f.radius; m.height = f.radius * 2; m.radial_segments = 16; m.rings = 8
	elif f is CylinderShape3D: m = CylinderMesh.new(); m.top_radius = f.radius; m.bottom_radius = f.radius; m.height = f.height; m.radial_segments = 16
	elif f is CapsuleShape3D: m = CapsuleMesh.new(); m.radius = f.radius; m.height = f.height; m.radial_segments = 16
	if m: _faces(m.get_faces(), t, s, c)

static func _faces(f: PackedVector3Array, t: Transform3D, s: SurfaceTool, c: Array) -> void:
	for p in f: s.add_vertex(t * p)
	c[0] += f.size() / 3

## L'enveloppe d'un nuage de points : chaque plan qui laisse tous les autres du même côté.
static func _enveloppe(p: PackedVector3Array) -> PackedVector3Array:
	var r := PackedVector3Array(); var n := mini(p.size(), 48)
	for i in n:
		for j in range(i + 1, n):
			for k in range(j + 1, n):
				var q := Plane(p[i], p[j], p[k])
				if q.normal.length_squared() < 0.5: continue
				var a := false; var b := false
				for x in n:
					var d := q.distance_to(p[x]); a = a or d > 0.001; b = b or d < -0.001
					if a and b: break
				if not (a and b): r.append_array([p[i], p[j], p[k]])
	return r

## Le ciel et le brouillard de la scène, s'ils sont faits de couleurs.
## Un ciel en image : un tour complet, à l'horizon au milieu.
static func _panorama(e: Environment) -> Image:
	var m = e.sky.sky_material if e.sky else null; var t: Texture2D = m.panorama if m is PanoramaSkyMaterial else null; var i := t.get_image() if t else null
	if i == null or i.is_empty(): return null
	i = i.duplicate()
	if i.is_compressed(): i.decompress()
	i.clear_mipmaps(); i.convert(Image.FORMAT_RGBAF); i.resize(1024, 512, Image.INTERPOLATE_BILINEAR)
	# le jeu l'éclaircit ou l'assombrit ; l'image, elle, est en sRGB
	var k := pow(maxf(e.background_energy_multiplier * m.energy_multiplier, 0.0), 1.0 / 2.2)
	if absf(k - 1.0) > 0.02: i.adjust_bcs(k, 1.0, 1.0)
	i.convert(Image.FORMAT_RGBA8); return i

static func _ciel(scene: Node) -> Dictionary:
	var l := scene.find_children("*", "WorldEnvironment", true, false); var r := {}
	if l.is_empty() or l[0].environment == null: return r
	var e: Environment = l[0].environment; var v := func(c: Color) -> Array: var q := c.srgb_to_linear(); return [q.r, q.g, q.b]
	if e.sky and e.sky.sky_material is ProceduralSkyMaterial: var m: ProceduralSkyMaterial = e.sky.sky_material; r["ciel"] = {"haut": v.call(m.sky_top_color), "horizon": v.call(m.sky_horizon_color), "bas": v.call(m.ground_bottom_color)}
	elif e.sky and e.background_mode == Environment.BG_SKY and _panorama(e) != null:
		var i := _panorama(e); i.resize(1, 6, Image.INTERPOLATE_LANCZOS); var a: Array = v.call(i.get_pixel(0, 0)); var b: Array = v.call(i.get_pixel(0, 2).lerp(i.get_pixel(0, 3), 0.5)); r["ciel"] = {"haut": a, "horizon": b, "bas": v.call(i.get_pixel(0, 5))}
		# ces trois couleurs éclairent aussi : si le jeu a choisi sa lumière ambiante, c'est elle
		if e.ambient_light_source == Environment.AMBIENT_SOURCE_COLOR: var amb: Array = v.call(e.ambient_light_color * e.ambient_light_energy); r["ciel"] = {"haut": amb, "horizon": amb, "bas": amb}
	elif e.background_mode == Environment.BG_COLOR: r["ciel"] = {"haut": v.call(e.background_color), "horizon": v.call(e.background_color), "bas": v.call(e.background_color)}
	if e.fog_enabled and e.fog_density > 0: r["brouillard"] = {"couleur": v.call(e.fog_light_color), "debut": 0.2 / e.fog_density, "fin": 3.0 / e.fog_density}
	return r
