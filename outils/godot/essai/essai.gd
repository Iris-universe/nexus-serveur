extends Node
## Un essai qui se joue tout seul dans un vrai jeu, sans rien y écrire : lancer.sh l'ajoute par override.cfg. ESSAI = des ordres séparés par « ; » :
##   attends S · mene ADRESSE · pose x y z [degrés] · passe · marche AVANCE DROITE S [BOUTONS] · regarde DEGRÉS TANGAGE · camera x y z X Y Z (ou « camera non ») · joue ACTION S (le vrai joueur, par ses touches) · photo NOM · film oui|non · note · fin
var porte: NexusPorte; var _film := false; var _n := 0; var _t := 0.0; var _temps: PackedStringArray = []; var _cam: Camera3D; var _suit := false; var _ips := []
func _enter_tree() -> void:   # COCHE=NOEUD=GROUPE : comme la case de l'inspecteur
	var c := OS.get_environment("COCHE").split("=")
	if c.size() == 2: get_tree().node_added.connect(func(n: Node) -> void: if n.name == c[0]: n.add_to_group(c[1]))
func _signaux() -> void:
	if porte.visiteur_agit.is_connected(_agi): return
	porte.visiteur_agit.connect(_agi); porte.visiteur_entre.connect(func(c, n): print("[essai] signal entre ", n.left(6), " ", c.is_in_group("nexus_visiteur"))); porte.visiteur_sorti.connect(func(_c): print("[essai] signal sorti")); porte.visiteur_tombe.connect(func(_c): print("[essai] signal tombe")); porte.ouverte.connect(func(i): print("[essai] signal ouverte ", i))
func _agi(_c, o) -> void: print("[essai] signal agit ", o)
func _ready() -> void: process_mode = PROCESS_MODE_ALWAYS; process_priority = 1000; _jouer.call_deferred()
func _porte() -> void:
	while not is_instance_valid(porte) or not porte.is_inside_tree():
		await get_tree().process_frame
		if get_tree().current_scene: var l := get_tree().current_scene.find_children("*", "NexusPorte", true, false); porte = l[0] if not l.is_empty() else null
func _jouer() -> void:
	await _porte(); _signaux(); porte.piloter = true; var S := OS.get_environment("SORTIE"); DirAccess.make_dir_recursive_absolute(S + "/film")
	await _suivre(OS.get_environment("ESSAI"), S)
	while OS.get_environment("SUITE") != "":   # des ordres posés dans un fichier pendant que le jeu tourne (essai-godot.py)
		await _attends(0.1); var f := OS.get_environment("SUITE")
		if not FileAccess.file_exists(f): continue
		var t := FileAccess.get_file_as_string(f); DirAccess.remove_absolute(f)
		if "fin" in t.split(";"): break
		await _suivre(t, S); print("[essai] SUIVI")
	var w := FileAccess.open(S + "/film.txt", FileAccess.WRITE); w.store_string("\n".join(_temps) + "\n"); w.close(); print("[essai] FINI"); await _attends(0.3); get_tree().quit()
func _suivre(ordres: String, S: String) -> void:
	for o in ordres.split(";", false):
		var a := o.strip_edges().split(" ", false); var f := func(i: int, d := 0.0) -> float: return float(a[i]) if i < a.size() else d
		if a.is_empty(): continue
		await _porte(); porte.piloter = true; print("[essai] %.1f %s" % [Time.get_ticks_msec() / 1000.0, o.strip_edges()])
		match a[0]:
			"attends": await _attends(f.call(1))
			"mene": porte._quitter(); porte.mene_a = " ".join(a.slice(1)); var t := 0.0
			"montre":
				var t := Time.get_ticks_msec()
				while not (porte.univers and porte.univers.la) and Time.get_ticks_msec() - t < 40000: await get_tree().process_frame
				print("[essai] ", "la porte montre l'autre côté en %.1f s" % ((Time.get_ticks_msec() - t) / 1000.0) if porte.univers and porte.univers.la else "RATÉ : la porte reste vide")
			"pose": porte.joueur.global_position = Vector3(f.call(1), f.call(2), f.call(3)); porte.joueur.rotation.y = deg_to_rad(f.call(4)); porte._avant = Vector3.INF; porte.joueur.velocity = Vector3.ZERO
			"passe":
				var q := porte.global_transform.orthonormalized(); var t := 0.0
				while t < 1.6 and not porte.dehors: t += get_process_delta_time(); porte.joueur.global_position = q * Vector3(0, 0.05, (1.8 - t * 1.5) * f.call(1, 1.0)); await get_tree().process_frame
				print("[essai] ", "passé" if porte.dehors else "RATÉ : pas passé")
			"marche":
				porte.pilote = Vector2(f.call(1), f.call(2)); porte.pilote_boutons = int(f.call(4)); await _attends(f.call(3)); porte.pilote = Vector2.ZERO; porte.pilote_boutons = 0
			"joue":   # le joueur du jeu, par ses propres touches : joue ACTION[+ACTION] S
				for x in a[1].split("+"): Input.action_press(x)
				await _attends(f.call(2, 0.1))
				for x in a[1].split("+"): Input.action_release(x)
			"recharge": get_tree().reload_current_scene(); await get_tree().process_frame
			"regarde": porte._tourne = deg_to_rad(f.call(1)); porte._leve = deg_to_rad(f.call(2))
			"va":   # dans l'autre univers, jusqu'à x z, en regardant où l'on va ; s'arrête aussi si l'on est revenu
				var t := 0.0
				while porte.dehors and t < f.call(3, 8.0):
					var k: Vector4 = porte.univers.visite.pieds(); var d := Vector2(f.call(1) - k.x, f.call(2) - k.z); var dt := get_process_delta_time(); t += dt
					if d.length() < 0.35: break
					var e := angle_difference(porte._tourne, atan2(-d.x, -d.y)); porte._tourne += e * minf(1.0, dt * 6.0); porte.pilote = Vector2(1.0 if absf(e) < 0.7 else 0.0, 0.0); await get_tree().process_frame
				porte.pilote = Vector2.ZERO
			"tourne":
				var t := 0.0; var de := porte._tourne
				while t < f.call(2): t += get_process_delta_time(); porte._tourne = de + deg_to_rad(f.call(1)) * minf(1.0, t / f.call(2)); await get_tree().process_frame
			"camera":
				if a[1] == "non":
					if _cam: _cam.queue_free(); _cam = null
				else:
					if _cam == null: _cam = Camera3D.new(); _cam.process_mode = PROCESS_MODE_ALWAYS; get_tree().current_scene.add_child(_cam)
					_cam.global_position = Vector3(f.call(1), f.call(2), f.call(3)); _cam.look_at(Vector3(f.call(4), f.call(5), f.call(6))); _cam.current = true
			"photo": await RenderingServer.frame_post_draw; get_viewport().get_texture().get_image().save_png(S + "/" + a[1] + ".png")
			"film": _film = a[1] == "oui"
			"note":
				var v = porte.univers.visite if porte.univers else null; if porte.univers and porte.univers.visite: var h: PackedFloat32Array = porte.univers.visite.horloges(); print("[essai] %d horloges %s" % [h.size(), h.slice(0, 40)])
				print("[essai] dehors=%s pieds=%s mesures=%s visiteurs=%d choses=%s ips=%.0f" % [porte.dehors, v.pieds() if v else null, v.mesures() if v else null, porte.visiteurs.size(), porte._partage.combien() if porte._partage else 0, Engine.get_frames_per_second()])
			"voir":   # une valeur du dessin, à la place de la couleur : voir lum
				for x in porte.univers._shaders.values(): var c: String = x.code; var i := c.rfind("}"); x.code = c.substr(0, i) + "ALBEDO = vec3(" + " ".join(a.slice(1)) + ");\n}\n"
			"env": porte.univers._env.environment.set(a[1], str_to_var(a[2]))
			"vue": porte._vue.set(a[1], str_to_var(a[2]))
			"rentre": if porte.dehors: porte.revenir()
			"revient": print("[essai] ", "revenu" if not porte.dehors else "RATÉ : encore dehors")
			"fin": return
func _attends(s: float) -> void:
	var t := Time.get_ticks_msec() + s * 1000.0
	while Time.get_ticks_msec() < t: await get_tree().process_frame
func _process(d: float) -> void:
	_t += d
	if not _film or _t < 1.0 / 30.0: return
	_t = fmod(_t, 1.0 / 30.0); var i := get_viewport().get_texture().get_image(); var S := OS.get_environment("SORTIE"); var n := "%s/film/%05d.jpg" % [S, _n]; _n += 1; WorkerThreadPool.add_task(func() -> void: i.save_jpg(n, 0.9)); _temps.append("%.4f %s" % [Time.get_unix_time_from_system(), n.get_file()])
