#version 150
// Le vrai terrain lointain (client/Volumes). Même profondeur que le panorama : toujours derrière les vrais blocs, jamais coupé au fond.
in vec4 Place;  // position, face et image de dessus
in vec4 Tuile;  // coin de l'image dans la planche, place dedans
in vec4 Color;  // teinte, ombre
in vec4 Jour;   // ciel, blocs, taille de l'image, drapeaux
uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
uniform float Unite;
uniform float Recul;
out vec3 ou;
out vec3 bloc;
out vec2 dedans;
out vec3 couleur;
flat out vec3 teinte;
flat out int dessus;
flat out vec4 image;
flat out float face;
invariant gl_Position;
void main() {
    bloc = Place.xyz * Unite; ou = bloc + ChunkOffset; int w = int(Place.w + 0.5); face = float(w & 7); dessus = w >> 3; teinte = Color.rgb; dedans = Tuile.zw / 32.0; image = vec4(Tuile.xy, exp2(Jour.z), Jour.w);
    // La planche de lumière du jeu : les blocs en largeur, le ciel en hauteur.
    couleur = Color.a * texture(Sampler2, clamp(Jour.yx / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0))).rgb;
    gl_Position = ProjMat * ModelViewMat * vec4(ou, 1.0);
    gl_Position.z = gl_Position.w - 0.05 * Recul; // une grosse finesse un rien derrière la fine : là où elles sont ensemble, elles ne se disputent pas la même place
}
