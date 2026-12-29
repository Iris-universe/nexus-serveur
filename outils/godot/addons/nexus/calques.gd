class_name NexusCalques extends Control
## Ce qu'un univers pose sur l'écran : une jauge, ce qu'on tient, un voile.
var univers: NexusUnivers
func _process(_d: float) -> void: queue_redraw()
func _draw() -> void:
	if not is_instance_valid(univers) or not univers.la: return
	var l: PackedFloat32Array = univers.visite.calques(); var h := size.y
	for i in range(0, l.size(), 13):
		var r := Rect2(size.x / 2 + l[i + 1] * h, l[i + 2] * h, (l[i + 3] - l[i + 1]) * h, (l[i + 4] - l[i + 2]) * h); var c := Color(l[i + 9], l[i + 10], l[i + 11], l[i + 12]); var t := univers._texture(int(l[i]))
		if t: var w := t.get_size(); draw_texture_rect_region(t, r, Rect2(l[i + 5] * w.x, l[i + 6] * w.y, (l[i + 7] - l[i + 5]) * w.x, (l[i + 8] - l[i + 6]) * w.y), c)
		else: draw_rect(r, c)
