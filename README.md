# CHIFAA : application mobile Android + serveur API + base PostgreSQL

Compagnon pour les femmes touchées par le cancer du sein. Projet étudiant : toutes les données sont fictives.

## Architecture

```
 Téléphone Android (Java)                     PC (Docker)
 ┌─────────────────────────────┐   HTTPS    ┌──────────────────────────┐      ┌──────────────────┐
 │ Écrans M1–M9 et B1–B7       │  (TLS 1.2+ │ API REST  Node.js/Express │ SQL  │ PostgreSQL 16    │
 │ DAO -> ApiClient (jetons)   │ ─────────► │ droits + consentement     │ ───► │ base centrale    │
 │ SQLite : copie HORS LIGNE   │  certificat│ vérifiés à CHAQUE requête │      │ 28 tables        │
 │ (fiches, annuaire, modules) │  épinglé   │ journal d'accès automatique│      │ (21 + 4 ext.)    │
 └─────────────────────────────┘            └──────────────────────────┘      └──────────────────┘
```

- PostgreSQL est la base de données du projet : comptes, identités chiffrées, consentements, Espace santé, conversations, alertes, demandes, journal d'accès, équipe. Schéma : `server/db/schema.sql`.
- L'API (`server/`) est le seul point d'accès à ces données. Elle contrôle côté serveur, pour chaque requête : le jeton (durée limitée), le rôle relu en base, le consentement santé ou enquête, les règles métier. Documentation : `server/openapi.yaml` (OpenAPI 3, aussi visible sur `https://localhost:8443/docs`).
- SQLite reste sur le téléphone, mais seulement comme copie hors ligne des contenus publics : fiches validées, annuaire, modules du jeu. Aucune donnée personnelle n'y est gardée. La copie est mise à jour au démarrage et au retour du réseau (`CatalogSync`).

## Ouvrir et lancer le projet

### 1. Démarrer le serveur et la base (une commande)

Prérequis : Docker Desktop (Windows) démarré.

```bash
cd C:\Users\ADMIN\AndroidStudioProjects\CHIFAA
docker compose up --build
```

Au premier lancement (1 à 2 minutes) :
1. le service `init` crée les secrets dans un volume Docker (mot de passe de la base, clés de chiffrement, clé des jetons, certificat HTTPS). Aucun secret n'est dans le dépôt. Il copie le certificat public dans `app/src/main/assets/chifaa_api_cert.pem` ;
2. PostgreSQL démarre ;
3. l'API crée le schéma et charge le jeu de données fictif (une seule fois), puis affiche `API prête sur https://localhost:8443`.

Vérification : ouvrir `https://localhost:8443/docs` dans le navigateur (accepter l'avertissement : le certificat est auto-signé).

Arrêter : `Ctrl+C` ou `docker compose down`. Les données restent dans le volume. Tout effacer et repartir de zéro : `docker compose down -v`.

Sans Docker (PostgreSQL 16 et Node.js 22 installés sur Windows) : créer l'utilisateur et la base `chifaa`, copier `server/.env.example` en `server/.env` et le remplir, puis dans `server/` : `npm install`, `npm run init-secrets`, `npm start`.

### 2. Lancer l'application

1. Android Studio -> File > Open -> dossier `CHIFAA`, puis Sync Project with Gradle Files.
2. Le serveur doit avoir tourné une fois avant la compilation : l'application n'accepte que ce certificat (épinglage). Sans lui, elle affiche « Certificat du serveur absent ».
3. Démarrer l'émulateur, puis Run  app. L'émulateur joint le serveur à l'adresse `https://10.0.2.2:8443`.

Téléphone réel (câble USB) : `adb reverse tcp:8443 tcp:8443`, puis compiler avec l'adresse `localhost` : ajouter `chifaa.apiUrl=https://localhost:8443/api/v1` dans `gradle.properties` (ou `-Pchifaa.apiUrl=…`).

Configuration : AGP 9.2.1 · Gradle 9.4.1 · compileSdk 36 · minSdk 26 · Java 11 · JDK 17 (fourni avec Android Studio).

### Comptes de démonstration

- Utilisatrice : « J'ai déjà un compte », numéro 39990001 (français), 39990005 (darija) ou 39990006 (arabe). Le code s'affiche dans le « SMS simulé » : c'est le serveur qui le génère et le vérifie (5 minutes, 3 essais).
- Équipe : écran d'accueil -> « Accès équipe CHIFAA ». Au tout premier lancement, l'écran Initialisation fait créer le compte administrateur avec un mot de passe choisi. L'administrateur crée ensuite un compte par rôle (tuile Comptes de l'équipe) avec un mot de passe provisoire ; chaque membre le remplace ensuite lui-même dans Mon profil (icône en haut de l'accueil). Le code de double authentification s'affiche aussi à l'écran (simulé).

### Voir la base PostgreSQL (pgAdmin, DBeaver)

Hôte `localhost`, port 5433, base `chifaa`, utilisateur `chifaa`. Le mot de passe a été tiré au hasard au premier lancement :

```bash
docker compose exec api cat /run/chifaa-secrets/db_password
```

## Lancer les tests

| Tests | Où | Comment | Prérequis |
|---|---|---|---|
| Tests unitaires de l'API (62) : règles de consentement, droits des 5 rôles sur les 13 droits, notifications, accueil par rôle, mot de passe en libre-service, jetons et sessions, OTP, B1–B7, masquage < 5, journal d'accès, HTTPS, OpenAPI | `server/test` | `docker compose --profile test run --rm test` | Docker (base de test séparée, la base de démonstration n'est pas touchée) |
| Tests unitaires de l’appli (98) : validations, compagnon et liste de détresse, droits (même matrice que le serveur), pastilles « nouveau », jeu, jeu de données, lecture des réponses JSON de l'API | `app/src/test` | Clic droit sur le dossier `test` -> Run 'Tests in …' | Aucun |
| Tests d'interface (Espresso) contre le vrai serveur : parcours 1 inscription, parcours 2 bilan, parcours 3 conversation avec détresse, règles de consentement | `app/src/androidTest` | Émulateur démarré, clic droit sur `androidTest` -> Run 'Tests in …' | Serveur lancé (`docker compose up`) |

En ligne de commande : `gradlew test` puis `gradlew connectedAndroidTest`.
Le déroulé manuel des mêmes parcours, pour la soutenance, est dans `docs/CAHIER_DE_RECETTE.md`.

## Sécurité (cahier des charges, section 6)

| Exigence | Réalisation |
|---|---|
| HTTPS | API en HTTPS uniquement (TLS 1.2 minimum, HSTS). L'appli refuse le HTTP (`network_security_config`) et n'accepte que le certificat du serveur (épinglage) |
| Mots de passe | bcrypt (coût 10), côté serveur ; 5 échecs -> compte bloqué 5 min |
| Jetons à durée limitée | jeton d'accès JWT de 15 min + jeton de renouvellement (rotation à chaque usage, seule son empreinte SHA-256 est en base). Équipe : session fermée après 15 min d'inactivité. Utilisatrice : 30 jours |
| Contrôle des droits côté serveur | chaque route déclare son droit ; le rôle et l'état actif sont relus en base à chaque requête (matrice `server/src/lib/rights.js`) |
| Consentement | aucune lecture ni écriture de santé sans consentement « Donné » (HTTP 403), idem pour l'enquête ; vérifié par l'API, pas par l'écran |
| Données personnelles | téléphone et prénom chiffrés (AES-256-GCM) dans `identities`, jamais dans le profil ; recherche par empreinte HMAC-SHA256 ; texte du journal chiffré |
| Journal d'accès | écrit automatiquement par le serveur ; ajout seul (déclencheurs PostgreSQL : UPDATE, DELETE et TRUNCATE refusés) |
| Équipe | jamais supprimée (déclencheur) : désactivée |
| Suppression d'un compte | en cascade, sauf consentements, demandes et alertes gardés sans lien (preuves) |
| B7 | aucun chiffre pour un groupe de moins de 5 personnes : masqué par le serveur |
| Hors ligne | fiches et annuaire lisibles sans réseau (copie SQLite), synchronisés au retour du réseau ; les données personnelles (bilans, conversations, scores du jeu) restent sur le serveur |
| Secrets | aucun mot de passe ni clé dans le dépôt : créés au premier lancement dans un volume Docker (`.gitignore` exclut `server/secrets/`, `.env`, `*.pem`, `*.key`) |

## Documentation

| Fichier | Contenu |
|---|---|
| `server/openapi.yaml` | Documentation de l'API (OpenAPI 3) : 86 opérations, schémas, droits par rôle, codes d'erreur. Lisible sur `https://localhost:8443/docs` |
| `server/db/schema.sql` | Script SQL PostgreSQL complet (tables, contraintes, déclencheurs, index) |
| `docs/DICTIONNAIRE_DE_DONNEES.md` | Les 28 tables PostgreSQL colonne par colonne : type, clés, contraintes, description ; extensions signalées |
| `docs/DOSSIER_DE_CONCEPTION.md` | Acteurs et cas d'utilisation, MCD et MLD (Mermaid), architecture (appli, API, PostgreSQL, copie SQLite) |
| `docs/COUCHE_DE_DONNEES.md` | Correspondance entre les DAO de l'appli et les routes de l'API |
| `docs/CAHIER_DE_RECETTE.md` | Scénarios de test manuels avec résultats attendus |
| `docs/schema_chifaa_sqlite.sql` | Schéma de la copie hors ligne du téléphone (4 tables) |
| `docs/FEUILLE_DE_ROUTE.md` | Historique du projet |

## Fonctionnalités

### Application utilisatrice

| Module | Contenu |
|---|---|
| M1 Inscription | Vérification de l'âge (18+), consentements séparés, téléphone et code SMS simulé, pseudonyme UUID |
| M2 Accueil et profil | Carte « Aujourd'hui », tuiles avec pastille « nouveau », tranche d'âge, gouvernorat, langue (français, arabe, darija) |
| M3 Espace santé | Bilan du jour (humeur 1 à 5, effets secondaires 0 à 3), historique, rendez-vous, résumé pour le médecin |
| M4 Bibliothèque | Fiches validées, filtres par sujet et langue, lecture hors ligne |
| M5 Compagnon | Réponses tirées des fiches, limites médicales, détection de détresse avec carte d'aide |
| M6 Annuaire | Services par gouvernorat, type et langue, appel direct, lecture hors ligne |
| M7 Mes données | Consentements (retrait immédiat), export JSON et CSV, correction, suppression du compte |
| M8 Jeu éducatif | Quiz avant et après chaque module, progression |
| M9 Enquête | Visible seulement avec le consentement « Survey » |

Sans réseau, l'accueil affiche un encadré « Hors connexion » et ne propose que la bibliothèque et l'annuaire.

### Back-office (5 rôles)

| Rôle | Ce qu'il fait (et lui seul) |
|---|---|
| Équipe contenu | Rédige les fiches (brouillons, nouvelles versions), tient l'annuaire, gère les modules du jeu, saisit les numéros d'aide |
| Relecteur clinique | Valide ou retire les fiches, évalue les réponses du compagnon |
| Référent sécurité | Traite les alertes de détresse (B3) |
| Responsable des données | Demandes (B5), journal d'accès (B6), consentements, identités (motif obligatoire), tableau de bord (B7) |
| Administrateur | Comptes de l'équipe, jeu de données fictif, supervision par les indicateurs agrégés. Aucun contenu, alerte, demande, journal ni identité |

La matrice des droits est la même dans `server/src/lib/rights.js` (vérifiée à chaque requête) et `StaffRoles.java` (affichage) ; un test JUnit compare les deux.

Chaque rôle a son accueil : une statistique de son travail sur 7 jours, la prochaine chose à faire (un toucher ouvre l'élément concerné) et ses modules avec le nombre d'éléments à traiter. La cloche ouvre les notifications : nouvelle fiche à relire, fiche validée ou retirée, nouvelle alerte, alerte attribuée, demande de suppression ou de correction. Elles ne contiennent aucune donnée de santé.

Chaque membre change son propre mot de passe dans Mon profil ; l'administrateur ne peut pas le faire à sa place.

### Serveur et base

- `server/` : Node.js 22, Express 5, pilote `pg`. Les erreurs ont toujours la même forme : `{ "error": "<code>", "message": "…", "details": { … } }`.
- Base : 21 tables du cahier des charges et 7 tables d'extension (`appointments`, `journal_entries`, `answer_reviews`, `auth_refresh_tokens`, `staff_notifications`, `staff_notification_reads`, `help_resources`). Le script est rejouable sans perte.
- Jeu de données fictif : généré par `DemoDataset` (graine 20261126), exporté en JSON (`server/db/seed/dataset.json`) et chargé au premier démarrage : 200 utilisatrices, 50 fiches, 30 services, 694 messages, 22 alertes.
- Compagnon : l'analyse de chaque question est faite par le serveur, avec la même liste de détresse que l'appli. Un message de détresse crée l'alerte dans la même transaction.
- Appli : les DAO appellent l'API (`network/ApiClient`) hors du fil d'affichage (`network/Async`). SQLite (version 7) ne garde que la copie hors ligne du catalogue.

## Non réalisé

Envoi réel des SMS (simulé), verrouillage de l'application par code ou biométrie, version iOS.
