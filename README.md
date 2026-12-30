# CHIFAA : application mobile Android + serveur API + base PostgreSQL

Compagnon pour les femmes touchées par le cancer du sein. Projet étudiant : **toutes les données sont fictives**.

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

- **PostgreSQL** est la base de données du projet : comptes, identités chiffrées, consentements, Espace santé, conversations, alertes, demandes, journal d'accès, équipe. Schéma : `server/db/schema.sql`.
- **L'API** (`server/`) est le seul point d'accès à ces données. Elle contrôle **côté serveur**, pour chaque requête : le jeton (durée limitée), le rôle relu en base, le consentement santé ou enquête, les règles métier. Documentation : `server/openapi.yaml` (OpenAPI 3, aussi visible sur `https://localhost:8443/docs`).
- **SQLite** reste sur le téléphone, mais seulement comme **copie hors ligne** des contenus publics : fiches validées, annuaire, modules du jeu. Aucune donnée personnelle n'y est gardée. La copie est mise à jour au démarrage et au retour du réseau (`CatalogSync`).

## Ouvrir et lancer le projet

### 1. Démarrer le serveur et la base (une commande)

Prérequis : **Docker Desktop** (Windows) démarré.

```bash
cd C:\Users\ADMIN\AndroidStudioProjects\CHIFAA
docker compose up --build
```

Au premier lancement (1 à 2 minutes) :
1. le service `init` crée les secrets dans un volume Docker (mot de passe de la base, clés de chiffrement, clé des jetons, certificat HTTPS). **Aucun secret n'est dans le dépôt.** Il copie le certificat **public** dans `app/src/main/assets/chifaa_api_cert.pem` ;
2. PostgreSQL démarre ;
3. l'API crée le schéma et charge le jeu de données fictif (une seule fois), puis affiche `API prête sur https://localhost:8443`.

Vérification : ouvrir `https://localhost:8443/docs` dans le navigateur (accepter l'avertissement : le certificat est auto-signé).

Arrêter : `Ctrl+C` ou `docker compose down`. Les données restent dans le volume. Tout effacer et repartir de zéro : `docker compose down -v`.

**Sans Docker** (PostgreSQL 16 et Node.js 22 installés sur Windows) : créer l'utilisateur et la base `chifaa`, copier `server/.env.example` en `server/.env` et le remplir, puis dans `server/` : `npm install`, `npm run init-secrets`, `npm start`.

### 2. Lancer l'application

1. Android Studio → **File › Open** → dossier `CHIFAA`, puis **Sync Project with Gradle Files**.
2. Le serveur doit avoir tourné une fois avant la compilation : l'application n'accepte **que** ce certificat (épinglage). Sans lui, elle affiche « Certificat du serveur absent ».
3. Démarrer l'émulateur, puis **Run ▶ app**. L'émulateur joint le serveur à l'adresse `https://10.0.2.2:8443`.

**Téléphone réel** (câble USB) : `adb reverse tcp:8443 tcp:8443`, puis compiler avec l'adresse `localhost` : ajouter `chifaa.apiUrl=https://localhost:8443/api/v1` dans `gradle.properties` (ou `-Pchifaa.apiUrl=…`).

Configuration : AGP 9.2.1 · Gradle 9.4.1 · compileSdk 36 · minSdk 26 · Java 11 · JDK 17 (fourni avec Android Studio).

### Comptes de démonstration

- **Utilisatrice** : « J'ai déjà un compte », numéro **39990001** (français), **39990005** (darija) ou **39990006** (arabe). Le code s'affiche dans le « SMS simulé » : c'est le serveur qui le génère et le vérifie (5 minutes, 3 essais).
- **Équipe** : écran d'accueil → « Accès équipe CHIFAA ». Au tout premier lancement, l'écran **Initialisation** fait créer le compte administrateur avec un mot de passe choisi. L'administrateur crée ensuite un compte par rôle (tuile **Comptes de l'équipe**) avec un mot de passe provisoire ; chaque membre le remplace ensuite **lui-même** dans **Mon profil** (icône en haut de l'accueil). Le code de double authentification s'affiche aussi à l'écran (simulé).

### Voir la base PostgreSQL (pgAdmin, DBeaver)

Hôte `localhost`, port **5433**, base `chifaa`, utilisateur `chifaa`. Le mot de passe a été tiré au hasard au premier lancement :

```bash
docker compose exec api cat /run/chifaa-secrets/db_password
```

## Lancer les tests

| Tests | Où | Comment | Prérequis |
|---|---|---|---|
| **Tests unitaires de l'API** (59) : règles de consentement, droits des 5 rôles sur les 13 droits, notifications, accueil par rôle, mot de passe en libre-service, jetons et sessions, OTP, B1–B7, masquage < 5, journal d'accès, HTTPS, OpenAPI | `server/test` | `docker compose --profile test run --rm test` | Docker (base de test séparée, la base de démonstration n'est pas touchée) |
| Tests unitaires de l’appli (97) : validations, compagnon et liste de détresse, droits (même matrice que le serveur), pastilles « nouveau », jeu, jeu de données, lecture des réponses JSON de l'API | `app/src/test` | Clic droit sur le dossier `test` → **Run 'Tests in …'** | Aucun |
| **Tests d'interface** (Espresso) contre le vrai serveur : parcours 1 inscription, parcours 2 bilan, parcours 3 conversation avec détresse, règles de consentement | `app/src/androidTest` | Émulateur démarré, clic droit sur `androidTest` → **Run 'Tests in …'** | Serveur lancé (`docker compose up`) |

En ligne de commande : `gradlew test` puis `gradlew connectedAndroidTest`.
Le déroulé manuel des mêmes parcours, pour la soutenance, est dans `docs/CAHIER_DE_RECETTE.md`.

## Sécurité (cahier des charges, section 6)

| Exigence | Réalisation |
|---|---|
| HTTPS | API en HTTPS uniquement (TLS 1.2 minimum, HSTS). L'appli refuse le HTTP (`network_security_config`) et n'accepte que le certificat du serveur (épinglage) |
| Mots de passe | bcrypt (coût 10), côté serveur ; 5 échecs → compte bloqué 5 min |
| Jetons à durée limitée | jeton d'accès JWT de 15 min + jeton de renouvellement (rotation à chaque usage, seule son empreinte SHA-256 est en base). Équipe : session fermée après 15 min d'inactivité. Utilisatrice : 30 jours |
| Contrôle des droits côté serveur | chaque route déclare son droit ; le rôle et l'état actif sont relus en base à chaque requête (matrice `server/src/lib/rights.js`) |
| Consentement | aucune lecture ni écriture de santé sans consentement « Donné » (HTTP 403), idem pour l'enquête ; vérifié par l'API, pas par l'écran |
| Données personnelles | téléphone et prénom chiffrés (AES-256-GCM) dans `identities`, jamais dans le profil ; recherche par empreinte HMAC-SHA256 ; texte du journal chiffré |
| Journal d'accès | écrit automatiquement par le serveur ; ajout seul (déclencheurs PostgreSQL : UPDATE, DELETE et TRUNCATE refusés) |
| Équipe | jamais supprimée (déclencheur) : désactivée |
| Suppression d'un compte | en cascade, sauf consentements, demandes et alertes gardés sans lien (preuves) |
| B7 | aucun chiffre pour un groupe de moins de 5 personnes : masqué **par le serveur** |
| Hors ligne | fiches, annuaire et jeu lisibles sans réseau (copie SQLite), synchronisés au retour du réseau |
| Secrets | aucun mot de passe ni clé dans le dépôt : créés au premier lancement dans un volume Docker (`.gitignore` exclut `server/secrets/`, `.env`, `*.pem`, `*.key`) |

## Documentation

| Fichier | Contenu |
|---|---|
| `server/openapi.yaml` | **Documentation de l'API** (OpenAPI 3) : 86 opérations, schémas, droits par rôle, codes d'erreur. Lisible sur `https://localhost:8443/docs` |
| `server/db/schema.sql` | Script SQL PostgreSQL complet (tables, contraintes, déclencheurs, index) |
| `docs/DICTIONNAIRE_DE_DONNEES.md` | Les 28 tables PostgreSQL colonne par colonne : type, clés, contraintes, description ; extensions signalées |
| `docs/DOSSIER_DE_CONCEPTION.md` | Acteurs et cas d'utilisation, MCD et MLD (Mermaid), architecture (appli, API, PostgreSQL, copie SQLite) |
| `docs/COUCHE_DE_DONNEES.md` | Correspondance entre les DAO de l'appli et les routes de l'API |
| `docs/CAHIER_DE_RECETTE.md` | Scénarios de test manuels avec résultats attendus |
| `docs/schema_chifaa_sqlite.sql` | Schéma de la copie hors ligne du téléphone (4 tables) |
| `docs/FEUILLE_DE_ROUTE.md` | Étapes du projet |

## Étape 12 : chaque contenu à son propriétaire, notifications, accueils par rôle

**Rôles (section 2 : « chaque rôle ne voit que les données dont il a besoin »)**

| Rôle | Ce qu'il fait (et lui seul) |
|---|---|
| Équipe contenu | Rédige les fiches (brouillons, nouvelles versions), tient l'annuaire, gère les modules du jeu |
| Relecteur clinique | Valide ou retire les fiches, évalue les réponses du compagnon |
| Référent sécurité | Traite les alertes de détresse (B3) |
| Responsable des données | Demandes (B5), journal d'accès (B6), consentements, identités (motif obligatoire), tableau de bord (B7) |
| Administrateur (ajout du projet) | **Comptes de l'équipe**, **jeu de données fictif**, **supervision** par les indicateurs agrégés B7. Aucun contenu, aucune alerte, aucune demande, ni journal ni identités |

La matrice est la même dans `server/src/lib/rights.js` (vérifiée à chaque requête) et `StaffRoles.java` (affichage) ; un test JUnit compare les deux.

**Profil en libre-service** : chaque membre a un écran **Mon profil** (icône en haut de l'accueil) : son compte, la liste de ce que son rôle permet, et le changement de **son** mot de passe (mot de passe actuel exigé, autres sessions fermées : `POST /admin/me/password`). L'administrateur crée et désactive les comptes, mais ne peut plus remplacer le mot de passe d'un collègue (route supprimée).

**Notifications de l'équipe** (tables d'extension `staff_notifications` et `staff_notification_reads`, aucune donnée personnelle : au plus le titre d'une fiche, une gravité ou un type de demande)

| Événement | Prévient |
|---|---|
| Nouvelle fiche ou nouvelle version rédigée par l'équipe contenu | Relecteur clinique |
| Fiche validée ou retirée | Équipe contenu |
| Nouvelle alerte de détresse | Référent sécurité |
| Alerte attribuée par un collègue | Le référent désigné |
| Demande de suppression ou de correction | Responsable des données |

S'y ajoutent des **rappels calculés** : services vérifiés il y a plus de 12 mois (ou dans le mois), fiches à revoir sous 30 jours, alertes critiques, demandes de plus de 30 jours, rôle sans aucun membre actif.

**Accueil du back-office adapté au rôle** (`GET /admin/home`) : cloche avec le nombre de non lues, chiffres clés du rôle dans un bandeau défilant (touchés, ils ouvrent l'écran concerné), carte « À traiter », carte « Notifications » (« Tout marquer comme lu »), puis les modules avec une **pastille** du nombre d'éléments à traiter. Pour le responsable des données et l'administrateur, les indicateurs B7 sont **en haut de la page** (et non dans une tuile), toujours masqués sous 5 personnes. Le registre des consentements présente une carte par finalité (barre donnés / retirés / expirés, étiquette « dans l'application » ou « hors application »).

**Accueil simplifié (dernière version)** : un bandeau (bonjour, rôle, cloche, avatar qui ouvre Mon profil, où se trouve aussi la déconnexion), une **carte statistique propre au travail du rôle** avec la courbe des 7 derniers jours (aujourd'hui surligné), **une seule chose à faire** avec son bouton, puis les espaces du rôle avec leurs pastilles. Les notifications s'ouvrent en touchant la cloche.

| Rôle | Statistique de l'accueil | Étiquettes |
|---|---|---|
| Référent sécurité | Alertes reçues sur 7 jours (écart avec la semaine précédente) | critiques en cours, résolues, délai moyen |
| Relecteur clinique | Fiches qu'il a validées sur 7 jours | réponses jugées appropriées (%), fiches à relire |
| Équipe contenu | Fiches en ligne, jour par jour | annuaire à jour (%), brouillons |
| Responsable des données | Demandes traitées sur 7 jours (délai moyen) | en attente, consentements retirés |
| Administrateur | Membres de l'équipe connectés par jour | comptes désactivés, utilisatrices actives (masqué sous 5) |

**Côté utilisatrice** (calcul sur le téléphone, rien n'est envoyé au serveur) : pastille numérique sur la carte **Bibliothèque** (fiches validées arrivées depuis la dernière visite et pas encore lues, étiquette « Nouveau » dans la liste), sur l'onglet **Annuaire** (nouveaux services) et sur **Mes données** (l'équipe a répondu à une demande). Au premier lancement, le contenu déjà présent sert de point de départ : seules les vraies nouveautés sont signalées.

## Étape 11 : serveur API et base PostgreSQL

- **Serveur** `server/` : Node.js 22, Express 5, pilote `pg`. Les réponses d'erreur ont toujours la même forme : `{ "error": "<code>", "message": "…", "details": { … } }`.
- **Base** : 21 tables du catalogue et 7 tables d'extension signalées (`appointments`, `journal_entries`, `answer_reviews`, `auth_refresh_tokens`, et depuis l'étape 12 `staff_notifications`, `staff_notification_reads`, `help_resources`). Types du cahier des charges (UUID, TIMESTAMPTZ, DATE, BOOLEAN, BYTEA, NUMERIC). Identifiants `CS-#####` et `REQ-###` par séquences. Le script est rejouable sans perte.
- **Jeu de données fictif** : le même générateur Java (`DemoDataset`, graine 20261126) est exporté en JSON (`server/tools/ExportSeed.java` → `server/db/seed/dataset.json`) et chargé par le serveur au premier démarrage. Volumes : 200 utilisatrices, 50 fiches, 30 services, 694 messages, 22 alertes.
- **Compagnon** : l'analyse de chaque question (liste de détresse, posologie, diagnostic, recherche dans les fiches validées) est faite par le serveur, avec **la même liste de détresse** que l'appli (`CompanionKeywords`). Un message de détresse crée l'alerte de sécurité dans la même transaction que le message.
- **Appli** : les DAO appellent l'API (`network/ApiClient`) hors du fil d'affichage (`network/Async`). Une session expirée renvoie à la connexion. Le code SMS et la double authentification restent simulés (le serveur renvoie le code, l'appli l'affiche).
- **Base SQLite du téléphone : version 7**. Elle ne contient plus que la copie hors ligne. La mise à jour depuis une ancienne version supprime les anciennes tables personnelles du téléphone.

**Non réalisé (optionnel ou hors périmètre)** : envoi réel de SMS (simulé), verrouillage de l'application par code ou biométrie, version iOS.

## Historique des étapes (avant le serveur)

> Jusqu'à l'étape 10b, toutes les données étaient dans SQLite sur le téléphone. Les sections ci-dessous décrivent cet historique. Depuis l'étape 11, les règles qu'elles citent (consentement, droits, journal, suppression, masquage) sont appliquées **par l'API sur PostgreSQL**. Les mots de passe sont hachés en bcrypt par le serveur ; PBKDF2 et jBCrypt ne sont plus dans l'appli.

### Étape 10b : finitions (qualité, accessibilité, rôles, documentation)

**Qualité (section 6)**
- **bcrypt** pour les mots de passe de l'équipe (jBCrypt, coût 10). Les empreintes PBKDF2 existantes sont encore acceptées, puis remplacées par une empreinte bcrypt à la première connexion réussie (`PasswordUtils.needsRehash`). Un mot de passe de plus de 72 octets est refusé (limite de bcrypt).
- **Tests d'interface** sur les trois parcours exigés (`Parcours1InscriptionTest`, `Parcours2BilanTest`, `Parcours3DetresseTest`) et `ConsentRulesTest` (aucune lecture santé sans consentement, retrait conservé comme preuve).
- **Tests unitaires** des droits : `StaffRightsTest` vérifie, pour chaque droit, exactement quels rôles l'ont (matrice complète). `PasswordUtilsTest`, `FinitionsTest`.

**Accessibilité : taille du texte réglable** (Profil › Taille du texte)
- Normal, Grand (+15 %), Très grand (+30 %), en plus du réglage du téléphone. Appliqué à tous les écrans, y compris le back-office (`ChifaaActivity`, `TextScale`).

**Rôles du back-office complétés (section 2)**
- **Relecteur clinique › Évaluation des réponses** : les réponses du compagnon avec la question posée, **sans l'identité** de l'utilisatrice. Verdict (adaptée, à améliorer, inadaptée) et commentaire, obligatoire si la réponse n'est pas adaptée. Table d'extension `answer_reviews` (base v6).
- **Équipe contenu › Modules du jeu** : activer ou désactiver un module (un module désactivé disparaît du jeu, les parties jouées sont gardées) ; joueuses, parties terminées et scores moyens avant/après, masqués sous 5 joueuses.
- **Responsable des données › Consentements** : registre par finalité et par statut, sans aucun identifiant.
- **Responsable des données › Identités** : retrouver le téléphone d'une utilisatrice à partir de son pseudonyme. Réservé à ce seul rôle (même pas l'administrateur), **motif obligatoire**, consultation inscrite dans le journal d'accès avant l'affichage, capture d'écran bloquée.

**Base de données : version 6** (migration sans perte, `DbSchema.MIGRATION_V6`) : ajout de la table d'extension `answer_reviews`. `docs/schema_chifaa_sqlite.sql` est régénéré : 24 tables, 3 déclencheurs, 11 index.

**Non réalisé (optionnel dans le cahier des charges)** : verrouillage de l'application par code ou biométrie ; version iOS.

### Améliorations : navigation, « Aujourd'hui », bilans enrichis, bien-être, résumé PDF

**Navigation**
- **Barre du bas** sur les 5 écrans principaux : Accueil, Compagnon, Santé, Annuaire, Moi (`BottomNav`). Un écran déjà ouvert est ramené au premier plan, sans doublon. L'onglet Santé, sans consentement santé, explique pourquoi et propose « Gérer mes consentements » au lieu d'ouvrir l'écran.
- **« Besoin d'aide ? »** sur tous les écrans de l'utilisatrice connectée : en-tête commun, accueil et compagnon. La feuille d'aide (`HelpSheet`) reprend les ressources de la carte de détresse : services de soutien psychologique, compagnon, respiration. Les numéros restent ceux fournis par l'équipe CHIFAA, rien n'est inventé.
- La grille d'accueil passe de 7 à 5 tuiles : Bibliothèque, Bien-être, Jeu, Enquête, Mes données. Santé, Annuaire et Profil sont dans la barre.

**Accueil vivant : carte « Aujourd'hui »**
- Bilan du jour : « pas encore fait » avec un bouton, ou humeur et nombre d'effets s'il est fait.
- Prochain rendez-vous : ajout (date, heure, intitulé facultatif), suppression en touchant le rendez-vous.
- « Prendre un moment pour respirer ».
- Bilan et rendez-vous n'apparaissent qu'avec le consentement santé.

**Bilans enrichis**
- **Humeur du jour** de 1 à 5 (visages), obligatoire.
- **Intensité de chaque effet** de 0 à 3 (Aucun, Léger, Modéré, Fort) au lieu de cases à cocher. Tout à « Aucun » = aucun effet ressenti.
- Le graphique affiche la somme des intensités. L'historique montre « Fatigue (fort) » et le visage de l'humeur. Les bilans d'avant la mise à jour restent lisibles (intensité non précisée).

**Bien-être**
- **Respiration guidée** : cercle animé, inspirer 4 s, retenir 2 s, expirer 6 s, pendant 1, 3 ou 5 minutes. L'écran reste allumé, et un rappel invite à s'arrêter en cas de vertige.
- **Relaxation guidée** : 8 étapes de 30 s (balayage du corps), avec pause et étape suivante.
- **Journal** : humeur facultative et texte de 3 à 1 000 caractères. Le texte est **chiffré** (AES-GCM, Keystore) et visible par l'utilisatrice seule. Il est inclus dans l'export de ses données et supprimé avec le compte.

**Résumé PDF « pour mon médecin »** (Espace santé et Mes données, consentement santé requis)
- Il couvre les 90 derniers jours : parcours déclaré, humeur moyenne, effets les plus fréquents (jours, intensité moyenne et maximale), liste des bilans et prochains rendez-vous.
- Il est rédigé dans la langue de l'interface : en arabe, il se lit de droite à gauche. Aucun diagnostic, aucune interprétation.
- La génération est enregistrée comme demande d'accès en libre-service, comme les exports JSON et CSV.

**Base de données : version 5** (migration sans perte, `DbSchema.MIGRATION_V5`)
- `health_checkins.mood` (1–5) et `checkin_side_effects.intensity` (1–3) sont ajoutés par `ALTER TABLE … ADD COLUMN`.
- 2 tables d'**extension** sont créées, hors catalogue et signalées comme telles : `appointments` et `journal_entries`. Elles suppriment leurs lignes en cascade avec le compte.
- `docs/schema_chifaa_sqlite.sql` est régénéré : 23 tables, 3 déclencheurs, 10 index.

### Étape 10a : jeu de données fictif reproductible

Cahier des charges, section 7 : « au moins 200 utilisatrices fictives, 50 fiches, 30 services et 500 messages, avec un script reproductible ».

- **Le script** : `dataset/DemoDataset.java`, en Java pur. Sa graine est fixe (`SEED = 20261126`) : pour une même base de départ, il produit exactement les mêmes lignes, identifiants compris. Seules les dates suivent le jour du chargement, pour que les indicateurs « 30 derniers jours » restent parlants. `DemoDatasetTest` vérifie qu'il est reproductible.
- **Le chargement est automatique** : l'écran de démarrage (`SplashActivity`) appelle `DemoDataLoader.ensureLoaded()` en arrière-plan. Au premier lancement, ou à la première ouverture après la mise à jour, les données sont insérées en une transaction (tout ou rien), une seule fois ; ensuite, il ne fait plus rien. Il ne remplace rien : les identifiants CS-, REQ- et KB- continuent après ceux qui existent.
- Back-office → administrateur → tuile **Jeu de données fictif** : volumes actuels face aux objectifs. Un bouton de secours n'apparaît que si le chargement automatique a échoué (l'erreur est dans le Logcat, filtre « CHIFAA »).
- **Contenu** (avec une base de départ ordinaire) :

| Table | Lignes |
|---|---|
| Utilisatrices / identités (téléphone chiffré) | 200 |
| Consentements (service, santé, enquête ; quelques retraits) | ≈ 420 |
| Espace santé : profils, traitements, bilans, effets | ≈ 125 profils, ≈ 360 bilans |
| Conversations / messages (français, arabe, darija) | ≈ 140 / ≈ 700 |
| Alertes de sécurité (une par message de détresse) | ≈ 24 |
| Réponses à l'enquête / parties du jeu | ≈ 70 / ≈ 110 |
| Demandes (accès, retrait, correction, suppression, incident) | ≈ 24 |
| Fiches ajoutées (`DemoKbData`) | 26 (24 + 26 = 50) |
| Services | 30 (déjà présents depuis l'étape 6) |

- **Règles respectées** (et testées) :
  - Espace santé uniquement avec le consentement santé actif ;
  - enquête uniquement avec le consentement enquête ;
  - une alerte pour chaque message de détresse ;
  - sans référent sécurité, les alertes restent « Ouverte ».
- **Téléphones de démonstration** : 39990001 à 39990200. Ce sont des numéros fictifs, au format valide. Ils sont chiffrés et hachés comme les vrais, et l'application n'envoie jamais de SMS. On peut se connecter avec l'un d'eux (code simulé), par exemple :
  - 39990001 : français, Espace santé, conversations ;
  - 39990005 : darija, Espace santé, enquête ;
  - 39990006 : arabe, Espace santé, enquête, une alerte.
- Toutes ces données sont **fictives**. Les messages de détresse sont des phrases courtes et générales, et les réponses reprennent les textes de l'application (aucun numéro d'aide inventé).

### Bonus back-office : B5 demandes, B6 journal d'accès, B7 tableau de bord

Rôles : Responsable des données (B5, B6, B7) ; l'administrateur voit aussi B7 (supervision). Voir l'étape 12.

**B5. Demandes des utilisatrices**
- Côté application, « Mes données » propose maintenant **Demander une correction** (10 à 300 caractères, sans information médicale), en plus de la demande de suppression. L'export (accès) et le retrait d'un consentement restent en libre-service et sont enregistrés déjà clôturés.
- Côté équipe : liste « à traiter » (la plus ancienne d'abord), « clôturées », « toutes », avec la date de réception, la date de clôture et le délai calculé en jours.
- Traitement : « Prendre en charge », puis « Clôturer » avec la suite donnée (5 à 500 caractères). Pour un incident, une case indique si l'INPDP a été notifiée (`inpdp_notified`).
- Choix de conception : la table `data_requests` n'a pas de colonne pour le détail d'une demande. Le texte de l'utilisatrice est donc conservé dans `outcome`, préfixé par « Demande : », et la réponse de l'équipe y est ajoutée à la clôture.
- Suppression : elle ne se clôt pas à la main. « Exécuter la suppression » (mot de confirmation) supprime la ligne `users` dans une transaction. Les `ON DELETE CASCADE` effacent l'identité, le profil, l'Espace santé, les conversations, le jeu et l'enquête. Les `ON DELETE SET NULL` gardent les consentements, les demandes et les alertes, sans lien avec la personne (règle de la section 5). La demande est clôturée dans la même transaction.

**B6. Journal d'accès**
- Lecture seule, les 300 entrées les plus récentes : qui (code), quoi (table et référence pseudonyme), quand, pourquoi. Filtre par action, recherche par code, table ou référence.
- Enregistrement automatique : consultation d'une alerte (Suivi de sécurité), consultation et traitement d'une demande (Accompagnement), suppression d'un compte (Suppression), modifications de fiches, de services et de comptes (Maintenance), connexions et consultation du journal lui-même (Audit), ouverture du tableau de bord (Analyse).
- Le journal ne peut être ni modifié ni effacé (déclencheurs SQLite).

**B7. Tableau de bord**
- Indicateurs agrégés seulement : utilisatrices actives (30 jours) et inscrites, sujets les plus demandés au compagnon, note moyenne des réponses et satisfaction de l'enquête, alertes par statut.
- **Aucun chiffre pour un groupe de moins de 5 personnes** : la valeur est remplacée par « < 5 », et la taille du groupe n'est pas affichée non plus. Pour un sujet, le groupe est le nombre d'utilisatrices distinctes, pas le nombre de questions (`DashboardRules`, testé en JUnit).
- Avec peu de comptes de test, la plupart des valeurs affichent « < 5 » : c'est voulu. Le jeu de données de l'étape 10 (200 utilisatrices) les fera apparaître.

### Étape 9b : back-office (B3 file de sécurité, B4 gestion de l'annuaire)

**B3. File de sécurité** (Référent sécurité)
- Les alertes sont créées par le compagnon quand il détecte une détresse (étape 7).
- Tri : les alertes à traiter d'abord, puis par gravité (Critique → Faible), puis la plus ancienne en premier.
- Filtres : à traiter (par défaut), mes alertes, chaque statut, toutes.
- Cycle : Ouverte → (attribution à un référent) → En cours → (action menée) → Résolue → Close. Une alerte résolue peut être rouverte ; une alerte close est définitive (`SafetyRules`, testé en JUnit).
- Résolution : l'action menée est obligatoire. Pour « Orientation vers un service », il faut aussi le service de l'annuaire et la suite de l'orientation (≠ « Sans objet »), qui peut être mise à jour avant la clôture.
- Délai de résolution : **calculé** (`resolved_at − flagged_at`), jamais stocké, comme le demande le cahier des charges. Pour une alerte en cours, l'écran affiche le temps écoulé.
- Confidentialité : le référent voit le pseudonyme (8 premiers caractères) et le message déclencheur, jamais le nom ni le téléphone. Chaque consultation et chaque modification sont inscrites dans `access_log` (motif « Safety follow-up »).

**B4. Gestion de l'annuaire** (Équipe contenu)
- Liste de tous les services, les plus anciennement vérifiés en tête. Un bandeau signale ceux qui ne sont plus vérifiés depuis plus de 12 mois ; le toucher filtre la liste.
- Ajout : nom (3 à 200 caractères), type, gouvernorat, coût et au moins une langue obligatoires ; téléphone facultatif mais valide s'il est saisi ; adresse ≤ 300 caractères ; vérification obligatoire (date des 12 derniers mois, mode). Identifiant ORG-#### attribué automatiquement.
- Modification : ne change pas la date de vérification. « Marquer vérifié » est une action à part (date + mode), car modifier un numéro ne prouve pas qu'on l'a vérifié.
- Les changements sont visibles tout de suite dans l'annuaire des utilisatrices. Chaque action est inscrite dans `access_log`.

### Étape 9a : back-office (B1 comptes et rôles, B2 validation des fiches)

Accès : écran d'accueil → **Accès équipe CHIFAA**. Le back-office a sa propre session, séparée de celle des utilisatrices.

**B1. Connexion et rôles**
- Aucun mot de passe dans le code ou le dépôt. Au premier lancement, l'écran **Initialisation** fait créer le compte administrateur (AD-01) avec un mot de passe choisi par la personne.
- Mots de passe : 10 caractères minimum, avec majuscule, minuscule et chiffre. Ils sont stockés hachés (PBKDF2-SHA256, 120 000 itérations, sel aléatoire).
- Connexion : identifiant + mot de passe, puis un code à 6 chiffres (double authentification simulée). Le message d'erreur est le même, que l'identifiant existe ou non. Après 5 échecs, l'identifiant est bloqué 5 minutes.
- Session : déconnexion automatique après 15 minutes d'inactivité. Chaque écran revérifie la session **et** le droit du rôle (`StaffBaseActivity`).
- **Relecteur clinique CR-01 `clinicien.demo`** : il est créé au premier lancement, car les 21 fiches de démonstration doivent citer un relecteur (clé étrangère). Son mot de passe est aléatoire et personne ne le connaît : pour la démonstration, l'administrateur crée un autre relecteur clinique (CR-02…) avec un mot de passe provisoire, que ce relecteur change ensuite dans Mon profil.
- Comptes (administrateur seulement) : création avec un rôle et un mot de passe provisoire, désactivation ou réactivation (depuis l'étape 12, le mot de passe se change par le membre lui-même). Aucun compte n'est supprimé (déclencheur SQLite), et l'administrateur ne peut pas désactiver son propre compte.

| Rôle | Fiches : voir | Rédiger | Approuver / retirer | Comptes |
|---|---|---|---|---|
| Administrateur | — | — | — | ✅ |
| Relecteur clinique | ✅ | — | ✅ | — |
| Équipe contenu | ✅ | ✅ | — | — |
| Référent sécurité | — (file de sécurité B3) | | | |
| Responsable des données | — (demandes B5, journal B6, tableau de bord B7) | | | |

**B2. Cycle de validation d'une fiche**
- Brouillon → approuvée cliniquement → retirée. Les utilisatrices ne voient que les fiches approuvées et non expirées.
- Contrôles du brouillon : titre de 5 à 200 caractères, texte de 50 à 5 000 caractères. Le sujet, la langue, le type de source et la référence de source sont obligatoires.
- Approbation : la date de revue est celle du jour. Il faut aussi une date de nouvelle revue (entre demain et 3 ans), un niveau de preuve obligatoire et le code du relecteur, qui est enregistré.
- **Une fiche approuvée ne se modifie pas.** « Créer une nouvelle version » la copie en brouillon (v1.0 → v1.1). L'ancienne version reste visible jusqu'à l'approbation de la nouvelle, puis elle est retirée dans la même transaction.
- Chaque action du personnel est inscrite dans `access_log`, qui n'accepte que des ajouts.

### Bonus : jeu éducatif (M8) et enquête de satisfaction (M9)

**M8 – Jeu éducatif** (`GameActivity`, `QuizActivity`, `GameContent`, `GameDao`)

| Règle | Où c'est fait |
|---|---|
| Modules thématiques (3 × 5 questions, FR/AR) | `GameContent` ; modules enregistrés dans `game_modules` (base **v4**) |
| Quiz avant ET après, score de 0 à 100 | phases PRE → LEÇON → POST → RÉSULTATS ; `GameScoring.score()` |
| Suivi des tentatives et de la progression | `game_attempts` (numéro, pre_score, quiz_score, Started/Completed) ; meilleur score et « avant → après » sur chaque module |
| Explication de chaque erreur | correction immédiate au quiz après + récapitulatif des erreurs expliquées |

**M9 – Enquête** (`SurveyActivity`, `SurveyDao`)

| Règle | Où c'est fait |
|---|---|
| Affichée uniquement avec le consentement « Survey » | tuile masquée + garde-fou dans l'écran ; la réponse est liée au `consent_id` |
| Besoins non couverts, sources de soutien | puces à choix multiples → `survey_unmet_needs`, `survey_support_sources` |
| Satisfaction de 1 à 5, commentaire libre | étoiles (obligatoire) ; commentaire ≤ 500 caractères, obligatoire si « Autre » est coché |
| Une réponse par vague (W1) | écran de remerciement si déjà répondu |

### Étape 8 : Mes données (module M7)

| Règle | Où c'est fait |
|---|---|
| Voir ses consentements et les retirer un par un | `MyDataActivity` → `MyDataDao.withdrawConsent()` (statut Withdrawn + date UTC) |
| Le consentement retiré est conservé comme preuve | la ligne reste dans `consents` ; un nouvel accord crée un NOUVEL enregistrement |
| Retrait du consentement santé | l'Espace santé disparaît (tuile + garde-fou `HealthDao`) |
| Exporter ses données en JSON ou CSV | `DataExporter` (collecte) + `ExportFormat` (mise en forme, testée) ; fichier choisi via le Storage Access Framework (sans permission) |
| Demander la suppression du compte | `data_requests` « Deletion request », non clôturée → traitée dans le back-office (étape 9) |
| Traçabilité | export → « Access request », retrait → « Consent withdrawal » (identifiants REQ-###) |

Contrôles : mot de confirmation « SUPPRIMER » (ou « حذف ») pour la suppression, pas de seconde demande
tant que la première est en cours, consentement « service » non retirable seul (orientation vers la suppression).
L'export n'inclut les données de santé que si le consentement santé est actif.

### Étape 7 : compagnon conversationnel (module M5, version de base)

| Règle | Où c'est fait |
|---|---|
| Répond en cherchant dans les fiches validées (mots-clés + sujet) | `CompanionEngine.bestMatch()` (Java pur, testé) |
| Aucune fiche : il le dit et propose l'annuaire | réponse « no-match » + bouton « Ouvrir l'annuaire » |
| Aucun diagnostic, aucune posologie : message type vers l'équipe soignante | `CompanionKeywords.DOSAGE / DIAGNOSIS` |
| Détresse : ressources d'aide immédiates + événement de sécurité | carte « Vous n'êtes pas seule » + `ChatDao.addSafetyEvent()` (Open, Critical/High) |
| Historique : sessions et messages avec date, langue détectée, sujet | `chat_sessions`, `messages` ; écran `ChatHistoryActivity` |
| Avis : note de 1 à 5 sur chaque réponse | étoiles → `messages.user_feedback` |

Ordre de traitement : **détresse → diagnostic/posologie → recherche de fiche**.

**Langue de la réponse = langue de la question** (`CompanionEngine.replyLanguage`, `LocalizedText`) :
français → `values/`, arabe standard → `values-ar/`, darija → `values-ar-rTN/` (arabe de Tunisie).
Question mélangée : langue préférée du profil. La fiche dans la langue de la question est préférée ;
sinon la réponse précise dans quelle langue la fiche existe.
Langue détectée : alphabet arabe/latin + marqueurs de darija (`Darija`, `French`, `MSA`, `Mixed`).

Liste de détresse : celle de `CompanionKeywords` (français, arabe, darija), reprise à l'identique par le serveur
(`server/src/lib/companion.js`). Numéros d'aide : ceux fournis par l'équipe CHIFAA
(`chat_distress_resource`, `chat_distress_emergency` dans `strings.xml`) ; aucun numéro n'a été inventé.

`CompanionEngineTest` : 13 tests (dont le parcours « conversation avec détresse »).

### Étape 6 : annuaire de services (module M6)

| Règle | Où c'est fait |
|---|---|
| Recherche par gouvernorat (préselection : celui du profil) et par type de service (9 types) | `DirectoryActivity`, `DirectoryDao.search()` |
| Fiche : nom, adresse, téléphone, langues, coût, date de dernière vérification | `OrgDetailActivity` |
| Bouton d'appel direct | intent implicite `ACTION_DIAL` (comme le TP « Intents implicites »), sans permission |
| Itinéraire | intent implicite `geo:0,0?q=adresse` (comme `testmaps()` du TP) |
| Consultation hors ligne | services stockés dans SQLite |
| Fiche non vérifiée depuis plus de 12 mois | badge orange + avertissement (`ValidationUtils.isVerificationOutdated`) |

30 services **fictifs** (`DirectorySeedData`, numéros `70 000 1xx`), langues dans la table d'association
`organisation_languages` (lecture avec `GROUP_CONCAT`). Base passée en **version 3** (comptes conservés).

### Étape 5 : bibliothèque de fiches validées (module M4)

| Règle | Où c'est fait |
|---|---|
| Seules les fiches « Clinically approved », non expirées et non remplacées sont visibles | `KbDao.VISIBLE` (condition SQL unique) |
| Filtres sujet + langue + recherche par mot-clé (requête paramétrée) | `LibraryActivity`, `KbDao.search()` |
| Fiche détaillée : titre, texte, source, date de revue, niveau de preuve | `ArticleActivity` |
| Lecture hors ligne des fiches consultées | toutes les fiches sont dans SQLite ; `ReadHistory` mémorise les fiches lues |
| Contenu fictif signalé (« Contenu fictif – non validé ») | `kb_items.is_fictional` + bandeau |

24 fiches de démonstration (`KbSeedData`) : 21 visibles (16 FR, 3 MSA, 2 Darija) et 3 qui doivent rester invisibles
(brouillon KB-0022, expirée KB-0023, retirée KB-0024) pour tester la règle de visibilité.
Base passée en **version 2** : `onUpgrade()` ajoute les fiches **sans effacer les comptes existants**.

### Étape 4 : Espace santé (module M3)

| Règle | Où c'est fait |
|---|---|
| Accessible uniquement avec le consentement santé | tuile masquée + écran bloqué + `HealthDao.requireConsent()` sur chaque lecture/écriture |
| Mon parcours, chaque champ propose « Je préfère ne pas répondre » | `JourneyActivity` (code « Prefer not to say » ou NULL selon la colonne) |
| Bilan : effets ressentis (cases à cocher) + date | `CheckinActivity` (calendrier, puces, « Aucun effet » exclusif) |
| Historique en liste + graphique simple | `HealthActivity` + `SideEffectsChartView` (dessiné avec Canvas) |
| Fertilité : contenus proposés si l'utilisatrice le souhaite | carte « Voir les fiches fertilité » → bibliothèque filtrée |

Contrôles : année entre 1950 et l'année en cours, cohérence année / ancienneté, date de bilan ni future
ni de plus d'un an, un seul bilan par date, au moins un effet ou « Aucun effet ». 16 tests unitaires.

### Étape 3 : tableau de bord et profil (module M2)

| Fonction | Où c'est fait |
|---|---|
| Tableau de bord : salutation, carte « Compagnon », grille des modules | `HomeActivity`, `DashboardAdapter` (RecyclerView en grille) |
| Tuile « Espace santé » masquée sans consentement santé | `HomeActivity.afficherTuiles()` + `AccountDao.hasConsent()` |
| Modifier tranche d'âge, gouvernorat, langue d'échange, surnom | `ProfileActivity` → `AccountDao.updateProfile()` (transaction) |
| Bouton « Enregistrer » actif seulement s'il y a une modification | `ProfileActivity.aDesModifications()` |
| Confirmation si on quitte sans enregistrer | `OnBackPressedCallback` |
| Interface en français ou en arabe, de droite à gauche | `LocaleUtils` + `res/values-ar/` (157 textes) + `xml/locales_config.xml` |

Deux langues différentes : la **langue de l'interface** (menus, fr/ar) et la **langue préférée** de la table `users`
(Darija, Français, MSA, Mélange), utilisée par le compagnon.

### Étape 2 : inscription et connexion (module M1)

Parcours d'inscription : Âge → 3 consentements → Profil → Téléphone → Code SMS → Espace connecté.
Connexion : Téléphone → Code SMS → Espace connecté.

| Règle du cahier des charges | Où c'est fait |
|---|---|
| Moins de 18 ans : inscription bloquée + message d'orientation | `SignupAgeActivity` |
| Un écran par finalité, version du texte, date (UTC), mode « In-app » | `ConsentActivity` → table `consents` |
| Téléphone chiffré, jamais dans le profil | `CryptoUtils` (AES-GCM, clé dans l'Android Keystore) → `identities` |
| Retrouver un compte sans déchiffrer | empreinte SHA-256 `phone_hash` |
| Pseudonyme UUID utilisé partout | `AccountDao.createAccount()` |
| Code SMS simulé | `OtpActivity` : 6 chiffres, 5 min, 3 essais, renvoi après 30 s |
| Rien n'est écrit si l'inscription est abandonnée | tout est enregistré en une transaction après le code |

Contrôle de saisie : `ValidationUtils` (testé par `ValidationUtilsTest`, 12 tests) + messages dans `strings.xml`.

### Étape 1 : les fondations

| Élément | Contenu |
|---|---|
| Design system | Palette prune/framboise/vert d'eau, typographie, boutons, cartes (`res/values`) |
| Écrans | Splash animé → Onboarding (3 pages, affiché une seule fois) → Accueil |
| Base SQLite | 21 tables, contraintes CHECK, clés étrangères, 3 déclencheurs, 8 index |
| Utilitaires | `AppConstants` (listes fermées), `DateUtils` (ISO 8601 UTC), `SessionManager` |

## Structure
```
CHIFAA/
├── docker-compose.yml      init (secrets + certificat) · db (PostgreSQL 16) · api · test
├── server/                 API REST
│   ├── src/                app.js, server.js, config.js, db.js, tls.js, migrate.js, seed.js
│   │   ├── routes/         auth, me, health (+ journal), chat, catalog, activities (jeu, enquête), admin (B1–B7)
│   │   └── lib/            auth (jetons, sessions, OTP), rights (matrice des droits), consent, audit,
│   │                       companion (analyse + liste de détresse), crypto, validation, errors
│   ├── db/schema.sql       schéma PostgreSQL ; db/seed/dataset.json (jeu fictif)
│   ├── openapi.yaml        documentation de l'API (générée par tools/build-openapi.js)
│   └── test/               tests unitaires de l'API (node:test)
└── app/src/main/java/com/example/chifaa/
    ├── network/            ApiClient (HTTPS, certificat épinglé, jetons), TokenStore, Async, CatalogSync, Json, ApiException
    ├── activities/         écrans de l'utilisatrice (M1–M9)
    ├── backoffice/         écrans de l'équipe (B1–B7), StaffSession, StaffRoles, règles
    ├── database/           DAO (appels à l'API) ; DatabaseHelper v7 + DbSchema (copie hors ligne), KbDao et DirectoryDao (lecture locale)
    ├── companion/          CompanionEngine, CompanionKeywords (liste de détresse)
    ├── dataset/            DemoDataset (générateur reproductible), DemoKbData
    ├── game/  models/  adapters/  utils/  views/
    └── ChifaaApp.java      synchronisation au démarrage et au retour du réseau
```

## Choix de conception (à reprendre dans le rapport)
- **Deux bases, deux rôles** : PostgreSQL est la base centrale, derrière l'API. SQLite ne garde que ce qui est public et utile sans réseau. Une donnée personnelle ne reste jamais sur le téléphone, sauf le jeton de renouvellement, chiffré avec une clé du Keystore Android.
- **Règles dans l'API** : un écran peut être contourné, pas le serveur. Le consentement, les droits, le journal d'accès et le masquage sous 5 sont appliqués côté serveur et testés sur l'API.
- **Champs à choix multiples** (`treatment_types`, `side_effects_reported`, `unmet_needs`, `support_sources`, langues des services) : tables d'association à clé primaire composée. Cela interdit les doublons, permet un CHECK sur chaque valeur et facilite les statistiques (`GROUP BY`).
- **Listes fermées** : les valeurs autorisées sont les mêmes dans `AppConstants` (appli), `server/src/lib/constants.js` (API) et les CHECK SQL.
- **Suppression d'un compte** : `CASCADE` sur les données personnelles, `SET NULL` sur les preuves (consentements, alertes, demandes), qui sont conservées sans lien vers la personne.
- **Dates** : `TIMESTAMPTZ` en base, ISO 8601 UTC dans l'API (`2026-11-25T11:35:00Z`).
- Quatre listes du catalogue n'étaient pas détaillées dans le résumé (étapes du parcours AT-007, effets secondaires AT-073, origines d'alerte AT-022, types de source AT-044). Des valeurs provisoires sont dans `AppConstants` et `constants.js` ; il suffit de les remplacer par celles du catalogue.

## Revoir l'onboarding
L'onboarding n'apparaît qu'au premier lancement. Pour le revoir :
**Paramètres du téléphone › Applications › CHIFAA › Stockage › Effacer les données**.
