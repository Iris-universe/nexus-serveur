@tool
extends EditorPlugin
const Exporter = preload("exporter.gd")

var _cases: EditorInspectorPlugin
func _enter_tree() -> void: add_tool_menu_item("Exporter vers le nexus (décor figé)", _exporter); _cases = Cases.new(); add_inspector_plugin(_cases)
func _exit_tree() -> void: remove_tool_menu_item("Exporter vers le nexus (décor figé)"); remove_inspector_plugin(_cases)
func _exporter() -> void:
	var s := EditorInterface.get_edited_scene_root(); var d := ProjectSettings.globalize_path("res://").path_join("nexus")
	if s == null: return
	var e: Error = Exporter.exporter(s, d); OS.shell_open(d) if e == OK else push_error("Exporter vers le nexus : " + error_string(e))

## Quatre cases dans l'inspecteur de chaque objet 3D, seulement si la scène a une NexusPorte. Ce sont des groupes : on peut aussi les poser à la main, ou par code.
class Cases extends EditorInspectorPlugin:
	const L := [["nexus", "Partagé (si la porte dit « seulement cochés »)"], ["nexus_prive", "Jamais montré"], ["nexus_bouge", "Il bouge (si le nexus ne l'a pas deviné)"], ["nexus_cible", "On peut s'en servir (visiteur_agit)"]]
	func _can_handle(o: Object) -> bool:
		var s := EditorInterface.get_edited_scene_root(); return o is Node3D and not o is NexusPorte and s != null and not s.find_children("*", "NexusPorte", true, false).is_empty()
	func _parse_begin(o: Object) -> void:
		var v := VBoxContainer.new()
		for x in L:
			var c := CheckBox.new(); c.text = "Nexus : " + x[1]; c.button_pressed = o.is_in_group(x[0]); c.toggled.connect(func(oui: bool) -> void: o.add_to_group(x[0], true) if oui else o.remove_from_group(x[0]); EditorInterface.mark_scene_as_unsaved()); v.add_child(c)
		add_custom_control(v)
