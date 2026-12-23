// Ce qui vient du Néant : un reflet qui monte le long de la matière, partout où elle va.
vec3 rendu(vec3 couleur, vec3 ou, vec3 regard, float loin, float temps) {
    float onde = sin(ou.y * 26.0 + ou.x * 7.0 - temps * 3.2);
    float eclat = pow(0.5 + 0.5 * onde, 6.0);
    vec3 teinte = 0.5 + 0.5 * cos(temps * 0.7 + ou.y * 5.0 + vec3(0.0, 2.1, 4.2));
    return couleur * 0.85 + mix(vec3(0.55, 0.30, 1.0), teinte, 0.45) * eclat * 0.75;
}
