@tool
extends EditorPlugin
const Exporter = preload("exporter.gd")

func _enter_tree() -> void: add_tool_menu_item("Exporter vers le nexus", _exporter)
func _exit_tree() -> void: remove_tool_menu_item("Exporter vers le nexus")
func _exporter() -> void:
	var s := EditorInterface.get_edited_scene_root(); var d := ProjectSettings.globalize_path("res://").path_join("nexus")
	if s == null: return
	var e: Error = Exporter.exporter(s, d); OS.shell_open(d) if e == OK else push_error("Exporter vers le nexus : " + error_string(e))
