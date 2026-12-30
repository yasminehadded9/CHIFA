# Couche d'accès aux données : de l'écran à l'API

La documentation complète de l'API est **`server/openapi.yaml`** (OpenAPI 3 : chaque route, ses paramètres, ses réponses, ses erreurs et les rôles autorisés). Elle s'affiche aussi sur `https://localhost:8443/docs` quand le serveur tourne.

Ce document montre le chemin côté Android : les écrans n'appellent jamais le réseau eux-mêmes. Ils passent par les **DAO** du paquet `com.example.chifaa.database`, qui appellent l'API par `network/ApiClient`, toujours hors du fil d'affichage (`network/Async`).

| Élément | Rôle |
|---|---|
| `ApiClient` | HTTPS seulement, certificat du serveur épinglé (`assets/chifaa_api_cert.pem`), JSON, en-tête `Authorization: Bearer`. Jeton expiré (401) : renouvellement automatique puis nouvel essai, une fois. `PATCH` est envoyé en `POST` + `X-HTTP-Method-Override` (limite d'`HttpURLConnection`). |
| `TokenStore` | Jeton d'accès en mémoire ; jeton de renouvellement chiffré (Keystore Android, AES-256-GCM) dans les préférences. Deux sessions séparées : utilisatrice et équipe. |
| `Async` | Lance l'appel en arrière-plan, rend le résultat à l'écran. Erreur sans gestion particulière : message clair. Session expirée : retour à la connexion (utilisatrice ou équipe). |
| `ApiException` | `status` HTTP, `code` stable (`health_consent_required`, `checkin_exists`…), `details`. Les écrans testent le `code`, jamais le texte. |
| `CatalogSync` | Remplace la copie hors ligne SQLite (fiches validées, annuaire, modules) en une transaction ; HTTP 304 si rien n'a changé. Appelé au démarrage et au retour du réseau (`ChifaaApp`). |

Format des erreurs de l'API : `{ "error": "<code>", "message": "…", "details": { … } }`.
Codes HTTP : 400 saisie invalide, 401 jeton absent ou expiré, 403 droit ou consentement manquant, 404 introuvable (ou pas à vous), 409 conflit d'état, 423 compte bloqué, 429 trop de demandes de code.

---

## 1. Application de l'utilisatrice (jeton utilisatrice)

| DAO · méthode | Route | Règle appliquée par le serveur |
|---|---|---|
| `AccountDao.requestCode(tél, but)` | `POST /auth/otp` | 6 chiffres, 5 min, 3 essais, un code toutes les 30 s ; « signup » refusé si le numéro a un compte, « login » s'il n'en a pas |
| `AccountDao.signup(données, défi, code)` | `POST /auth/signup` | Âge ≥ 18 confirmé, consentement service obligatoire. Une transaction : `users`, `identities` (téléphone et prénom chiffrés, empreinte HMAC), `consents` |
| `AccountDao.login(défi, code)` · `logout()` | `POST /auth/login` · `POST /auth/logout` | Jetons d'accès (15 min) et de renouvellement (30 j, rotation) |
| `AccountDao.getProfile()` · `updateProfile(…)` | `GET /me` · `PATCH /me/profile` | Listes fermées ; prénom chiffré, effacé si vide |
| `MyDataDao.getConsents()` · `giveConsent(f)` · `withdrawConsent(id)` | `GET /me/consents` · `POST /me/consents` · `POST /me/consents/{id}/withdraw` | Un nouvel accord = nouvel enregistrement ; retrait = statut Withdrawn + date (preuve) ; le consentement service ne se retire pas seul |
| `MyDataDao.getRequests()` · `requestDeletion()` · `requestRectification(texte)` | `GET /me/requests` · `POST /me/requests` | Pas de deuxième suppression en cours ; correction 10 à 300 caractères |
| `DataExporter.exportJson()` · `exportCsv()` | `GET /me/export?format=` | Données de santé seulement avec consentement ; l'export est enregistré comme demande d'accès close |
| `HealthDao.getProfile()` · `saveProfile(p)` | `GET /me/health` · `PUT /me/health/profile` | **Consentement santé « Donné » exigé sur toute la rubrique** (403 `health_consent_required`) |
| `HealthDao.addCheckin` · `getCheckins` · `getCheckinOn` · `getCheckinsSince` · `deleteCheckin` | `POST/GET /me/health/checkins` · `DELETE /me/health/checkins/{id}` | Un bilan par date (409 `checkin_exists`) ; date ni future ni de plus d'un an ; humeur 1–5, intensité 1–3 |
| `AppointmentDao.next` · `upcoming` · `all` · `add` · `delete` | `GET/POST /me/health/appointments` · `DELETE …/{id}` | Consentement santé ; propriétaire seulement |
| `JournalDao.list` · `add` · `delete` | `GET/POST /me/journal` · `DELETE /me/journal/{id}` | Texte chiffré par le serveur, lisible par l'utilisatrice seule |
| `ChatDao.createSession` · `endSession` · `getSessions` · `getMessages` | `POST /me/chat/sessions` · `POST …/{id}/end` · `GET /me/chat/sessions` · `GET …/{id}/messages` | Conversations de l'utilisatrice seulement (404 sinon) |
| `ChatDao.ask(session, texte)` | `POST /me/chat/sessions/{id}/messages` | **Analyse côté serveur** : détresse (liste de `CompanionKeywords`) → alerte de sécurité dans la même transaction ; posologie et diagnostic refusés ; sinon fiche validée la plus proche |
| `ChatDao.addReply(réponse, délai)` · `setFeedback(id, note)` | `POST …/{id}/replies` · `PUT /me/chat/messages/{id}/feedback` | Note de 1 à 5 sur une réponse du compagnon |
| `GameDao.startAttempt` · `savePreScore` · `complete` · `getAllProgress` | `POST /me/game/attempts` · `PUT …/{id}/pre-score` · `PUT …/{id}/complete` · `GET /me/game/progress` | Module désactivé refusé (409) ; scores 0–100 |
| `SurveyDao.hasSurveyConsent` · `getAnswerDate` · `save` | `GET /me/survey` · `POST /me/survey` | **Consentement enquête exigé** (403) ; une réponse par vague ; « Autre » exige un commentaire |
| `CatalogSync.sync()` | `GET /catalog/sync` | Seulement les fiches « Clinically approved » non expirées, l'annuaire et les modules |
| `KbDao`, `DirectoryDao` | (copie locale SQLite) | Lecture hors ligne ; aucune donnée personnelle |

## 2. Back-office (jeton équipe, rôle relu en base à chaque requête)

| DAO · méthode | Route | Droit (rôles) |
|---|---|---|
| `StaffDao.setupNeeded` · `setupAdmin` | `GET/POST /auth/staff/setup` | Seulement tant qu'aucun administrateur actif n'existe |
| `StaffDao.login` · `verifyMfa` · `logout` | `POST /auth/staff/login` · `POST /auth/staff/mfa` · `POST /auth/logout` | bcrypt ; 5 échecs → 5 min de blocage ; double authentification ; session fermée après 15 min d'inactivité ; connexion journalisée |
| `StaffDao.me` | `GET /admin/me` | Tout membre actif |
| `StaffDao.changePassword` | `POST /admin/me/password` | Tout membre actif, pour **son** compte ; mot de passe actuel exigé ; autres sessions fermées |
| `StaffDao.home` · `markNotificationsRead` | `GET /admin/home` · `POST /admin/notifications/read` | Tout membre actif ; chiffres, rappels et notifications de **son** rôle ; indicateurs B7 seulement avec `seeStats` |
| `StaffDao.list` · `create` · `setActive` | `GET/POST /admin/staff` · `PATCH /admin/staff/{id}` | `manageAccounts` (Admin) ; pas de suppression ; on ne se désactive pas soi-même ; l'administrateur ne change pas le mot de passe d'un collègue |
| `KbAdminDao.list` · `get` · `getWithPrevious` | `GET /admin/kb` · `GET /admin/kb/{id}` | `seeContent` (Relecteur clinique, Équipe contenu) |
| `KbAdminDao.createDraft` · `updateDraft` · `createNewVersion` | `POST /admin/kb` · `PUT /admin/kb/{id}` · `POST …/{id}/new-version` | `editContent` (Équipe contenu) ; notifie le relecteur clinique ; une fiche validée ne se modifie pas |
| `KbAdminDao.approve` · `retire` | `POST …/{id}/approve` · `POST …/{id}/retire` | `reviewContent` (Relecteur clinique) ; notifie l'équipe contenu ; relecteur = membre connecté ; nouvelle revue ≤ 3 ans |
| `SafetyDao.list` · `get` · `referents` | `GET /admin/safety` · `GET /admin/safety/{id}` · `GET /admin/safety/referents` | `handleSafety` (Référent sécurité) ; seul le message déclencheur est montré ; consultation journalisée |
| `SafetyDao.assign` · `changeStatus` · `resolve` · `updateOutcome` | `POST …/{id}/assign` · `…/status` · `…/resolve` · `PUT …/{id}/outcome` | Cycle Ouverte → En cours → Résolue → Close ; orientation : service et suite obligatoires |
| `DirectoryAdminDao.list` · `create` · `update` · `verify` | `GET/POST /admin/organisations` · `PUT …/{id}` · `POST …/{id}/verify` | `manageDirectory` (Équipe contenu) ; vérification de moins de 12 mois |
| `RequestAdminDao.list` · `get` · `takeCharge` · `close` · `executeDeletion` | `GET /admin/requests` · `GET …/{id}` · `POST …/{id}/take` · `…/close` · `…/execute-deletion` | `handleRequests` (Responsable des données) ; suppression en cascade, preuves gardées sans lien |
| `AccessLogDao.list` | `GET /admin/access-log` | `seeAccessLog` (Responsable des données) ; lecture seule |
| `DashboardDao.load` | `GET /admin/dashboard` | `seeStats` (Responsable des données, Admin) ; **masquage des groupes < 5 fait par le serveur** |
| `BackofficeDataDao.answers` · `review` | `GET /admin/answers` · `PUT /admin/answers/{id}/review` | `reviewAnswers` (Relecteur clinique) ; sans identité |
| `BackofficeDataDao.modules` · `setModuleActive` | `GET /admin/game/modules` · `PATCH …/{id}` | `manageGame` (Équipe contenu) |
| `BackofficeDataDao.consentRegister` | `GET /admin/consents/register` | `seeConsents` (Responsable des données) ; effectifs seulement |
| `BackofficeDataDao.lookup(préfixe, motif)` | `POST /admin/identities/lookup` | `seeIdentities` (**Responsable des données seul**) ; motif obligatoire ; journalisé avant le déchiffrement |
| `BackofficeDataDao.datasetCounts` | `GET /admin/dataset` | `manageAccounts` (Admin) |

Le journal d'accès (`access_log`) est écrit **par le serveur** pour chaque consultation ou modification sensible : l'appli n'y écrit jamais.
