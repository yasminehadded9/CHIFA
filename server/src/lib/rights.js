'use strict';
/**
 * Droits de chaque rôle de l'équipe (section 2), contrôlés CÔTÉ SERVEUR à chaque requête.
 * Même matrice que StaffRoles.java dans l'application.
 *
 * « Chaque rôle ne voit que les données dont il a besoin » : chaque contenu a son propriétaire.
 * L'administrateur (ajout du projet, catalogue : staff.role) gère seulement les comptes (B1),
 * le jeu de données et la supervision par indicateurs agrégés (B7) ; il n'accède à aucun
 * contenu, aucune alerte, aucune demande, ni au journal d'accès ni aux identités.
 */
const ADMIN = 'Admin';
const DATA_STEWARD = 'Data steward';
const CLINICAL_REVIEWER = 'Clinical reviewer';
const SAFETY_REVIEWER = 'Safety reviewer';
const CONTENT_TEAM = 'Content team';

const RIGHTS = Object.freeze({
  manageAccounts: [ADMIN],                                   // B1 (+ jeu de données)
  seeContent: [CLINICAL_REVIEWER, CONTENT_TEAM],             // B2 (lecture)
  editContent: [CONTENT_TEAM],                               // B2 (brouillons)
  reviewContent: [CLINICAL_REVIEWER],                        // B2 (validation)
  reviewAnswers: [CLINICAL_REVIEWER],                        // évaluation des réponses
  handleSafety: [SAFETY_REVIEWER],                           // B3
  manageDirectory: [CONTENT_TEAM],                           // B4
  manageGame: [CONTENT_TEAM],                                // modules du jeu
  handleRequests: [DATA_STEWARD],                            // B5
  seeAccessLog: [DATA_STEWARD],                              // B6
  seeStats: [ADMIN, DATA_STEWARD],                           // B7 (supervision : agrégats seulement)
  seeConsents: [DATA_STEWARD],                               // registre des consentements
  seeIdentities: [DATA_STEWARD],                             // accès motivé et journalisé
});

function can(role, right) {
  const roles = RIGHTS[right];
  if (!roles) throw new Error(`Droit inconnu : ${right}`);
  return roles.includes(role);
}

function prefix(role) {
  return { [DATA_STEWARD]: 'DS', [CLINICAL_REVIEWER]: 'CR', [SAFETY_REVIEWER]: 'SR', [CONTENT_TEAM]: 'CT' }[role] || 'AD';
}

module.exports = { RIGHTS, can, prefix, ADMIN, DATA_STEWARD, CLINICAL_REVIEWER, SAFETY_REVIEWER, CONTENT_TEAM };
