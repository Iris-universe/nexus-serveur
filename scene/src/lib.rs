//! nexus-scene : ce qu'il faut pour qu'un programme à nous devienne un univers du nexus. Le format est décrit dans docs/SCENE.md.
//!
//! - [`forme`] : fabriquer des formes (GLB, plusieurs niveaux de détail, squelette, matières) ;
//! - [`pas`]   : le déplacement du voyageur, le même calcul au serveur et chez le joueur ;
//! - [`bagage`] : ce que l'univers quitté dit d'un voyageur, et ce qu'on lui rend ;
//! - [`serveur`] : HTTP + WebSocket sur un seul port, et le courrier signé du multivers.
//!
//! Un univers donne un [`serveur::Univers`] : sa scène (des données), et ce qui se passe à chaque tour.
pub mod bagage;
pub mod forme;
pub mod pas;
pub mod serveur;
