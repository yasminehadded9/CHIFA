# Feuille de route CHIFAA

| Étape | Contenu | Modules |
|---|---|---|
| **1** ✅ | Fondations : design system, Splash, Onboarding, Accueil, schéma SQLite (21 tables) | — |
| **2** ✅ | Inscription : vérification d'âge, 3 consentements séparés, téléphone + code SMS simulé, pseudonyme UUID, téléphone chiffré + empreinte SHA-256, connexion | M1 |
| **3** ✅ | Tableau de bord + Profil (tranche d'âge, gouvernorat, langue) + interface FR/AR | M2 |
| **4** ✅ | Espace santé : parcours, bilans (cases à cocher + historique + graphique simple), fertilité | M3 |
| **5** ✅ | Bibliothèque de fiches validées : filtres, recherche, fiche détaillée, lecture hors ligne | M4 |
| **6** ✅ | Annuaire de services : recherche gouvernorat/type, fiche, appel direct (intent `ACTION_DIAL`) | M6 |
| **7** ✅ | Compagnon conversationnel : recherche dans les fiches, limites médicales, détection de détresse, avis 1–5 | M5 |
| **8** ✅ | Mes données : consentements (retrait), export JSON/CSV, demande de suppression | M7 |
| **M8/M9** ✅ | Bonus avancés : jeu éducatif (quiz avant/après, progression, explications) + enquête | M8, M9 |
| **9a** ✅ | Back-office partie 1 : comptes et rôles (initialisation, PBKDF2, double authentification simulée, blocage, session 15 min), validation des fiches (brouillon → approuvée → retirée, versions) | B1, B2 |
| **9b** ✅ | Back-office partie 2 : file de sécurité (tri par gravité, attribution, statuts, action menée, délai calculé), gestion de l'annuaire (ajout, modification, vérification, alerte 12 mois) | B3, B4 |
| **B5–B7** ✅ | Bonus back-office : demandes des utilisatrices (accès, correction, suppression exécutée en cascade), journal d'accès consultable, tableau de bord agrégé (seuil de 5 personnes) | B5, B6, B7 |
| **10a** ✅ | Jeu de données fictif reproductible : 200 utilisatrices, 50 fiches, 30 services, ~700 messages (graine fixe, chargement automatique au démarrage) | Section 7 |
| **A1** ✅ | Améliorations : barre du bas, « Besoin d'aide ? » partout, carte « Aujourd'hui » et rendez-vous, bilans avec humeur et intensité, bien-être (respiration, relaxation, journal chiffré), résumé PDF médecin ; base v5 | — |
| **10b** ✅ | Finitions : bcrypt (conversion automatique), tests d'interface sur les 3 parcours + règles de consentement, tests des droits, taille du texte réglable, rôles complémentaires (évaluation des réponses, modules du jeu, registre des consentements, identités) ; base v6 ; dictionnaire des données, documentation de la couche de données, cahier de recette, dossier de conception (cas d'utilisation, MCD, MLD) | Sections 2, 6 |
| **11** ✅ | Serveur : API REST (Node.js/Express, HTTPS, jetons JWT 15 min + renouvellement, droits et consentement vérifiés à chaque requête, journal d'accès automatique, compagnon et liste de détresse côté serveur, masquage B7) et base centrale PostgreSQL (25 tables, déclencheurs) ; jeu de données fictif chargé par le serveur ; appli reliée à l'API (SQLite v7 = copie hors ligne, synchronisation au retour du réseau) ; 54 tests de l'API, documentation OpenAPI ; lancement par `docker compose up` | Sections 5, 6 |
| **12** ✅ | Rôles séparés (chaque contenu à son propriétaire ; administrateur limité aux comptes, au jeu de données et à la supervision B7), profil de l'équipe en libre-service (mot de passe), notifications de l'équipe et rappels calculés, accueil du back-office adapté à chaque rôle, pastilles « nouveau » côté utilisatrice (Bibliothèque, Annuaire, Mes données) ; 59 tests de l'API, 97 tests de l'appli | Section 2 |
| Option | Verrouillage par code ou biométrie, version iOS, envoi réel des SMS (non réalisés) | Section 6 |

Chaque étape livre un ZIP complet du projet, testé avant la suivante.
