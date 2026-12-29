@tool
@icon("porte.svg")
class_name NexusPorte extends Node3D
## Une porte vers les autres univers. Posée dans un jeu, elle fait deux choses, chacune facultative :
## — « ouvert » : la partie en cours devient un univers ; ceux qui viennent (d'un vrai Minecraft, d'un autre jeu) arrivent par ici et voient tout bouger ;
## — « mene_a » : le joueur qui la passe est dans un autre univers, et revient par la même.
## Son avant est son axe +Z (la flèche bleue) : c'est de ce côté qu'on se tient devant. Ses pieds sont au sol.

## Un visiteur entre. `corps` : un CharacterBody3D posé dans ta scène, dans le groupe « nexus_visiteur » ; il suit le vrai visiteur, et tes Area3D le voient. `nom` : le même à chaque visite.
signal visiteur_entre(corps: CharacterBody3D, nom: String)
signal visiteur_sorti(corps: CharacterBody3D)
## Il s'est servi de cet objet (coché « On peut s'en servir »).
signal visiteur_agit(corps: CharacterBody3D, objet: Node3D)
## Il est tombé hors du monde ; il est déjà revenu à la porte.
signal visiteur_tombe(corps: CharacterBody3D)
## Notre univers est ouvert. `invitation` : le code à donner, vide si tout le monde peut venir.
signal ouverte(invitation: String)
signal souci(pourquoi: String)
## Le joueur d'ici est parti dans un autre univers, puis revenu.
signal parti(univers: String)
signal revenu

enum Qui { PERSONNE, SUR_INVITATION, TOUT_LE_MONDE }
enum Quoi { TOUT, SEULEMENT_COCHES }

## Le nom de ton univers. Vide : celui du projet.
@export var nom := ""
## Qui peut venir dans ta partie.
@export var ouvert := Qui.PERSONNE
## Ce que les visiteurs voient : tout, ou seulement ce qui est coché « Partagé ».
@export var partage := Quoi.TOUT
## Où elle mène : un code d'invitation, ou le nom d'un univers ouvert. Vide : le joueur choisit devant la porte (E).
@export var mene_a := ""
@export var taille := Vector2(2.0, 2.6)
@export_group("Visiteurs")
## En mètres. 0 : comme ton joueur.
@export var hauteur := 0.0
@export var vitesse := 4.6
## Jusqu'où il saute, en mètres.
@export var saut := 1.25
@export_group("")
## Ton joueur. Vide : trouvé tout seul (le CharacterBody3D de la scène).
@export var joueur: Node3D

const COUCHE := 1 << 19
static var _coeur: RefCounted
var vivant: RefCounted; var _partage: NexusPartage; var visiteurs := {}; var _gens := {}; var _ouvre := false; var _dit := ""
var univers: NexusUnivers; var dehors := false; var _entree := ""; var _vue: SubViewport; var _cam: Camera3D; var _plan: MeshInstance3D; var _cadre: Node3D; var _avant := Vector3.INF; var _arrive := Transform3D(); var _retour: SubViewport; var _cam_retour: Camera3D; var _plan_retour: MeshInstance3D; var _toile: CanvasLayer; var _mot: Label; var _tourne := 0.0; var _leve := 0.0; var _rendre := []; var _pieds := Vector3.INF; var _panneau: Control; var _souris := 0; var _demande := ""; var _essai := 0.0; var _rate := {}
## Pour un essai sans clavier : (avance, droite), boutons.
var pilote := Vector2.ZERO; var pilote_boutons := 0; var piloter := false

static func coeur() -> RefCounted:
	if _coeur == null and ClassDB.class_exists("NexusCoeur"):
		_coeur = ClassDB.instantiate("NexusCoeur"); var d := ProjectSettings.globalize_path("user://nexus") if OS.get_environment("NEXUS_DOSSIER") == "" else OS.get_environment("NEXUS_DOSSIER"); DirAccess.make_dir_recursive_absolute(d); _coeur.ouvrir(d, JSON.stringify({"seul": OS.get_environment("NEXUS_SEUL") == "1"}))
	return _coeur
## [{cle, nom, entree, portes}] : où l'on peut aller en ce moment.
static func univers_ouverts() -> Array:
	var c := coeur(); var j = JSON.parse_string(c.univers()) if c else null; return j.univers if j is Dictionary else []

func _ready() -> void:
	_dessiner()
	if Engine.is_editor_hint(): return
	add_to_group("nexus_prive")
	if coeur() == null: push_error("nexus : la bibliothèque (addons/nexus/bin) manque pour ce système"); return
	if joueur == null: joueur = _trouver(get_tree().current_scene)
	if ouvert != Qui.PERSONNE: _ouvrir.call_deferred()

func _trouver(n: Node) -> Node3D:
	if n is CharacterBody3D and not n.is_in_group(NexusPartage.VISITEUR) and (n.is_in_group("player") or n.get_script() != null): return n
	for e in n.get_children() if n else []:
		var r := _trouver(e)
		if r: return r
	return null

func _exit_tree() -> void:
	if Engine.is_editor_hint(): return
	if dehors: revenir()
	if get_tree().node_added.is_connected(_ne): get_tree().node_added.disconnect(_ne)
	if vivant == null: return
	if _partage == null or not _partage.ouvert: vivant.fermer(); vivant = null; return
	# le jeu recommence peut-être sa scène : les visiteurs restent dedans, la porte d'après reprend tout
	var g := {"cle": _cle(), "vivant": vivant, "partage": _partage.garder(), "gens": _gens, "dedans": visiteurs.keys(), "dit": _dit}; _garde = g; vivant = null
	get_tree().create_timer(8.0, true, false, true).timeout.connect(func() -> void: if NexusPorte._garde.get("vivant") == g.vivant: NexusPorte._garde = {}; g.vivant.fermer())

static var _garde := {}; var _dite := 0
func _cle() -> String: return "%s|%s|%s|%d" % [owner.scene_file_path if owner else "", name, nom, ouvert]
func _ne(n: Node) -> void: if _partage and n is MeshInstance3D: _partage.arrive.call_deferred(n)

# --- accueillir ------------------------------------------------------------------------------------------------------------------
func _ouvrir() -> void:
	if _ouvre: return
	_ouvre = true; await get_tree().process_frame; await get_tree().process_frame
	if not _garde.is_empty():
		var g := _garde; _garde = {}
		if g.cle == _cle():
			vivant = g.vivant; _gens = g.gens; _dit = g.dit; _partage = NexusPartage.new(); _partage.vivant = vivant; _partage.racine = get_tree().current_scene; _partage.seulement_coches = partage == Quoi.SEULEMENT_COCHES; _partage.reprendre(g.partage); add_child(_partage); await _partage.preparer()
			if vivant == null: return
			for q in g.dedans: visiteurs[q] = _corps(); visiteur_entre.emit(visiteurs[q], _gens.get(q, ""))
			_partage.ouvert = true; get_tree().node_added.connect(_ne); return
		g.vivant.fermer()
	var h := hauteur if hauteur > 0.0 else _haut(joueur); var o := {"nom": nom if nom != "" else str(ProjectSettings.get_setting("application/config/name", "Un jeu")), "id": str(get_path()).md5_text().left(8) if nom == "" else nom, "invitation": ouvert == Qui.SUR_INVITATION, "porte": [global_position.x, global_position.y, global_position.z], "yaw": -rad_to_deg(global_rotation.y), "seul": OS.get_environment("NEXUS_SEUL") == "1",
		"voyageur": {"hauteur": h, "oeil": h * 0.9, "largeur": h / 3.0, "marche": vitesse, "course": vitesse * 1.6, "gravite": 18.0, "saut": sqrt(2.0 * 18.0 * saut), "marche_haute": h * 0.3}, "sans_soleil": true}
	# seulement pour un banc d'essai : une adresse fixe, un nom, un serveur voisin réglé à la main
	if OS.get_environment("NEXUS_ECOUTE") != "": o["ecoute"] = OS.get_environment("NEXUS_ECOUTE")
	if OS.get_environment("NEXUS_VOISIN") != "": var v := OS.get_environment("NEXUS_VOISIN").split("="); o["voisins"] = {v[1]: v[2]}; o["id"] = v[0]
	var scene := get_tree().current_scene; o.merge(NexusPartage.Exporter._ciel(scene)); var w := scene.find_children("*", "WorldEnvironment", true, false); var fond: Image = NexusPartage.Exporter._panorama(w[0].environment) if not w.is_empty() and w[0].environment and w[0].environment.background_mode == Environment.BG_SKY else null
	if fond: o.ciel.merge({"image": 0, "tours": 1, "milieu": 0.5, "hauteur": PI})
	vivant = ClassDB.instantiate("NexusVivant"); vivant.creer(coeur(), JSON.stringify(o))
	if fond: vivant.image(fond)
	_partage = NexusPartage.new(); _partage.vivant = vivant; _partage.racine = scene; _partage.seulement_coches = partage == Quoi.SEULEMENT_COCHES; add_child(_partage)
	for n in get_tree().get_nodes_in_group("nexus_cible"):
		if n is Node3D and scene.is_ancestor_of(n): vivant.cible(str(scene.get_path_to(n)).right(40), n.global_position, n.get_meta("nexus_rayon", 0.8), n.get_meta("nexus_mot", "Utiliser"))
	await _partage.preparer()
	if vivant == null: return
	_partage.ouvert = true; get_tree().node_added.connect(_ne)
	_partage.dire(); vivant.ouvrir()

static func _haut(j: Node3D) -> float:
	if j is CharacterBody3D:
		for e in j.get_children():
			if e is CollisionShape3D and e.shape: return clampf(NexusPartage._etendue(e.shape).size.y * e.global_basis.get_scale().y, 0.4, 4.0)
	return 1.8

func _accueillir() -> void:
	if vivant == null or _partage == null or not _partage.ouvert: return
	# soixante fois par seconde suffisent : rien ne part plus souvent que vingt
	var m := Time.get_ticks_usec()
	if m - _dite < 16000: return
	_dite = m
	_partage.dire(); var e = JSON.parse_string(vivant.etat()); var s := "" if e == null else str(e.souci) if e.souci != "" else ("ouvert" + str(e.invitation) if e.ouvert else "")
	if s != _dit:
		_dit = s
		if s.begins_with("ouvert"): var i := "" if e.invitation == null else str(e.invitation); print("nexus : « %s » est ouvert%s ; %d formes, %d choses qui bougent%s" % [e.nom, " ; invitation : " + i if i != "" else "", e.formes, e.choses, "" if _partage.laisse.is_empty() else " ; laissé : " + str(_partage.laisse)]); ouverte.emit(i)
		elif s != "": push_warning("nexus : " + s); souci.emit(s)
	while true:
		var g: String = vivant.geste()
		if g == "": break
		var d: Dictionary = JSON.parse_string(g); var qui := int(d.qui); var c = visiteurs.get(qui)
		match d.quoi:
			"regarde": _gens[qui] = d.visiteur
			"entre":
				_gens[qui] = d.visiteur
				if c == null: c = _corps(); visiteurs[qui] = c
				visiteur_entre.emit(c, d.visiteur)
			"sort": if c: visiteurs.erase(qui); visiteur_sorti.emit(c); c.queue_free()
			"agit": if c: var n := get_tree().current_scene.get_node_or_null(d.cible); visiteur_agit.emit(c, n)
			"tombe": if c: visiteur_tombe.emit(c)
	var l: PackedFloat32Array = vivant.venus()
	for i in range(0, l.size(), 12):
		var c = visiteurs.get(int(l[i]))
		if c == null: continue
		c.velocity = Vector3(l[i + 4], l[i + 5], l[i + 6]); c.global_position = c.global_position.lerp(Vector3(l[i + 1], l[i + 2], l[i + 3]), 0.35) if c.has_meta("la") else Vector3(l[i + 1], l[i + 2], l[i + 3]); c.set_meta("la", true); c.rotation.y = lerp_angle(c.rotation.y, l[i + 7], 0.35)

## Le corps d'un visiteur chez nous : rien qu'un corps que les zones et les objets du jeu reconnaissent.
func _corps() -> CharacterBody3D:
	var h := hauteur if hauteur > 0.0 else _haut(joueur); var c := CharacterBody3D.new(); c.name = "Visiteur"; c.add_to_group(NexusPartage.VISITEUR); var f := CollisionShape3D.new(); f.shape = CapsuleShape3D.new(); f.shape.radius = h / 6.0; f.shape.height = h; f.position.y = h / 2.0; c.add_child(f)
	var m := MeshInstance3D.new(); m.mesh = CapsuleMesh.new(); m.mesh.radius = h / 6.0; m.mesh.height = h; m.position.y = h / 2.0; var a := StandardMaterial3D.new(); a.albedo_color = Color(0.29, 0.75, 0.78); a.roughness = 0.5; m.material_override = a; c.add_child(m)
	var v := MeshInstance3D.new(); v.mesh = BoxMesh.new(); v.mesh.size = Vector3(h / 5.0, h / 12.0, h / 10.0); v.position = Vector3(0, h * 0.86, -h / 8.0); var b := StandardMaterial3D.new(); b.albedo_color = Color(0.05, 0.08, 0.12); b.metallic = 0.6; b.roughness = 0.2; v.material_override = b; c.add_child(v)
	if joueur is CollisionObject3D: c.collision_layer = joueur.collision_layer; c.collision_mask = 0; c.add_collision_exception_with(joueur)
	get_tree().current_scene.add_child(c); return c

## Tes règles déplacent un visiteur. `tourne` : où il regarde (rotation.y), facultatif.
func deplacer(corps: CharacterBody3D, ou: Vector3, tourne := NAN) -> void:
	for q in visiteurs:
		if visiteurs[q] == corps: vivant.placer(q, ou, tourne)
## Un message pour lui (ou pour tous, si `corps` est nul) : docs/PROTOCOLE.md, « menu », « voile », « calques ».
func envoyer(corps: CharacterBody3D, message: Dictionary) -> void:
	for q in visiteurs:
		if corps == null or visiteurs[q] == corps: vivant.dire(q, JSON.stringify(message))

# --- la porte --------------------------------------------------------------------------------------------------------------------------
func _dessiner() -> void:
	if _cadre: _cadre.queue_free()
	_cadre = Node3D.new(); add_child(_cadre, false, Node.INTERNAL_MODE_BACK); var m := StandardMaterial3D.new(); m.albedo_color = Color(0.36, 0.62, 0.66); m.emission_enabled = true; m.emission = Color(0.16, 0.42, 0.45); m.roughness = 0.4
	for x in [[Vector3(-taille.x / 2 - 0.08, taille.y / 2, 0), Vector3(0.16, taille.y + 0.32, 0.24)], [Vector3(taille.x / 2 + 0.08, taille.y / 2, 0), Vector3(0.16, taille.y + 0.32, 0.24)], [Vector3(0, taille.y + 0.08, 0), Vector3(taille.x, 0.16, 0.24)], [Vector3(0, -0.02, 0), Vector3(taille.x, 0.04, 0.24)]]:
		var b := MeshInstance3D.new(); b.mesh = BoxMesh.new(); b.mesh.size = x[1]; b.position = x[0]; b.material_override = m; _cadre.add_child(b)

func _plan_de(t: Texture2D) -> MeshInstance3D:
	var q := MeshInstance3D.new(); q.mesh = QuadMesh.new(); q.mesh.size = taille; q.position.y = taille.y / 2.0; q.layers = COUCHE; q.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF; var s := ShaderMaterial.new(); s.shader = Shader.new()
	# l'autre côté est dessiné du même œil : chaque point de la porte montre celui qui est derrière, au même endroit de l'écran
	s.shader.code = "shader_type spatial;\nrender_mode unshaded, cull_disabled, fog_disabled;\nuniform sampler2D vue : source_color, filter_linear; uniform float la;\nvoid fragment() { vec2 p = UV * 6.0; float o = sin(p.x * 3.0 + TIME) * sin(p.y * 4.0 - TIME * 1.3); ALBEDO = mix(vec3(0.05, 0.16, 0.2) + 0.04 * o, texture(vue, SCREEN_UV).rgb, la); }\n"; s.set_shader_parameter("vue", t); q.material_override = s; return q

func _joindre(e: String) -> void:
	_quitter(); _entree = e; _vue = SubViewport.new(); _vue.own_world_3d = true; _vue.name = "Univers"; _vue.render_target_update_mode = SubViewport.UPDATE_WHEN_VISIBLE; _vue.msaa_3d = get_viewport().msaa_3d; _vue.positional_shadow_atlas_size = 2048; add_child(_vue); _vue.size = get_viewport().get_visible_rect().size; _cam = Camera3D.new(); _vue.add_child(_cam); _cam.current = true; univers = NexusUnivers.new(); univers.physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF; _vue.add_child(univers); _plan = _plan_de(_vue.get_texture()); add_child(_plan)
	univers.rompu.connect(_rompu); univers.pret.connect(_pret)
	univers.ouvrir(coeur(), e)

func _pret() -> void:
	_arrive = Transform3D(Basis(Vector3.UP, univers.infos.tourne), univers.infos.porte); _plan.material_override.set_shader_parameter("la", 1.0); print("nexus : la porte montre « %s »" % univers.visite.nom())

func _rompu(p: String) -> void:
	push_warning("nexus : " + p); souci.emit(p); _rate[_entree] = Time.get_ticks_msec()
	if dehors: revenir()
	_quitter.call_deferred()

func _quitter() -> void:
	_entree = ""; univers = null
	if _vue: _vue.queue_free(); _vue = null
	if _plan: _plan.queue_free(); _plan = null

## « mene_a » → ce que le cœur comprend. Vide : pas encore trouvé.
func _ou_aller() -> String:
	var m := mene_a.strip_edges()
	if m == "" or m.begins_with("scene:"): return m
	for u in univers_ouverts():
		if u.nom.to_lower() == m.to_lower() or m.begins_with("nexus-") and m.substr(6).begins_with(u.cle): return u.entree
	if m.begins_with("nexus-") and _demande != m: _demande = m; coeur().inviter(m)
	return ""

func _process(d: float) -> void:
	if Engine.is_editor_hint() or _coeur == null: return
	_accueillir()
	if dehors: _voyager(d); return
	var cam := get_viewport().get_camera_3d()
	if cam == null: return
	var loin := cam.global_position.distance_to(global_position); _essai -= d
	if _entree == "" and loin < 60.0 and _essai <= 0.0:
		_essai = 1.0; var e := _ou_aller()
		if e != "" and Time.get_ticks_msec() - _rate.get(e, -99999) > 10000: _joindre(e)
	if univers and univers.la:
		var q := global_transform.orthonormalized(); _plan.visible = true
		_viser(_cam, cam, _arrive * q.affine_inverse(), _arrive); univers.figures(_cam.global_transform); _vue.render_target_update_mode = SubViewport.UPDATE_ALWAYS if _plan.visible and loin < 60.0 and cam.is_position_in_frustum(global_position + Vector3.UP) or loin < 4.0 else SubViewport.UPDATE_DISABLED
		if _vue.size != Vector2i(get_viewport().get_visible_rect().size): _vue.size = get_viewport().get_visible_rect().size
		if joueur: _passe()
	elif mene_a == "" and joueur: _proposer()

## La caméra de l'autre côté, là où serait la nôtre. Ce qui est entre elle et la porte n'existe pas : on coupe au plus près de la porte.
func _viser(c: Camera3D, de: Camera3D, t: Transform3D, porte: Transform3D) -> void:
	c.global_transform = t * de.global_transform.orthonormalized(); c.fov = de.fov; c.keep_aspect = de.keep_aspect; c.projection = de.projection; c.size = de.size; c.far = 2000.0; var pres := 1e9
	for x in [Vector3(-taille.x / 2, 0, 0), Vector3(taille.x / 2, 0, 0), Vector3(-taille.x / 2, taille.y, 0), Vector3(taille.x / 2, taille.y, 0)]: pres = minf(pres, -(c.global_transform.affine_inverse() * (porte * x)).z)
	c.near = clampf(pres, 0.05, 500.0)

func _passe() -> void:
	var p := global_transform.orthonormalized().affine_inverse() * joueur.global_position; var a := _avant; _avant = p
	if a == Vector3.INF or (a.z > 0.0) == (p.z > 0.0): return
	var k := a.z / (a.z - p.z); var ou := a.lerp(p, k)
	if absf(ou.x) < taille.x / 2.0 and ou.y > -0.7 and ou.y < taille.y - 0.2: aller(1.0 if a.z > 0.0 else -1.0)

## Le joueur part. Son corps reste à la porte, sans rien recevoir du clavier ; le jeu continue. `par` : 1 s'il la prend de face, −1 par derrière.
func aller(par := 1.0) -> void:
	if univers == null or not univers.la or dehors: return
	dehors = true; var q := _arrive * global_transform.orthonormalized().affine_inverse(); var v: Vector3 = joueur.velocity if joueur is CharacterBody3D else Vector3.ZERO; var cam := get_viewport().get_camera_3d(); var l := q.basis * (cam.global_basis if cam else global_basis); _tourne = l.get_euler().y; _leve = 0.0; var p := q * joueur.global_position; p.y = _arrive.origin.y + maxf(p.y - _arrive.origin.y, 0.0)
	if (-Basis(Vector3.UP, _tourne).z).dot(-_arrive.basis.z * par) < 0.2: _tourne = univers.infos.tourne + (0.0 if par > 0.0 else PI)
	univers.visite.entrer(p - _arrive.basis.z * 0.05 * par, q.basis * v, _tourne); univers.dedans = true
	_rendre = [[joueur, joueur.process_mode, joueur.visible]]; joueur.process_mode = Node.PROCESS_MODE_DISABLED; joueur.visible = false
	# la caméra du jeu a souvent son propre code : il se tait aussi
	var n: Node = cam
	while n and n != get_tree().current_scene and not n.is_ancestor_of(joueur) and not n is Window:
		if n.get_script() != null: _rendre.append([n, n.process_mode, null]); n.process_mode = Node.PROCESS_MODE_DISABLED
		n = n.get_parent()
	_retour = SubViewport.new(); _retour.world_3d = get_viewport().find_world_3d(); _retour.size = _vue.size; add_child(_retour); _cam_retour = Camera3D.new(); _cam_retour.cull_mask = ~COUCHE; _retour.add_child(_cam_retour); _cam_retour.current = true; get_viewport().disable_3d = true
	_plan_retour = _plan_de(_retour.get_texture()); _plan_retour.material_override.set_shader_parameter("la", 1.0); var g := Node3D.new(); g.transform = _arrive; univers.add_child(g); g.add_child(_plan_retour); g.add_child(_cadre.duplicate())
	_toile = CanvasLayer.new(); _toile.layer = 127; add_child(_toile); var t := TextureRect.new(); t.texture = _vue.get_texture(); t.set_anchors_preset(Control.PRESET_FULL_RECT); t.expand_mode = TextureRect.EXPAND_IGNORE_SIZE; _toile.add_child(t); var x := NexusCalques.new(); x.univers = univers; x.set_anchors_preset(Control.PRESET_FULL_RECT); x.mouse_filter = Control.MOUSE_FILTER_IGNORE; _toile.add_child(x); _mot = Label.new(); _mot.set_anchors_preset(Control.PRESET_CENTER_BOTTOM); _mot.position.y -= 90.0; _mot.grow_horizontal = Control.GROW_DIRECTION_BOTH; _mot.add_theme_constant_override("outline_size", 6); _mot.add_theme_color_override("font_outline_color", Color.BLACK); _toile.add_child(_mot)
	_vue.render_target_update_mode = SubViewport.UPDATE_ALWAYS; _vue.audio_listener_enable_3d = true; _souris = Input.mouse_mode; Input.mouse_mode = Input.MOUSE_MODE_CAPTURED if not piloter else _souris; _pieds = Vector3.INF; parti.emit(univers.visite.nom())

## `par` : le côté de la porte où il ressort.
func revenir(par := 1.0) -> void:
	if not dehors: return
	dehors = false; _avant = Vector3.INF; get_viewport().disable_3d = false; Input.mouse_mode = _souris
	if univers and univers.visite: univers.visite.sortir(); univers.dedans = false
	if is_instance_valid(_plan_retour): _plan_retour.get_parent().queue_free()
	for x in [_retour, _toile]:
		if is_instance_valid(x): x.queue_free()
	if _vue: _vue.audio_listener_enable_3d = false
	var q := global_transform.orthonormalized()
	for x in _rendre:
		if not is_instance_valid(x[0]): continue
		x[0].process_mode = x[1]
		if x[2] != null: x[0].visible = x[2]
	if is_instance_valid(joueur):
		joueur.global_position = q * Vector3(0, 0.05, 0.6 * par)
		if joueur is CharacterBody3D: joueur.velocity = Vector3.ZERO
	_rendre.clear(); revenu.emit()

## Dans l'univers : première personne, au clavier ou à la manette. Le cœur calcule la marche ; ici, seulement les touches et l'œil.
func _voyager(_d: float) -> void:
	if univers == null or not univers.la: return
	var v: RefCounted = univers.visite; var a := Vector2.ZERO; var b := 0; var k := func(x: Key) -> float: return 1.0 if Input.is_physical_key_pressed(x) else 0.0
	if piloter: a = pilote; b = pilote_boutons
	elif _panneau == null:
		a = Vector2(maxf(k.call(KEY_W), k.call(KEY_UP)) - maxf(k.call(KEY_S), k.call(KEY_DOWN)), maxf(k.call(KEY_D), k.call(KEY_RIGHT)) - maxf(k.call(KEY_A), k.call(KEY_LEFT))); var m := Vector2(-Input.get_joy_axis(0, JOY_AXIS_LEFT_Y), Input.get_joy_axis(0, JOY_AXIS_LEFT_X)); if m.length() > 0.2: a = m
		var r := Vector2(Input.get_joy_axis(0, JOY_AXIS_RIGHT_X), Input.get_joy_axis(0, JOY_AXIS_RIGHT_Y)); if r.length() > 0.2: _tourne -= r.x * _d * 3.0; _leve = clampf(_leve - r.y * _d * 2.0, -1.5, 1.5)
		b = (1 if Input.is_physical_key_pressed(KEY_SPACE) or Input.is_joy_button_pressed(0, JOY_BUTTON_A) else 0) | (2 if Input.is_physical_key_pressed(KEY_SHIFT) else 0) | (4 if Input.is_mouse_button_pressed(MOUSE_BUTTON_LEFT) else 0) | (8 if Input.is_physical_key_pressed(KEY_E) else 0)
	var r: float = v.regard()
	if is_finite(r): _tourne = r
	v.marcher(clampf(a.x, -1, 1), clampf(a.y, -1, 1), b, _tourne); var p: Vector4 = v.pieds(); var ou := Vector3(p.x, p.y, p.z); _cam.global_transform = Transform3D(Basis.from_euler(Vector3(_leve, _tourne, 0)), ou + Vector3.UP * p.w); _cam.near = 0.05; _cam.fov = 75.0; _cam.keep_aspect = Camera3D.KEEP_HEIGHT; univers.figures(_cam.global_transform)
	var h := global_transform.orthonormalized() * _arrive.affine_inverse(); _viser(_cam_retour, _cam, h, global_transform.orthonormalized()); var c: String = v.cible(_cam.global_position, -_cam.global_basis.z, false); _mot.text = c + "  [E]" if c != "" else ""
	# repasser la porte, dans l'autre sens
	var l := _arrive.affine_inverse() * ou; var avant := _pieds; _pieds = l
	if avant != Vector3.INF and (avant.z < 0.0) != (l.z < 0.0) and absf(l.x) < taille.x / 2.0 and absf(l.y) < taille.y: revenir(1.0 if l.z >= 0.0 else -1.0); return
	var me: String = v.menu()
	if me != "": _menu(JSON.parse_string(me))

func _input(e: InputEvent) -> void:
	if Engine.is_editor_hint() or not dehors: return
	if e is InputEventMouseMotion and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED: _tourne -= e.relative.x * 0.0025; _leve = clampf(_leve - e.relative.y * 0.0025, -1.5, 1.5)
	elif e is InputEventKey and e.pressed and not e.echo and e.physical_keycode == KEY_ESCAPE:
		if _panneau: _fermer_panneau()
		else: revenir()
	elif (e is InputEventKey and e.pressed and not e.echo and e.physical_keycode == KEY_E or e is InputEventJoypadButton and e.pressed and e.button_index == JOY_BUTTON_X) and _panneau == null: univers.visite.cible(_cam.global_position, -_cam.global_basis.z, true); univers.visite.main(-_cam.global_basis.z, 0)
	elif e is InputEventMouseButton and e.pressed and _panneau == null and e.button_index <= 2: univers.visite.main(-_cam.global_basis.z, e.button_index)
	if _panneau == null: get_viewport().set_input_as_handled()

# --- choisir où aller, et les menus d'un univers --------------------------------------------------------------------------------------------
func _ouvrir_panneau(titre: String) -> VBoxContainer:
	_fermer_panneau(); var c := CanvasLayer.new(); c.layer = 128; add_child(c); var p := PanelContainer.new(); p.set_anchors_preset(Control.PRESET_CENTER); p.grow_horizontal = Control.GROW_DIRECTION_BOTH; p.grow_vertical = Control.GROW_DIRECTION_BOTH; c.add_child(p); var v := VBoxContainer.new(); v.custom_minimum_size.x = 380.0; p.add_child(v); var t := Label.new(); t.text = titre; v.add_child(t); _panneau = p; Input.mouse_mode = Input.MOUSE_MODE_VISIBLE; return v
func _fermer_panneau() -> void:
	if _panneau == null: return
	_panneau.get_parent().queue_free(); _panneau = null
	if dehors and not piloter: Input.mouse_mode = Input.MOUSE_MODE_CAPTURED

func _bouton(v: Control, mot: String, f: Callable) -> void: var b := Button.new(); b.text = mot; b.pressed.connect(f); v.add_child(b)

func _proposer() -> void:
	var p := global_transform.orthonormalized().affine_inverse() * joueur.global_position
	if Vector2(p.x, p.z).length() > 2.5 or ouvert != Qui.PERSONNE and not Input.is_physical_key_pressed(KEY_E): _fermer_panneau(); return
	if _panneau != null or not Input.is_physical_key_pressed(KEY_E): return
	var v := _ouvrir_panneau("Où mène cette porte ?")
	for u in univers_ouverts(): _bouton(v, u.nom, func() -> void: mene_a = u.nom; _fermer_panneau())
	var l := LineEdit.new(); l.placeholder_text = "Coller une invitation (nexus-…)"; l.text_submitted.connect(func(t: String) -> void: mene_a = t; _fermer_panneau()); v.add_child(l); _bouton(v, "Fermer", _fermer_panneau)

func _menu(m) -> void:
	if not m is Dictionary: return
	var v := _ouvrir_panneau(str(m.get("titre", "")))
	for x in m.get("lignes", []):
		if x is Dictionary and x.has("bouton"): _bouton(v, str(x.get("texte", x.bouton)), func() -> void: univers.visite.bouton(str(m.id), str(x.bouton)); _fermer_panneau())
		else: var l := Label.new(); l.text = str(x.get("texte", "")) if x is Dictionary else str(x); v.add_child(l)
	_bouton(v, "Fermer", _fermer_panneau)
