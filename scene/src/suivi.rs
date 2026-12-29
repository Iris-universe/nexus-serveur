//! Plusieurs personnes autour de Tic : de laquelle lui dit-on où elle est (`suit`) ? Une seule à la fois, et chacune son tour. Ce qu'il en fait vient de lui.
//! La même règle est dans le mod Minecraft (`Suivi.java`), avec le même essai. Comparée à onze autres : docs/ARCHITECTURE.md.
use std::collections::HashMap;

/// On la voit en deçà ; on la garde un peu plus loin, pour ne pas la perdre et la retrouver sans cesse (m). Le tour de chacune, si une autre attend (s).
pub const VOIT: f64 = 24.0; pub const GARDE: f64 = 28.0; pub const TOUR: f64 = 45.0;

#[derive(Default)] pub struct Suivi { lui: Option<u16>, depuis: f64, /** La fin de leur dernier tour. */ vus: HashMap<u16, f64> }
impl Suivi {
    /// `gens` : tous ceux de ce lieu, et à quelle distance de lui.
    pub fn choisir(&mut self, t: f64, gens: &[(u16, f64)]) -> Option<u16> {
        self.vus.retain(|i, _| gens.iter().any(|g| g.0 == *i));
        if let Some(q) = self.lui {
            let la = gens.iter().any(|g| g.0 == q && g.1 < GARDE); if la && (t - self.depuis < TOUR || !gens.iter().any(|g| g.0 != q && g.1 < VOIT)) { return self.lui; }
            if gens.iter().any(|g| g.0 == q) { self.vus.insert(q, t); } }
        // celle qui attend depuis le plus longtemps ; jamais vues : la plus proche
        let quand = |i: u16| self.vus.get(&i).copied().unwrap_or(f64::NEG_INFINITY); let n = gens.iter().filter(|g| g.1 < VOIT).min_by(|a, b| quand(a.0).total_cmp(&quand(b.0)).then(a.1.total_cmp(&b.1))).map(|g| g.0);
        self.lui = n; self.depuis = t; n
    }
}

#[cfg(test)]
mod essais {
    use super::*;
    #[test] fn chacune_son_tour() {
        let mut s = Suivi::default(); assert_eq!(s.choisir(0.0, &[]), None); assert_eq!(s.choisir(0.0, &[(1, 30.0)]), None, "trop loin");
        assert_eq!(s.choisir(1.0, &[(1, 9.0), (2, 5.0), (3, 7.0)]), Some(2), "d'abord la plus proche"); assert_eq!(s.choisir(20.0, &[(1, 1.0), (2, 20.0), (3, 7.0)]), Some(2), "une autre passe devant : il ne change pas d'avis");
        assert_eq!(s.choisir(46.0, &[(1, 9.0), (2, 1.0), (3, 7.0)]), Some(3)); assert_eq!(s.choisir(91.0, &[(1, 9.0), (2, 1.0), (3, 1.0)]), Some(1), "chacune son tour, même loin"); assert_eq!(s.choisir(136.0, &[(1, 1.0), (2, 9.0), (3, 1.0)]), Some(2), "puis on recommence");
        assert_eq!(s.choisir(140.0, &[(1, 5.0), (3, 6.0)]), Some(3), "elle est partie : au suivant, tout de suite"); assert_eq!(s.choisir(150.0, &[(1, 5.0), (3, 27.0)]), Some(3), "un peu loin, on ne la perd pas"); assert_eq!(s.choisir(151.0, &[(1, 5.0), (3, 29.0)]), Some(1), "trop loin, si");
    }
    #[test] fn seule_elle_reste_la_sienne() {
        let mut s = Suivi::default(); for t in 0..500 { assert_eq!(s.choisir(t as f64, &[(7, 3.0)]), Some(7)); } assert_eq!(s.choisir(500.0, &[(7, 3.0), (8, 20.0)]), Some(8), "quelqu'un arrive enfin : à elle"); assert_eq!(s.choisir(501.0, &[(7, 3.0)]), Some(7));
    }
}
