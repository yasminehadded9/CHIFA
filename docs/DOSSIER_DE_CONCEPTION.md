# Dossier de conception CHIFAA

Ce dossier reprend les livrables de conception du cahier des charges (objectifs 1 à 4) : cas d'utilisation, MCD, MLD, script SQL et choix d'architecture. Les diagrammes sont écrits en **Mermaid**, que GitHub et Android Studio (aperçu Markdown) affichent directement. On peut aussi les coller dans mermaid.live pour les exporter en image dans le rapport.

## 1. Acteurs

| Acteur | Qui | Accès |
|---|---|---|
| Utilisatrice | Femme de 18 ans ou plus, patiente ou survivante | Application mobile : ses propres données seulement |
| Responsable des données | Membre de l'équipe CHIFAA | Back-office : demandes, journal d'accès, tableau de bord, consentements, identités |
| Relecteur clinique | Médecin ou clinicien partenaire | Back-office : validation des fiches, évaluation des réponses |
| Référent sécurité | Membre formé de l'équipe | Back-office : file des événements de sécurité |
| Équipe contenu | Membre de l'équipe | Back-office : annuaire, modules du jeu, brouillons de fiches |
| Administrateur | Ajout du projet | Comptes de l'équipe, jeu de données fictif, supervision par les indicateurs agrégés (B7). Aucun contenu, alerte, demande, journal ni identité : chaque contenu reste à son rôle propriétaire |
| Système (compagnon) | Analyse des messages par le serveur (`server/src/lib/companion.js`) | Crée les alertes de sécurité en cas de détresse |

## 2. Cas d'utilisation

```mermaid
flowchart LR
    U([Utilisatrice])
    DS([Responsable<br/>des données])
    CR([Relecteur<br/>clinique])
    SR([Référent<br/>sécurité])
    CT([Équipe<br/>contenu])
    AD([Administrateur])

    subgraph APP[Application mobile]
        M1[M1 S'inscrire et consentir]
        M1b[Se connecter par code SMS simulé]
        M2[M2 Gérer son profil]
        M3[M3 Tenir son Espace santé<br/>parcours, bilans, rendez-vous]
        M4[M4 Lire des fiches validées]
        M5[M5 Parler au compagnon]
        M5d[Recevoir de l'aide en cas de détresse]
        M6[M6 Trouver un service]
        M7[M7 Gérer ses données<br/>retrait, export, suppression]
        M8[M8 Jouer au jeu éducatif]
        M9[M9 Répondre à l'enquête]
        BE[Bien-être et résumé PDF]
    end

    subgraph BO[Back-office]
        B1[B1 Gérer les comptes]
        B2[B2 Rédiger / valider les fiches]
        EV[Évaluer les réponses du compagnon]
        B3[B3 Traiter les alertes]
        B4[B4 Gérer l'annuaire]
        GM[Gérer les modules du jeu]
        B5[B5 Traiter les demandes]
        B6[B6 Consulter le journal d'accès]
        B7[B7 Tableau de bord agrégé]
        RC[Consulter le registre des consentements]
        ID[Consulter une identité<br/>motif obligatoire]
        DD[Suivre le jeu de données fictif]
        PR[Modifier son propre profil<br/>et son mot de passe]
        NT[Recevoir les notifications<br/>de son rôle]
    end

    U --- M1 & M1b & M2 & M3 & M4 & M5 & M6 & M7 & M8 & M9 & BE
    M5 -. include .-> M5d
    M5d -. crée .-> B3
    M7 -. crée .-> B5
    AD --- B1 & DD & B7
    CT --- B2 & B4 & GM
    CR --- B2 & EV
    SR --- B3
    DS --- B5 & B6 & B7 & RC & ID
    AD & DS & CR & SR & CT --- PR & NT
    B2 -. notifie .-> NT
    B3 -. notifie .-> NT
    B5 -. notifie .-> NT
```

Cas détaillés (scénario nominal et exceptions) pour les trois parcours testés :

**CU1 — S'inscrire (M1).** *Acteur* : utilisatrice. *Précondition* : aucun compte pour ce numéro.
1. Elle confirme avoir 18 ans ou plus. *Exception* : moins de 18 ans → inscription bloquée, message d'orientation.
2. Elle lit et accepte trois consentements séparés : service, données de santé, enquête. Chacun est enregistré avec sa version, sa date et son mode de recueil.
3. Elle choisit sa tranche d'âge, son gouvernorat (24) et sa langue.
4. Elle saisit son téléphone et le code reçu (SMS simulé). *Exceptions* : numéro invalide ou déjà inscrit, code faux ou expiré.
5. Le système crée le pseudonyme (UUID), chiffre le téléphone dans `identities` et ouvre le tableau de bord.

**CU2 — Remplir un bilan (M3).** *Précondition* : consentement santé « Donné ».
1. Depuis la carte « Aujourd'hui », elle ouvre le bilan du jour.
2. Elle choisit son humeur (obligatoire) et l'intensité de chaque effet (0 à 3).
3. Le système enregistre le bilan (un seul par jour) et met à jour la carte et le graphique. *Exception* : sans consentement santé, l'Espace santé reste fermé et un lien mène à « Gérer mes consentements ».

**CU3 — Conversation avec détresse (M5 → B3).**
1. Elle écrit au compagnon.
2. Le système détecte un signal de détresse (liste de mots provisoire, **à remplacer par celle fournie par l'encadrant**).
3. Il affiche aussitôt une carte d'aide : ressources de l'équipe CHIFAA (aucun numéro inventé) et un accès aux services de soutien psychologique.
4. Il crée un événement de sécurité « Open », visible par le référent sécurité, qui l'attribue, le traite et le clôt avec l'action menée.

## 3. Modèle conceptuel (MCD)

Entités et associations, avec les cardinalités côté parent et côté enfant. Les 5 tables d'association du catalogue (choix multiples) apparaissent comme des entités faibles. Les **3 extensions** sont en fin de liste.

```mermaid
erDiagram
    users ||--|| identities : "identifiée par"
    users |o--o{ consents : "donne"
    users ||--o| health_profiles : "déclare"
    health_profiles ||--o{ health_profile_treatments : "liste"
    users ||--o{ health_checkins : "remplit"
    health_checkins ||--o{ checkin_side_effects : "détaille"
    staff |o--o{ kb_items : "valide"
    kb_items |o--o{ kb_items : "remplace"
    organisations ||--o{ organisation_languages : "parle"
    users ||--o{ chat_sessions : "ouvre"
    chat_sessions ||--o{ messages : "contient"
    kb_items |o--o{ messages : "cite"
    users |o--o{ safety_events : "concerne"
    chat_sessions |o--o{ safety_events : "naît de"
    staff |o--o{ safety_events : "traite"
    organisations |o--o{ safety_events : "oriente vers"
    users ||--o{ game_attempts : "joue"
    game_modules ||--o{ game_attempts : "porte sur"
    users ||--o{ survey_responses : "répond"
    consents ||--o{ survey_responses : "autorisée par"
    survey_responses ||--o{ survey_unmet_needs : "liste"
    survey_responses ||--o{ survey_support_sources : "liste"
    users |o--o{ data_requests : "dépose"
    staff |o--o{ data_requests : "traite"
    staff ||--o{ access_log : "trace"
    users ||--o{ appointments : "planifie"
    users ||--o{ journal_entries : "écrit"
    messages ||--o| answer_reviews : "évalue"
    staff ||--o{ answer_reviews : "rédige"
```

Lecture des symboles : `||` exactement un, `|o` zéro ou un, `o{` zéro ou plusieurs. Ainsi, `users |o--o{ consents` signifie : un consentement est lié à **zéro ou une** utilisatrice (zéro après la suppression du compte, gardé comme preuve), et une utilisatrice a zéro ou plusieurs consentements.

## 4. Modèle logique (MLD)

Notation : <u>clé primaire</u>, `#` clé étrangère. Les types, contraintes et descriptions sont dans `DICTIONNAIRE_DE_DONNEES.md`. Le script complet est dans `server/db/schema.sql` (PostgreSQL).

- **users** (<u>user_pid</u>, age_band, governorate, preferred_language, access_channel, age_confirmed_18plus, registration_date, last_active_date)
- **identities** (<u>identity_record_id</u>, user_pid #, phone_number_enc, phone_hash, display_name_enc, created_at)
- **consents** (<u>consent_id</u>, user_pid #, consent_purpose, consent_version, consent_status, given_at, withdrawn_at, capture_method)
- **health_profiles** (<u>user_pid</u> #, cancer_type, care_phase, diagnosis_period_band, diagnosis_year, facility_type, fertility_info_interest, health_consent_version, updated_at)
- **health_profile_treatments** (<u>user_pid</u> #, <u>treatment_type</u>)
- **health_checkins** (<u>checkin_id</u>, user_pid #, checkin_date, mood)
- **checkin_side_effects** (<u>checkin_id</u> #, <u>side_effect</u>, intensity)
- **staff** (<u>staff_id</u>, login, password_hash, role, mfa_enabled, active, created_at)
- **kb_items** (<u>content_id</u>, clinical_reviewer #, superseded_by #, title, topic, content_text, language, source_type, source_reference, evidence_level, local_applicability, content_version, approval_status, review_date, expiry_date, is_fictional)
- **organisations** (<u>org_id</u>, org_name, service_type, governorate, contact_phone, address, cost, verified_date, verification_method)
- **organisation_languages** (<u>org_id</u> #, <u>language</u>)
- **chat_sessions** (<u>session_id</u>, user_pid #, channel, started_at, ended_at)
- **messages** (<u>message_id</u>, session_id #, content_id #, sender_role, message_timestamp, message_text, detected_language, topic_tag, distress_flag, rephrase_flag, error_flag, response_latency_ms, kb_version, user_feedback)
- **safety_events** (<u>event_id</u>, user_pid #, session_id #, reviewer_id #, org_id #, trigger_type, severity, action_taken, event_status, flagged_at, resolved_at, referral_outcome)
- **game_modules** (<u>module_id</u>, title, topic, active)
- **game_attempts** (<u>attempt_id</u>, user_pid #, module_id #, attempt_number, pre_score, quiz_score, completion_status, completed_at)
- **survey_responses** (<u>response_id</u>, user_pid #, consent_id #, survey_wave, survey_date, time_since_diagnosis_band, quality_of_life_score, chifaa_satisfaction, open_comments)
- **survey_unmet_needs** (<u>response_id</u> #, <u>need</u>)
- **survey_support_sources** (<u>response_id</u> #, <u>source</u>)
- **data_requests** (<u>request_id</u>, user_pid #, handled_by #, record_type, received_at, closed_at, outcome, inpdp_notified)
- **access_log** (<u>log_id</u>, staff_id #, table_name, record_ref, action, purpose, accessed_at)
- **appointments** (<u>appointment_id</u>, user_pid #, appointment_at, label, created_at)
- **journal_entries** (<u>entry_id</u>, user_pid #, entry_date, mood, entry_text_enc, created_at)
- **answer_reviews** (<u>message_id</u> #, reviewer_id #, verdict, comment, reviewed_at)
- **auth_refresh_tokens** (<u>token_hash</u>, user_pid #, staff_id #, subject_type, expires_at, revoked, created_at) — extension technique : sessions à durée limitée

**Règles à la suppression du parent** : 31 clés étrangères (25 du catalogue + 6 des extensions).
- **CASCADE** pour les données personnelles : elles partent avec le compte.
- **SET NULL** pour les preuves (consentements, alertes, demandes) : elles restent sans lien vers la personne.
- **RESTRICT** vers `staff` et `game_modules` : on ne supprime pas un référentiel encore cité.

Le tableau complet est dans `DICTIONNAIRE_DE_DONNEES.md`.

**Types PostgreSQL** (section 5.1) : `UUID` pour les pseudonymes et identifiants techniques, `DATE` et `TIMESTAMPTZ` pour les dates, `BOOLEAN`, `BYTEA` pour les champs chiffrés, `NUMERIC(5,2)` pour les scores, `SMALLINT` pour les petites échelles. Les identifiants lisibles (`CS-#####`, `REQ-###`) viennent de séquences.

## 5. Architecture

```mermaid
flowchart LR
    subgraph Téléphone Android
        UI[Écrans<br/>activities/, backoffice/]
        DAO[DAO<br/>appels à l'API]
        NET[ApiClient<br/>HTTPS, certificat épinglé,<br/>jetons, renouvellement]
        CACHE[(SQLite<br/>copie hors ligne :<br/>fiches, annuaire, modules)]
        KS[Android Keystore<br/>jeton de renouvellement chiffré]
        UI --> DAO --> NET
        UI --> CACHE
        NET --> KS
    end
    subgraph Serveur Docker
        API[API REST Node.js / Express<br/>jetons JWT 15 min, rôles relus en base,<br/>consentement, journal d'accès,<br/>compagnon, masquage < 5]
        PG[(PostgreSQL 16<br/>27 tables, CHECK, FK,<br/>5 déclencheurs, 19 index)]
        API --> PG
    end
    NET -- "HTTPS (TLS 1.2+)" --> API
    API -- "/catalog/sync (fiches validées, annuaire, modules)" --> CACHE
```

**Choix**
1. **PostgreSQL** est la base centrale, comme le demande la section 5 : une seule base pour les utilisatrices et pour l'équipe (back-office), avec les types, contraintes et règles de suppression du catalogue.
2. **L'API est le seul chemin vers les données.** Toutes les règles qui protègent les personnes sont dans le serveur : un écran peut être contourné, pas l'API. Chaque route déclare le droit nécessaire ; le rôle et l'état actif du compte sont relus en base à chaque requête.
3. **SQLite reste sur le téléphone, mais seulement comme copie hors ligne** des contenus publics (fiches validées non expirées, annuaire, modules du jeu). C'est la réponse à « connexion faible » (section 6) : la bibliothèque et l'annuaire marchent sans réseau. La copie est remplacée en une transaction au démarrage et au retour du réseau ; un code de version évite de retélécharger ce qui n'a pas changé (HTTP 304).
4. **Node.js / Express** : léger, lancé avec l'appli par une seule commande (`docker compose up`), testé avec `node:test`. Le compagnon y est porté à l'identique (mêmes listes de mots que `CompanionKeywords`, vérifié par un test).
5. **Aucun secret dans le dépôt** : mot de passe de la base, clés de chiffrement, clé des jetons et certificat HTTPS sont créés au premier lancement dans un volume Docker. Seul le certificat public est copié dans l'appli.

**Ce qui reste simulé** : l'envoi des SMS (code de connexion et double authentification de l'équipe). Le serveur génère et vérifie le code ; il le renvoie dans la réponse pour que l'appli l'affiche dans un « SMS simulé ». Pour un déploiement réel, il suffirait d'appeler un fournisseur de SMS à cet endroit et de ne plus renvoyer le code (`SIMULATED_SMS=false`).

**Sessions**
- Connexion : code SMS (utilisatrice) ou mot de passe + code (équipe). Le serveur renvoie un jeton d'accès JWT (15 minutes) et un jeton de renouvellement aléatoire, dont seule l'empreinte SHA-256 est en base. Chaque renouvellement remplace le jeton (rotation).
- Équipe : la session se ferme après 15 minutes sans requête. Utilisatrice : 30 jours.
- Déconnexion, désactivation d'un membre ou suppression d'un compte : les sessions concernées sont fermées immédiatement.

## 6. Exigences non fonctionnelles (section 6) : correspondance

| Exigence | Réalisation |
|---|---|
| HTTPS entre l'application et l'API | HTTPS uniquement (TLS 1.2+, HSTS) ; HTTP refusé par l'appli (`network_security_config`) ; certificat du serveur épinglé |
| Mots de passe hachés (bcrypt ou Argon2) | **bcrypt** (coût 10) côté serveur ; 5 échecs → blocage 5 min (HTTP 423) |
| Téléphone chiffré dans `identities` | AES-256-GCM côté serveur (clé hors du dépôt) ; recherche par empreinte HMAC-SHA256 ; jamais dans le profil ; déchiffré seulement pour l'export de ses propres données et pour le responsable des données (motif obligatoire, consultation journalisée avant le déchiffrement) |
| Jetons à durée limitée | JWT de 15 min + renouvellement avec rotation ; session d'équipe fermée après 15 min d'inactivité ; double authentification (simulée) pour l'équipe |
| Contrôle des droits pour chaque requête | middleware `requireStaff(droit)` sur chaque route ; matrice unique `rights.js` (13 droits × 5 rôles), testée exhaustivement |
| Consentement | `requireHealth` / `requireSurvey` dans l'API : HTTP 403 sans consentement « Donné » ; retrait conservé comme preuve |
| Verrouillage par code ou biométrie (option) | Non réalisé (optionnel) |
| Aucune donnée de santé dans les notifications | L'application n'envoie aucune notification |
| Français et arabe, droite à gauche, aucun texte en dur | `values/` et `values-ar/` (mêmes clés, vérifié par test) ; `supportsRtl` |
| Taille de texte réglable | Profil › Taille du texte (3 niveaux, tous les écrans) |
| Contrastes, lecteurs d'écran | Palette contrastée ; `contentDescription` sur les icônes, visages d'humeur et graphique |
| Hors ligne puis synchronisation | Fiches, annuaire et jeu lisibles sans réseau (copie SQLite), synchronisés au retour du réseau (`ChifaaApp`, `CatalogSync`) ; les actions personnelles demandent le réseau et affichent un message clair sinon |
| Android obligatoire, iOS bonus | Android 8.0+ ; iOS non réalisé |
| Tests unitaires sur l'API (consentement, droits) | 59 tests `node:test` sur l'API (`server/test`) ; 97 tests JVM dans l'appli |
| Tests d'interface sur 3 parcours | `Parcours1InscriptionTest`, `Parcours2BilanTest`, `Parcours3DetresseTest` (Espresso, contre le vrai serveur) |
| README, documentation de l'API, dictionnaire | `README.md`, `server/openapi.yaml` (OpenAPI 3), `DICTIONNAIRE_DE_DONNEES.md` |
| Aucune clé secrète ni mot de passe dans le dépôt | secrets créés au premier lancement (volume Docker ou `server/secrets/`, ignoré par Git) |

## 7. Points en attente de l'équipe CHIFAA

- **Numéros d'aide et d'urgence** : les textes `chat_distress_resource` et `chat_distress_emergency` sont à remplir par l'équipe CHIFAA (aucun numéro inventé).
- Quatre listes du catalogue non détaillées dans le cahier (AT-007, AT-073, AT-022, AT-044) : des valeurs provisoires sont dans `AppConstants` et `server/src/lib/constants.js`.
- Envoi réel des SMS : hors périmètre (simulé).
