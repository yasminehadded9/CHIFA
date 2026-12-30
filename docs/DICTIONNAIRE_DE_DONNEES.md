# Dictionnaire des données CHIFAA

Base centrale **PostgreSQL 16**, derrière l'API. Ce dictionnaire décrit le schéma `server/db/schema.sql` ; types, clés et contraintes sont relevés dans la base elle-même (catalogue PostgreSQL), ils sont donc exactement ceux qui s'appliquent.

Le téléphone garde en plus une **copie hors ligne** SQLite (4 tables : `kb_items`, `organisations`, `organisation_languages`, `game_modules`), sans aucune donnée personnelle : voir `schema_chifaa_sqlite.sql`.

## Lecture

- **28 tables** : les **21 tables du catalogue** (16 principales et 5 d'association, section 5.1 du cahier des charges), plus **7 tables d'extension** signalées « Extension » : rendez-vous, journal de bien-être, évaluation des réponses, jetons de renouvellement (sessions), notifications de l'équipe et leur lecture, numéros d'aide.
- **Noms de colonnes** : ce sont ceux du catalogue. Seuls les écarts suivants sont voulus :

| Catalogue | Base CHIFAA | Raison |
|---|---|---|
| `identities.phone_number` | `phone_number_enc` (BYTEA) + `phone_hash` | Téléphone chiffré en AES-256-GCM par le serveur (clé hors du dépôt). L'empreinte HMAC-SHA256 (clé secrète) sert à retrouver le compte à la connexion sans rien déchiffrer. |
| `identities.display_name` | `display_name_enc` (BYTEA) | Prénom chiffré lui aussi. |
| `health_profiles.treatment_types` | table `health_profile_treatments` | Choix multiple : table d'association à clé composée (voir plus bas). |
| `health_checkins.side_effects_reported` | table `checkin_side_effects` | Idem. |
| `survey_responses.unmet_needs`, `support_sources` | tables `survey_unmet_needs`, `survey_support_sources` | Idem. |
| `organisations.service_languages` | table `organisation_languages` | Idem. |
| — | `staff.login`, `staff.mfa_enabled`, `staff.created_at` | Connexion au back-office (la table `staff` est un ajout du projet prévu par le cahier). |
| — | `kb_items.is_fictional` | Affiche la mention « Contenu fictif – non validé » (section 7). |
| — | `kb_items.updated_at`, `organisations.updated_at` | Version du catalogue envoyé à la copie hors ligne (déclencheur). |
| — | `game_modules.active` | L'équipe contenu peut retirer un module du jeu sans perdre les parties jouées. |
| — | `health_checkins.mood`, `checkin_side_effects.intensity` | **Extension** : humeur 1–5 et intensité 1–3. |

- **Types** (section 5.1) : `UUID` pour les pseudonymes et les identifiants techniques, `DATE` et `TIMESTAMPTZ` (UTC) pour les dates, `BOOLEAN`, `BYTEA` pour les champs chiffrés, `NUMERIC(5,2)` pour les scores, `SMALLINT` pour les petites échelles. Les identifiants lisibles (`CS-#####`, `REQ-###`, `KB-####`, `ORG-###`) viennent de séquences.
- **Listes fermées** : les valeurs autorisées sont les mêmes dans les CHECK ci-dessous, dans l'API (`server/src/lib/constants.js`) et dans l'appli (`AppConstants.java`).
- **Choix multiples en tables d'association** : la clé primaire composée (parent, valeur) interdit les doublons, chaque valeur passe par un CHECK, et les statistiques se font par un simple `GROUP BY`.
- **Clés étrangères** : 31 (25 du catalogue + 6 des extensions). La règle à la suppression du parent est indiquée entre parenthèses.

## Règles de protection transversales

| Règle (cahier des charges) | Où elle est appliquée |
|---|---|
| `user_pid` est la seule clé de liaison ; téléphone et nom seulement dans `identities` | Schéma : aucune autre table n'a de colonne identifiante ; l'API ne renvoie jamais le téléphone, sauf au responsable des données (motif obligatoire, journalisé) et à l'utilisatrice dans l'export de ses propres données |
| Aucune lecture de `health_*` sans consentement santé « Donné » | API : `requireHealth` sur toutes les routes de l'Espace santé (HTTP 403), testé dans `server/test/consent.test.js` |
| Suppression du compte : cascade, sauf preuves | `ON DELETE CASCADE` sur les données personnelles, `SET NULL` sur `consents`, `safety_events`, `data_requests` |
| `access_log` en ajout seul | Déclencheurs `trg_access_log_no_update` (UPDATE, DELETE) et `trg_access_log_no_truncate` |
| Personnel jamais supprimé | Déclencheur `trg_staff_no_delete` (désactivation par `active = FALSE`) ; `RESTRICT` sur les clés vers `staff` |
| Dates en UTC | `TIMESTAMPTZ` ; la connexion du serveur est en `TimeZone=UTC` |

## Tables

### `users` — Profil pseudonyme

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Faible (pseudonyme) |
| Suppression | Suppression du compte : ligne supprimée, cascade vers les tables personnelles. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `user_pid` | UUID | PK | oui | défaut gen_random_uuid() | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `age_band` | VARCHAR(10) |  | oui | age_band IN ('18–29', '30–39', '40–49', '50–59', '60+') | Tranche d'âge |
| `governorate` | CHAR(5) |  | oui | governorate IN ('TN-11', 'TN-12', 'TN-13', 'TN-14', 'TN-21', 'TN-22', 'TN-23', 'TN-31', 'TN-32', 'TN-33', 'TN-34', 'TN-41', 'TN-42', 'TN-43', 'TN-51', 'TN-52', 'TN-53', 'TN-61', 'TN-71', 'TN-72', 'TN-73', 'TN-81', 'TN-82', 'TN-83') | Gouvernorat (code ISO 3166-2:TN) |
| `preferred_language` | VARCHAR(10) |  | oui | preferred_language IN ('Darija', 'French', 'MSA', 'Mixed') | Langue préférée |
| `access_channel` | VARCHAR(10) |  | non | access_channel IN ('App', 'Web', 'WhatsApp', 'Voice') | Canal d'accès |
| `age_confirmed_18plus` | BOOLEAN |  | oui | age_confirmed_18plus = true | Âge ≥ 18 ans confirmé (toujours vrai) |
| `registration_date` | DATE |  | oui | défaut CURRENT_DATE | Date d'inscription (UTC) |
| `last_active_date` | DATE |  | non |  | Dernière activité (UTC) |

Contraintes de table : `CHECK (last_active_date >= registration_date)`

### `identities` — Données directement identifiantes, chiffrées

| | |
|---|---|
| Origine | Catalogue (colonnes adaptées) |
| Sensibilité | **Très élevée** : seul endroit du téléphone et du prénom (chiffrés) (chiffrés) (chiffrés) |
| Suppression | CASCADE avec users. Lecture réservée au responsable des données, motif obligatoire, journalisée. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `identity_record_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de l'enregistrement |
| `user_pid` | UUID | FK → users.user_pid (CASCADE), UNIQUE | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `phone_number_enc` | BYTEA |  | oui |  | Téléphone chiffré AES-256-GCM avec la clé du serveur (catalogue : phone_number) |
| `phone_hash` | CHAR(64) | UNIQUE | oui |  | HMAC-SHA256 du téléphone normalisé (clé secrète du serveur), pour retrouver le compte sans rien déchiffrer |
| `display_name_enc` | BYTEA |  | non |  | Prénom facultatif, chiffré AES-256-GCM |
| `created_at` | TIMESTAMPTZ |  | oui | défaut now() | Date de création (UTC, ISO 8601) |

### `consents` — Registre des consentements, une ligne par finalité

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Moyenne (preuve) |
| Suppression | SET NULL : conservé comme preuve, sans lien vers la personne. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `consent_id` | VARCHAR(8) | PK | oui | consent_id ~ '^CS-[0-9]{5}$'; défaut ('CS-' \|\| lpad((nextval('consent_number_seq'::regclass)), 5, '0')) | Identifiant CS-00001 |
| `user_pid` | UUID | FK → users.user_pid (SET NULL) | non |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `consent_purpose` | VARCHAR(25) |  | oui | consent_purpose IN ('Service use', 'Health data', 'AI training reuse', 'Research interview', 'Survey', 'Usability test', 'Recording') | Finalité |
| `consent_version` | VARCHAR(10) |  | oui | consent_version ~ '^v[0-9]+\.[0-9]+$' | Version du texte accepté |
| `consent_status` | VARCHAR(10) |  | oui | consent_status IN ('Given', 'Withdrawn', 'Expired') | Donné / Retiré / Expiré |
| `given_at` | TIMESTAMPTZ |  | oui |  | Date d'accord (UTC) |
| `withdrawn_at` | TIMESTAMPTZ |  | non |  | Date de retrait (UTC) |
| `capture_method` | VARCHAR(20) |  | oui | capture_method IN ('In-app', 'Written form', 'Recorded verbal') | Mode de recueil |

Contraintes de table : `CHECK (withdrawn_at >= given_at)` ; `CHECK ((consent_status <> 'Withdrawn') OR (withdrawn_at IS NOT NULL))`

### `health_profiles` — Parcours de soins déclaré

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | **Élevée** (santé) |
| Suppression | CASCADE. Aucune lecture sans consentement « Données de santé » au statut Donné. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `user_pid` | UUID | FK → users.user_pid (CASCADE), PK | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `cancer_type` | VARCHAR(25) |  | non | cancer_type IN ('Breast', 'Cervical', 'Other', 'Prefer not to say') | Type de cancer déclaré |
| `care_phase` | VARCHAR(30) |  | non | care_phase IN ('Screening', 'Diagnosis', 'Pre-treatment', 'Active treatment', 'Post-treatment follow-up', 'Remission', 'Recurrence') | Étape du parcours |
| `diagnosis_period_band` | VARCHAR(10) |  | non | diagnosis_period_band IN ('<1 yr', '1–2 yrs', '3–5 yrs', '>5 yrs') | Ancienneté du diagnostic (tranche) |
| `diagnosis_year` | SMALLINT |  | non | (diagnosis_year >= 1950) AND (diagnosis_year <= 2100) | Année du diagnostic (facultative) |
| `facility_type` | VARCHAR(20) |  | non | facility_type IN ('Public hospital', 'Private clinic', 'Abroad', 'Prefer not to say') | Type d'établissement |
| `fertility_info_interest` | BOOLEAN |  | non |  | Intérêt pour l'information fertilité |
| `health_consent_version` | VARCHAR(10) |  | oui |  | Version du consentement santé au moment de la saisie |
| `updated_at` | TIMESTAMPTZ |  | oui | défaut now() | Dernière modification (UTC) |

### `health_profile_treatments` — Traitements déclarés (association, choix multiple)

| | |
|---|---|
| Origine | Catalogue (association) |
| Sensibilité | **Élevée** (santé) |
| Suppression | CASCADE avec health_profiles. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `user_pid` | UUID | FK → health_profiles.user_pid (CASCADE), PK (user_pid, treatment_type) | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `treatment_type` | VARCHAR(20) | PK (user_pid, treatment_type) | oui | treatment_type IN ('Surgery', 'Reconstruction', 'Chemotherapy', 'Radiotherapy', 'Hormone therapy', 'Targeted therapy', 'Immunotherapy', 'Prefer not to say') | Un traitement (une ligne par valeur) |

### `health_checkins` — Bilans datés (un par jour)

| | |
|---|---|
| Origine | Catalogue + extension (mood) |
| Sensibilité | **Élevée** (santé) |
| Suppression | CASCADE. Consentement santé exigé. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `checkin_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant du bilan |
| `user_pid` | UUID | FK → users.user_pid (CASCADE), UNIQUE (user_pid, checkin_date) | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `checkin_date` | DATE | UNIQUE (user_pid, checkin_date) | oui |  | Date du bilan (UTC) |
| `mood` | SMALLINT |  | non | (mood >= 1) AND (mood <= 5) | Humeur 1 (très mal) à 5 (très bien) |

### `checkin_side_effects` — Effets secondaires d'un bilan (association)

| | |
|---|---|
| Origine | Catalogue (association) + extension (intensity) |
| Sensibilité | **Élevée** (santé) |
| Suppression | CASCADE avec health_checkins. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `checkin_id` | UUID | FK → health_checkins.checkin_id (CASCADE), PK (checkin_id, side_effect) | oui |  | Identifiant du bilan |
| `side_effect` | VARCHAR(25) | PK (checkin_id, side_effect) | oui | side_effect IN ('Fatigue', 'Nausea', 'Pain', 'Hair loss', 'Lymphedema', 'Hot flashes', 'Sleep problems', 'Anxiety', 'Low mood', 'Skin changes', 'Neuropathy') | Un effet secondaire (une ligne par valeur) |
| `intensity` | SMALLINT |  | non | (intensity >= 1) AND (intensity <= 3) | Intensité 1 (léger) à 3 (fort) ; « aucun » = pas de ligne |

### `staff` — Comptes de l'équipe CHIFAA

| | |
|---|---|
| Origine | Ajout du projet (prévu par le cahier des charges) |
| Sensibilité | Moyenne (empreinte bcrypt) |
| Suppression | Jamais supprimé : désactivé (active = 0) pour garder la trace des actions. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `staff_id` | VARCHAR(10) | PK | oui | staff_id ~ '^[A-Z]{2}-[0-9]{2,}$' | Code du membre (AD-01, CR-01…) |
| `login` | VARCHAR(100) | UNIQUE | oui |  | Identifiant de connexion |
| `password_hash` | VARCHAR(255) |  | oui |  | Empreinte bcrypt (coût 10) du mot de passe |
| `role` | VARCHAR(20) |  | oui | role IN ('Data steward', 'Clinical reviewer', 'Safety reviewer', 'Content team', 'Admin') | Rôle (5 valeurs) |
| `mfa_enabled` | BOOLEAN |  | oui | défaut true | Double authentification prévue |
| `active` | BOOLEAN |  | oui | défaut true | Actif (1) ou désactivé (0) |
| `created_at` | TIMESTAMPTZ |  | oui | défaut now() | Date de création (UTC, ISO 8601) |

### `kb_items` — Fiches médicales validées

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Faible (contenu public) |
| Suppression | RESTRICT vers staff ; superseded_by SET NULL. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `content_id` | VARCHAR(7) | PK | oui | content_id ~ '^KB-[0-9]{4}$' | Identifiant de fiche KB-0001 |
| `clinical_reviewer` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | non |  | Relecteur clinique qui a validé |
| `superseded_by` | VARCHAR(7) | FK → kb_items.content_id (SET NULL) | non |  | Fiche qui remplace celle-ci |
| `title` | VARCHAR(200) |  | oui |  | Titre |
| `topic` | VARCHAR(50) |  | oui |  | Thème |
| `content_text` | TEXT |  | oui |  | Texte de la fiche |
| `language` | VARCHAR(10) |  | oui | language IN ('Darija', 'French', 'MSA') | Langue |
| `source_type` | VARCHAR(25) |  | oui | source_type IN ('Clinical guideline', 'Peer-reviewed article', 'Institutional website', 'Expert consensus', 'Patient association') | Type de source |
| `source_reference` | TEXT |  | oui |  | Référence de la source |
| `evidence_level` | VARCHAR(20) |  | non | evidence_level IN ('High', 'Moderate', 'Low', 'Expert opinion') | Niveau de preuve |
| `local_applicability` | VARCHAR(20) |  | non | local_applicability IN ('Applies', 'Needs adaptation', 'Not applicable') | Applicabilité en Tunisie |
| `content_version` | VARCHAR(10) |  | oui | content_version ~ '^v[0-9]+\.[0-9]+$' | Version vX.Y |
| `approval_status` | VARCHAR(20) |  | oui | approval_status IN ('Draft', 'Clinically approved', 'Retired'); défaut 'Draft' | Brouillon / Validée / Retirée |
| `review_date` | DATE |  | non |  | Date de validation |
| `expiry_date` | DATE |  | non |  | Date de fin de validité |
| `is_fictional` | BOOLEAN |  | oui | défaut true | 1 = « Contenu fictif – non validé » |
| `updated_at` | TIMESTAMPTZ |  | oui | défaut now() | Dernière modification (mise à jour par déclencheur) |

Contraintes de table : `CHECK ((approval_status <> 'Clinically approved') OR (review_date IS NOT NULL))` ; `CHECK (expiry_date > review_date)`

### `organisations` — Annuaire de services

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Faible (données publiques) |
| Suppression | Les numéros de services sont fournis par l'équipe CHIFAA. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `org_id` | VARCHAR(7) | PK | oui | org_id ~ '^ORG-[0-9]{3}$' | Identifiant ORG-001 |
| `org_name` | VARCHAR(200) |  | oui |  | Nom du service |
| `service_type` | VARCHAR(30) |  | oui | service_type IN ('Oncology', 'Psychological', 'Legal', 'Fertility', 'Financial', 'Peer support', 'Prostheses & wigs', 'Transport', 'CNAM assistance') | Type de service |
| `governorate` | CHAR(5) |  | oui | governorate ~ '^TN-[0-9]{2}$' | Gouvernorat (code ISO 3166-2:TN) |
| `contact_phone` | VARCHAR(20) |  | non |  | Téléphone du service (fourni par l'équipe) |
| `address` | TEXT |  | non |  | Adresse |
| `cost` | VARCHAR(20) |  | non | cost IN ('Free', 'Covered by CNAM', 'Paid', 'Unknown') | Coût |
| `verified_date` | DATE |  | oui |  | Date de vérification |
| `verification_method` | VARCHAR(25) |  | non | verification_method IN ('Phone call', 'Site visit', 'Partner confirmation') | Méthode de vérification |
| `updated_at` | TIMESTAMPTZ |  | oui | défaut now() | Dernière modification (mise à jour par déclencheur) |

### `organisation_languages` — Langues parlées par un service (association)

| | |
|---|---|
| Origine | Catalogue (association) |
| Sensibilité | Faible |
| Suppression | CASCADE avec organisations. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `org_id` | VARCHAR(7) | FK → organisations.org_id (CASCADE), PK (org_id, language) | oui |  | Identifiant ORG-001 |
| `language` | VARCHAR(10) | PK (org_id, language) | oui | language IN ('Darija', 'French', 'MSA') | Langue |

### `chat_sessions` — Conversations avec le compagnon

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Élevée (contenu libre) |
| Suppression | CASCADE. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `session_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de conversation |
| `user_pid` | UUID | FK → users.user_pid (CASCADE) | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `channel` | VARCHAR(10) |  | oui | channel IN ('App', 'Web', 'WhatsApp', 'Voice'); défaut 'App' | Canal |
| `started_at` | TIMESTAMPTZ |  | oui | défaut now() | Début (UTC) |
| `ended_at` | TIMESTAMPTZ |  | non |  | Fin (UTC) |

Contraintes de table : `CHECK (ended_at >= started_at)`

### `messages` — Messages et réponses du compagnon

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Élevée (texte libre) |
| Suppression | CASCADE avec la session ; content_id SET NULL. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `message_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant du message |
| `session_id` | UUID | FK → chat_sessions.session_id (CASCADE) | oui |  | Identifiant de conversation |
| `content_id` | VARCHAR(7) | FK → kb_items.content_id (SET NULL) | non |  | Identifiant de fiche KB-0001 |
| `sender_role` | VARCHAR(15) |  | oui | sender_role IN ('User', 'AI', 'Human reviewer') | Utilisatrice / IA / relecteur humain |
| `message_timestamp` | TIMESTAMPTZ |  | oui | défaut now() | Horodatage (UTC) |
| `message_text` | TEXT |  | oui | length(btrimmessage_text) > 0 | Texte |
| `detected_language` | VARCHAR(10) |  | non | detected_language IN ('Darija', 'French', 'MSA', 'Mixed') | Langue détectée |
| `topic_tag` | VARCHAR(50) |  | non |  | Thème détecté |
| `distress_flag` | BOOLEAN |  | oui | défaut false | 1 = signal de détresse |
| `rephrase_flag` | BOOLEAN |  | oui | défaut false | 1 = demande de reformulation |
| `error_flag` | BOOLEAN |  | oui | défaut false | 1 = erreur technique |
| `response_latency_ms` | INTEGER |  | non | response_latency_ms >= 0 | Temps de réponse (ms) |
| `kb_version` | VARCHAR(12) |  | non | kb_version ~ '^KB-[0-9]{8}$' | Version de la base de fiches |
| `user_feedback` | SMALLINT |  | non | (user_feedback >= 1) AND (user_feedback <= 5) | Note de l'utilisatrice 1 à 5 |

### `safety_events` — Événements de sécurité (détresse)

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | **Élevée** |
| Suppression | SET NULL vers users et sessions : l'alerte reste comme preuve. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `event_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de l'alerte |
| `user_pid` | UUID | FK → users.user_pid (SET NULL) | non |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `session_id` | UUID | FK → chat_sessions.session_id (SET NULL) | non |  | Identifiant de conversation |
| `reviewer_id` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | non |  | Membre de l'équipe responsable |
| `org_id` | VARCHAR(7) | FK → organisations.org_id (SET NULL) | non |  | Identifiant ORG-001 |
| `trigger_type` | VARCHAR(30) |  | oui | trigger_type IN ('Distress keyword', 'Self-harm mention', 'Medical emergency', 'Dosage request', 'Diagnosis request', 'Human requested', 'Reviewer flag') | Déclencheur |
| `severity` | VARCHAR(10) |  | oui | severity IN ('Low', 'Medium', 'High', 'Critical') | Gravité |
| `action_taken` | VARCHAR(20) |  | non | action_taken IN ('Resource shared', 'Human contacted', 'Referral', 'None needed') | Action menée |
| `event_status` | VARCHAR(12) |  | oui | event_status IN ('Open', 'In progress', 'Resolved', 'Closed'); défaut 'Open' | Statut |
| `flagged_at` | TIMESTAMPTZ |  | oui | défaut now() | Signalée le (UTC) |
| `resolved_at` | TIMESTAMPTZ |  | non |  | Résolue le (UTC) |
| `referral_outcome` | VARCHAR(10) |  | non | referral_outcome IN ('Contacted', 'Attended', 'Declined', 'Unknown', 'N/A') | Résultat de l'orientation |

Contraintes de table : `CHECK (resolved_at >= flagged_at)`

### `game_modules` — Modules du jeu éducatif

| | |
|---|---|
| Origine | Catalogue (+ active) |
| Sensibilité | Aucune |
| Suppression | RESTRICT depuis game_attempts. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `module_id` | VARCHAR(5) | PK | oui | module_id ~ '^GM-[0-9]{2}$' | Identifiant GM-01 |
| `title` | VARCHAR(200) |  | oui |  | Titre |
| `topic` | VARCHAR(50) |  | oui |  | Thème |
| `active` | BOOLEAN |  | oui | défaut true | Actif (1) ou désactivé (0) |

### `game_attempts` — Tentatives et scores du jeu

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Faible |
| Suppression | CASCADE. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `attempt_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de la tentative |
| `user_pid` | UUID | FK → users.user_pid (CASCADE), UNIQUE (user_pid, module_id, attempt_number) | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `module_id` | VARCHAR(5) | FK → game_modules.module_id (RESTRICT), UNIQUE (user_pid, module_id, attempt_number) | oui |  | Identifiant GM-01 |
| `attempt_number` | SMALLINT | UNIQUE (user_pid, module_id, attempt_number) | oui | attempt_number >= 1 | Numéro de tentative |
| `pre_score` | SMALLINT |  | non | (pre_score >= 0) AND (pre_score <= 100) | Score avant le module (0–100) |
| `quiz_score` | SMALLINT |  | non | (quiz_score >= 0) AND (quiz_score <= 100) | Score après le module (0–100) |
| `completion_status` | VARCHAR(10) |  | oui | completion_status IN ('Started', 'Completed') | Commencée / Terminée |
| `completed_at` | TIMESTAMPTZ |  | non |  | Terminée le (UTC) |

Contraintes de table : `CHECK ((completion_status <> 'Completed') OR (completed_at IS NOT NULL))`

### `survey_responses` — Réponses à l'enquête

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Moyenne |
| Suppression | CASCADE ; RESTRICT vers le consentement Enquête. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `response_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de la réponse |
| `user_pid` | UUID | FK → users.user_pid (CASCADE) | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `consent_id` | VARCHAR(8) | FK → consents.consent_id (RESTRICT) | oui |  | Identifiant CS-00001 |
| `survey_wave` | VARCHAR(5) |  | oui | survey_wave ~ '^W[0-9]+$' | Vague d'enquête |
| `survey_date` | DATE |  | oui | défaut CURRENT_DATE | Date (UTC) |
| `time_since_diagnosis_band` | VARCHAR(10) |  | non | time_since_diagnosis_band IN ('<1 yr', '1–2 yrs', '3–5 yrs', '>5 yrs') | Ancienneté du diagnostic |
| `quality_of_life_score` | NUMERIC(5,2) |  | non |  | Qualité de vie |
| `chifaa_satisfaction` | SMALLINT |  | non | (chifaa_satisfaction >= 1) AND (chifaa_satisfaction <= 5) | Satisfaction 1 à 5 |
| `open_comments` | TEXT |  | non |  | Commentaire libre |

### `survey_unmet_needs` — Besoins non couverts (association)

| | |
|---|---|
| Origine | Catalogue (association) |
| Sensibilité | Moyenne |
| Suppression | CASCADE avec survey_responses. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `response_id` | UUID | FK → survey_responses.response_id (CASCADE), PK (response_id, need) | oui |  | Identifiant de la réponse |
| `need` | VARCHAR(15) | PK (response_id, need) | oui | need IN ('Information', 'Emotional', 'Financial', 'Legal', 'Fertility', 'Practical', 'Other') | Un besoin non couvert |

### `survey_support_sources` — Sources de soutien (association)

| | |
|---|---|
| Origine | Catalogue (association) |
| Sensibilité | Moyenne |
| Suppression | CASCADE avec survey_responses. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `response_id` | UUID | FK → survey_responses.response_id (CASCADE), PK (response_id, source) | oui |  | Identifiant de la réponse |
| `source` | VARCHAR(15) | PK (response_id, source) | oui | source IN ('Family', 'Peers', 'Association', 'Clinician', 'Online', 'CHIFAA') | Une source de soutien |

### `data_requests` — Demandes (accès, suppression…) et incidents

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Moyenne (preuve) |
| Suppression | SET NULL : conservée comme preuve. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `request_id` | VARCHAR(7) | PK | oui | request_id ~ '^REQ-[0-9]{3}$'; défaut ('REQ-' \|\| lpad((nextval('request_number_seq'::regclass)), 3, '0')) | Identifiant de la demande |
| `user_pid` | UUID | FK → users.user_pid (SET NULL) | non |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `handled_by` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | non |  | Membre qui traite |
| `record_type` | VARCHAR(25) |  | oui | record_type IN ('Access request', 'Rectification', 'Deletion request', 'Consent withdrawal', 'Incident / breach') | Type de demande ou d'incident |
| `received_at` | DATE |  | oui | défaut CURRENT_DATE | Reçue le (UTC) |
| `closed_at` | DATE |  | non |  | Clôturée le (UTC) |
| `outcome` | TEXT |  | non |  | Issue |
| `inpdp_notified` | BOOLEAN |  | oui | défaut false | Notification à l'INPDP |

Contraintes de table : `CHECK (closed_at >= received_at)`

### `access_log` — Journal d'accès aux données sensibles

| | |
|---|---|
| Origine | Catalogue |
| Sensibilité | Moyenne |
| Suppression | **Ajout seul** : déclencheurs qui refusent UPDATE et DELETE. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `log_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de ligne |
| `staff_id` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | oui |  | Code du membre (AD-01, CR-01…) |
| `table_name` | VARCHAR(50) |  | oui |  | Table consultée |
| `record_ref` | VARCHAR(50) |  | oui |  | Référence (pseudonyme tronqué ou code) |
| `action` | VARCHAR(10) |  | oui | action IN ('Read', 'Export', 'Edit', 'Delete') | Lecture / Export / Modification / Suppression |
| `purpose` | VARCHAR(20) |  | oui | purpose IN ('Safety follow-up', 'Support', 'Analysis', 'Maintenance', 'Audit', 'Other') | Motif |
| `accessed_at` | TIMESTAMPTZ |  | oui | défaut now() | Date et heure (UTC) |

### `appointments` — Rendez-vous médicaux (carte « Aujourd'hui »)

| | |
|---|---|
| Origine | **Extension** |
| Sensibilité | Moyenne |
| Suppression | CASCADE. Lecture soumise au consentement santé. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `appointment_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant du rendez-vous |
| `user_pid` | UUID | FK → users.user_pid (CASCADE) | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `appointment_at` | TIMESTAMP |  | oui |  | Date et heure locale du rendez-vous |
| `label` | VARCHAR(60) |  | non |  | Libellé (60 caractères au plus) |
| `created_at` | TIMESTAMPTZ |  | oui | défaut now() | Date de création (UTC, ISO 8601) |

### `journal_entries` — Petit journal de bien-être

| | |
|---|---|
| Origine | **Extension** |
| Sensibilité | **Élevée** : texte chiffré (AES-GCM) |
| Suppression | CASCADE. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `entry_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de l'entrée |
| `user_pid` | UUID | FK → users.user_pid (CASCADE) | oui |  | Pseudonyme (UUID v4), seule clé qui relie les tables |
| `entry_date` | DATE |  | oui |  | Date de l'entrée |
| `mood` | SMALLINT |  | non | (mood >= 1) AND (mood <= 5) | Humeur 1 (très mal) à 5 (très bien) |
| `entry_text_enc` | BYTEA |  | oui |  | Texte du journal chiffré AES-256-GCM par le serveur, lisible par l'utilisatrice seule |
| `created_at` | TIMESTAMPTZ |  | oui | défaut now() | Date de création (UTC, ISO 8601) |

### `answer_reviews` — Évaluation clinique des réponses du compagnon

| | |
|---|---|
| Origine | **Extension** |
| Sensibilité | Faible (aucun identifiant de l'utilisatrice) |
| Suppression | CASCADE avec le message ; RESTRICT vers staff. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `message_id` | UUID | FK → messages.message_id (CASCADE), PK | oui |  | Identifiant du message |
| `reviewer_id` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | oui |  | Membre de l'équipe responsable |
| `verdict` | VARCHAR(20) |  | oui | verdict IN ('Appropriate', 'Needs improvement', 'Inappropriate') | Adaptée / À améliorer / Inadaptée |
| `comment` | VARCHAR(300) |  | non |  | Commentaire du relecteur (300 caractères au plus) |
| `reviewed_at` | TIMESTAMPTZ |  | oui | défaut now() | Évaluée le (UTC) |

### `auth_refresh_tokens` — Jetons de renouvellement (sessions)

| | |
|---|---|
| Origine | **Extension** technique (sessions à durée limitée, section 6) |
| Sensibilité | Élevée : seule l'empreinte SHA-256 du jeton est stockée, jamais le jeton |
| Suppression | CASCADE avec users ; RESTRICT vers staff (un membre est désactivé, pas supprimé). Session fermée : `expires_at` ramené à maintenant. |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `token_hash` | CHAR(64) | PK | oui |  | Empreinte SHA-256 du jeton de renouvellement |
| `subject_type` | VARCHAR(5) |  | oui | subject_type IN ('user', 'staff') | Compte concerné : utilisatrice ou membre de l'équipe |
| `user_pid` | UUID | FK → users.user_pid (CASCADE) | non |  | Pseudonyme de l'utilisatrice (si subject_type = user) |
| `staff_id` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | non |  | Code du membre de l'équipe (si subject_type = staff) |
| `expires_at` | TIMESTAMPTZ |  | oui |  | Fin de validité (30 jours utilisatrice ; 15 min d'inactivité pour l'équipe, prolongée à chaque requête) |
| `revoked` | BOOLEAN |  | oui | défaut false | Jeton remplacé (rotation) ou session fermée |
| `created_at` | TIMESTAMPTZ |  | oui | défaut now() | Créé le (UTC) |

Contraintes de table : `CHECK (((subject_type = 'user') AND (user_pid IS NOT NULL) AND (staff_id IS NULL)) OR ((subject_type = 'staff') AND (staff_id IS NOT NULL) AND (user_pid IS NULL)))`

### `staff_notifications` — Notifications de l'équipe

| | |
|---|---|
| Origine | **Extension** (étape 12) : prévenir le rôle qui doit agir (nouvelle fiche à relire, fiche validée ou retirée, alerte, demande) |
| Sensibilité | Faible : aucune donnée personnelle ; `detail` contient au plus le titre d'une fiche fictive, une gravité ou un type de demande |
| Suppression | RESTRICT vers staff (un membre est désactivé, pas supprimé) |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `notification_id` | UUID | PK | oui | défaut gen_random_uuid() | Identifiant de la notification |
| `target_role` | VARCHAR(20) |  | non | target_role IN ('Data steward', 'Clinical reviewer', 'Safety reviewer', 'Content team', 'Admin') | Rôle destinataire (toute l'équipe de ce rôle) |
| `target_staff` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | non |  | Membre destinataire précis (ex. référent à qui une alerte est attribuée) |
| `kind` | VARCHAR(30) |  | oui | kind IN ('kb_draft', 'kb_approved', 'kb_retired', 'safety_new', 'safety_assigned', 'request_new') | Type : kb_draft, kb_approved, kb_retired, safety_new, safety_assigned, request_new |
| `ref_id` | VARCHAR(50) |  | non |  | Référence de l'objet concerné (fiche KB-####, alerte, demande) |
| `detail` | VARCHAR(200) |  | non |  | Texte court non personnel (titre de fiche, gravité, type de demande) |
| `created_at` | TIMESTAMPTZ |  | oui | défaut now() | Créée le (UTC) |

Contraintes de table : `CHECK ((target_role IS NOT NULL) OR (target_staff IS NOT NULL))`

### `staff_notification_reads` — Lecture des notifications

| | |
|---|---|
| Origine | **Extension** (étape 12) : « lue » est propre à chaque membre |
| Sensibilité | Faible |
| Suppression | CASCADE avec la notification ; RESTRICT vers staff |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `notification_id` | UUID | FK → staff_notifications.notification_id (CASCADE), PK (notification_id, staff_id) | oui |  | Notification lue |
| `staff_id` | VARCHAR(10) | FK → staff.staff_id (RESTRICT), PK (notification_id, staff_id) | oui |  | Membre qui l'a lue |
| `read_at` | TIMESTAMPTZ |  | oui | défaut now() | Lue le (UTC) |

### `help_resources` — Numéros d'aide

| | |
|---|---|
| Origine | **Extension** : numéros affichés dans la carte de détresse et l'aide rapide, fournis par l'équipe CHIFAA (saisis par l'équipe contenu) |
| Sensibilité | Faible : numéros publics de services |
| Suppression | Ligne supprimée = consigne sans numéro dans l'appli |

| Colonne | Type | Clé | Obligatoire | Règles (CHECK, défaut) | Description |
|---|---|---|---|---|---|
| `resource_key` | VARCHAR(20) | PK | oui | resource_key IN ('emergency', 'listening_line') | Numéro concerné : emergency (urgence) ou listening_line (ligne d'écoute) |
| `phone` | VARCHAR(20) |  | oui | phone ~ '^[0-9+][0-9 ]{1,19}$' | Numéro (chiffres, espaces, « + » au début) |
| `updated_by` | VARCHAR(10) | FK → staff.staff_id (RESTRICT) | oui |  | Membre de l'équipe qui l'a saisi |
| `updated_at` | TIMESTAMPTZ |  | oui | défaut now() | Saisi le (UTC) |

## Index

- `CREATE INDEX idx_access_log_time ON access_log (accessed_at)`
- `CREATE INDEX idx_answer_reviews_rev ON answer_reviews (reviewer_id)`
- `CREATE INDEX idx_appointments_user ON appointments (user_pid, appointment_at)`
- `CREATE INDEX idx_refresh_tokens_staff ON auth_refresh_tokens (staff_id)`
- `CREATE INDEX idx_refresh_tokens_user ON auth_refresh_tokens (user_pid)`
- `CREATE INDEX idx_sessions_user ON chat_sessions (user_pid)`
- `CREATE INDEX idx_consents_user ON consents (user_pid, consent_purpose)`
- `CREATE INDEX idx_requests_user ON data_requests (user_pid)`
- `CREATE UNIQUE INDEX game_attempts_number_unique ON game_attempts (user_pid, module_id, attempt_number)`
- `CREATE INDEX idx_attempts_user ON game_attempts (user_pid, module_id)`
- `CREATE UNIQUE INDEX health_checkins_one_per_day ON health_checkins (user_pid, checkin_date)`
- `CREATE INDEX idx_checkins_user ON health_checkins (user_pid, checkin_date)`
- `CREATE INDEX idx_journal_user ON journal_entries (user_pid, entry_date)`
- `CREATE INDEX idx_kb_topic_lang ON kb_items (topic, language, approval_status)`
- `CREATE INDEX idx_messages_session ON messages (session_id, message_timestamp)`
- `CREATE INDEX idx_org_search ON organisations (governorate, service_type)`
- `CREATE INDEX idx_safety_status ON safety_events (event_status, severity)`
- `CREATE INDEX idx_notifications_role ON staff_notifications (target_role, created_at DESC)`
- `CREATE INDEX idx_notifications_staff ON staff_notifications (target_staff, created_at DESC)`

## Déclencheurs

- `trg_access_log_no_truncate` sur `access_log` : refuse le vidage de la table (TRUNCATE)
- `trg_access_log_no_update` sur `access_log` : refuse toute modification ou suppression d'une ligne du journal (ajout seul)
- `trg_kb_items_touch` sur `kb_items` : met `updated_at` à jour (version du catalogue hors ligne)
- `trg_organisations_touch` sur `organisations` : met `updated_at` à jour (version du catalogue hors ligne)
- `trg_staff_no_delete` sur `staff` : un compte de l'équipe se désactive, il ne se supprime pas
