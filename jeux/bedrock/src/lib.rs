//! Une porte du nexus dans Minecraft Bedrock. Le jeu n'est jamais lu ni modifié ici : la place du joueur vient d'IrisClient (un proxy sur la même machine), l'univers de nexus-pont.
//! `regard` : où regarde le joueur à cet instant ; `etat` : la porte, la visite, le passage ; `dessin` : Direct3D 11.
pub mod etat;
pub mod camera;
pub mod regard;
#[cfg(windows)]
pub mod dessin;
#[cfg(windows)]
pub mod capture;
#[cfg(windows)]
pub mod fenetre;

/// Millisecondes depuis 1970 : la même horloge que le proxy.
pub fn maintenant() -> f64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0.0, |d| d.as_secs_f64() * 1000.0)
}
