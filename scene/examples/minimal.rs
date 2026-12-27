//! Le plus petit univers en Rust : une place, un phare qu'on allume. `cargo run --example minimal`, et il est dans la tablette des autres.
use nexus_scene::{forme::{Forme, Matiere}, hote, monde::voyageur, pas::{Boite, Corps}, serveur::{Envoi, Porte, Scene, Univers}};
use serde_json::{json, Value};

struct Phare { allume: bool, odo: f64, depuis: f64 }
impl Phare {
    /// L'horloge 1 : sa position, l'heure où elle l'avait, son allure. Le jeu du visiteur calcule le reste à chaque image.
    fn horloge(&self) -> Value { json!({"t": "e", "h": [[1, self.odo, self.depuis, self.vitesse(1)]]}) }
}
impl Univers for Phare {
    /// Ce qui ne change pas : des formes, où elles sont, où l'on marche, où est la porte.
    fn scene(&self) -> Scene {
        let mat = || vec![Matiere::new("pierre", 0.0, 0.9)];
        let sol = Forme::new(mat(), |d, _| { d.teinte(0x8f9a86).boite([-15.0, -0.5, -15.0], [15.0, 0.0, 15.0], 0.0).teinte(0xe9e2d0).cylindre([0.0, 0.0, 9.0], 1, 1.5, 6.0, 20); });
        let tete = Forme::new(mat(), |d, _| { d.teinte(0xc8452f).boite([-1.2, 0.0, -0.4], [1.2, 0.8, 0.4], 0.05); });
        let mur = |a, b| Boite { a, b, h: 0, dir: [0.0; 3] };
        Scene {
            nom: "Le phare".into(),
            formes: [("sol".to_string(), sol), ("tete".into(), tete), ("voyageur".into(), voyageur())].into(),
            boites: vec![mur([-15.0, -0.5, -15.0], [15.0, 0.0, 15.0]), mur([-1.3, 0.0, 7.7], [1.3, 6.0, 10.3])],
            portes: vec![Porte { id: "place", p: [0.0, 0.0, -8.0], yaw: 0.0 }], depart: [0.0, 0.05, -6.0], voyageur: "voyageur",
            commandes: json!([{"id": "agir", "nom": "Utiliser"}]),
            decor: json!({
                "instances": [{"f": "sol", "p": [0, 0, 0]}, {"f": "tete", "p": [0, 6, 9], "m": {"h": 1, "genre": "tourne", "axe": [0, 1, 0], "k": 1.0}}],
                "lumieres": [{"genre": "soleil", "dir": [-0.4, -0.8, 0.4], "couleur": [1, 0.95, 0.85], "force": 3}],
                "cibles": [{"id": "phare", "p": [0, 1.4, 7.6], "r": 0.8, "texte": "Le phare"}]}),
            ..Default::default()
        }
    }
    fn tour(&mut self, _: f64, _: &mut Envoi) {}
    /// Quelqu'un touche quelque chose. Tout vient de lui : on vérifie.
    fn geste(&mut self, _: u16, corps: &Corps, heure: f64, geste: &Value, e: &mut Envoi) {
        if geste["cible"] != "phare" || corps.p[0].hypot(corps.p[2] - 9.0) > 5.0 { return; }
        self.odo += self.vitesse(1) * (heure - self.depuis); self.depuis = heure; self.allume ^= true; e.tous.push(self.horloge());
    }
    fn etat(&self, _: f64) -> Vec<Value> { vec![self.horloge()] }
    fn vitesse(&self, _: u16) -> f64 { if self.allume { 1.0 } else { 0.0 } }
}

#[tokio::main]
async fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect();
    hote::heberger(Box::new(Phare { allume: true, odo: 0.0, depuis: 0.0 }), "phare", &a, None).await
}
