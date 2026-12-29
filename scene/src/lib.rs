//! nexus-scene : ce qu'il faut pour qu'un programme à nous devienne un univers du nexus. Le format est décrit dans docs/SCENE.md.
//!
//! - [`forme`] : fabriquer des formes (GLB, plusieurs niveaux de détail, squelette, matières) ;
//! - [`pas`]   : le déplacement du voyageur, le même calcul au serveur et chez le joueur ;
//! - [`bagage`] : ce que l'univers quitté dit d'un voyageur, et ce qu'on lui rend ;
//! - [`serveur`] : HTTP + WebSocket sur un seul port, et le courrier signé du multivers.
//!
//! Un univers donne un [`serveur::Univers`] : sa scène (des données), et ce qui se passe à chaque tour.
pub mod bagage;
/// Des murs, des sols et des plafonds qui bougent et s'éclairent salle par salle.
pub mod batiment;
pub mod forme;
/// Héberger chez soi : la liaison, l'annonce, les invitations.
pub mod hote;
/// Un monde 3D fait ailleurs (glTF) devient un univers.
#[cfg(feature = "monde")] pub mod monde;
/// Un univers en dossier : son monde, ses formes, ses sons, et un programme dans n'importe quel langage.
#[cfg(feature = "monde")] pub mod programme;
/// Dire ce qui est bon et ce qui manque dans un univers.
#[cfg(feature = "monde")] pub mod verifier;
pub mod pas;
pub mod peint;
/// Pentes, étages, eau, portes qui bougent : un monde de plans.
pub mod arbre;
/// Ce qui bouge librement, dit par un moteur de jeu.
pub mod choses;
/// Une forme prise telle quelle dans un moteur de jeu.
pub mod brut;
pub mod serveur;
/// À plusieurs autour de Tic : chacun son tour.
pub mod suivi;
/// L'univers entier est un nid de Tic : son corps, ses voisins, ce qu'il sent.
pub mod tic;
/// Un monde de blocs, par morceaux qui arrivent et changent en cours de visite.
pub mod morceaux;
/// Lire une scène reçue.
pub mod lecture;
/// Visiter un univers : le client, sans moteur.
pub mod visite;
