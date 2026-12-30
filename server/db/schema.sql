-- =============================================================================
-- CHIFAA : schéma PostgreSQL (base centrale du serveur, derrière l'API)
-- Conforme au catalogue v0.5 (section 5.1 du cahier des charges) : 21 tables
-- (16 principales + 5 d'association), types PostgreSQL, CHECK, clés et règles
-- de suppression. Plus 4 tables d'extension, signalées « EXTENSION ».
--
-- Toutes les dates et heures sont en UTC (TIMESTAMPTZ) ; les dates seules en DATE.
-- Script idempotent : il ne crée que ce qui n'existe pas encore.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;   -- gen_random_uuid()

-- Numérotation des identifiants lisibles du catalogue
CREATE SEQUENCE IF NOT EXISTS consent_number_seq START 1;   -- CS-#####
CREATE SEQUENCE IF NOT EXISTS request_number_seq START 1;   -- REQ-###
CREATE SEQUENCE IF NOT EXISTS kb_number_seq START 1;        -- KB-####
CREATE SEQUENCE IF NOT EXISTS org_number_seq START 1;       -- ORG-###

-- ----------------------------------------------------------------------------
-- users : profil pseudonyme
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    user_pid             UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    age_band             VARCHAR(10) NOT NULL CHECK (age_band IN ('18–29', '30–39', '40–49', '50–59', '60+')),
    governorate          CHAR(5)     NOT NULL CHECK (governorate IN ('TN-11','TN-12','TN-13','TN-14','TN-21','TN-22','TN-23','TN-31','TN-32','TN-33','TN-34','TN-41','TN-42','TN-43','TN-51','TN-52','TN-53','TN-61','TN-71','TN-72','TN-73','TN-81','TN-82','TN-83')),
    preferred_language   VARCHAR(10) NOT NULL CHECK (preferred_language IN ('Darija', 'French', 'MSA', 'Mixed')),
    access_channel       VARCHAR(10) CHECK (access_channel IN ('App', 'Web', 'WhatsApp', 'Voice')),
    age_confirmed_18plus BOOLEAN     NOT NULL CHECK (age_confirmed_18plus = TRUE),
    registration_date    DATE        NOT NULL DEFAULT CURRENT_DATE,
    last_active_date     DATE        CHECK (last_active_date >= registration_date)
);

-- ----------------------------------------------------------------------------
-- identities : identifiants directs, CHIFFRÉS (seule table avec téléphone et nom)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS identities (
    identity_record_id UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid           UUID        NOT NULL UNIQUE REFERENCES users(user_pid) ON DELETE CASCADE,
    phone_number_enc   BYTEA       NOT NULL,                 -- AES-256-GCM (clé du serveur)
    phone_hash         CHAR(64)    NOT NULL UNIQUE,          -- HMAC-SHA256 du numéro (clé secrète)
    display_name_enc   BYTEA,                                -- facultatif, chiffré
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ----------------------------------------------------------------------------
-- consents : un enregistrement par consentement et par finalité
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS consents (
    consent_id      VARCHAR(8)  PRIMARY KEY
                    DEFAULT ('CS-' || lpad(nextval('consent_number_seq')::text, 5, '0'))
                    CHECK (consent_id ~ '^CS-[0-9]{5}$'),
    user_pid        UUID        REFERENCES users(user_pid) ON DELETE SET NULL,
    consent_purpose VARCHAR(25) NOT NULL CHECK (consent_purpose IN ('Service use', 'Health data', 'AI training reuse', 'Research interview', 'Survey', 'Usability test', 'Recording')),
    consent_version VARCHAR(10) NOT NULL CHECK (consent_version ~ '^v[0-9]+\.[0-9]+$'),
    consent_status  VARCHAR(10) NOT NULL CHECK (consent_status IN ('Given', 'Withdrawn', 'Expired')),
    given_at        TIMESTAMPTZ NOT NULL,
    withdrawn_at    TIMESTAMPTZ CHECK (withdrawn_at >= given_at),
    capture_method  VARCHAR(20) NOT NULL CHECK (capture_method IN ('In-app', 'Written form', 'Recorded verbal')),
    CONSTRAINT consents_withdrawn_has_date CHECK (consent_status <> 'Withdrawn' OR withdrawn_at IS NOT NULL)
);

-- ----------------------------------------------------------------------------
-- health_profiles : parcours de soins déclaré (une fiche par utilisatrice)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS health_profiles (
    user_pid                UUID        PRIMARY KEY REFERENCES users(user_pid) ON DELETE CASCADE,
    cancer_type             VARCHAR(25) CHECK (cancer_type IN ('Breast', 'Cervical', 'Other', 'Prefer not to say')),
    care_phase              VARCHAR(30) CHECK (care_phase IN ('Screening', 'Diagnosis', 'Pre-treatment', 'Active treatment', 'Post-treatment follow-up', 'Remission', 'Recurrence')),
    diagnosis_period_band   VARCHAR(10) CHECK (diagnosis_period_band IN ('<1 yr', '1–2 yrs', '3–5 yrs', '>5 yrs')),
    diagnosis_year          SMALLINT    CHECK (diagnosis_year BETWEEN 1950 AND 2100),  -- l'API refuse aussi une année future
    facility_type           VARCHAR(20) CHECK (facility_type IN ('Public hospital', 'Private clinic', 'Abroad', 'Prefer not to say')),
    fertility_info_interest BOOLEAN,
    health_consent_version  VARCHAR(10) NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Association : traitements (choix multiple)
CREATE TABLE IF NOT EXISTS health_profile_treatments (
    user_pid       UUID        NOT NULL REFERENCES health_profiles(user_pid) ON DELETE CASCADE,
    treatment_type VARCHAR(20) NOT NULL CHECK (treatment_type IN ('Surgery', 'Reconstruction', 'Chemotherapy', 'Radiotherapy', 'Hormone therapy', 'Targeted therapy', 'Immunotherapy', 'Prefer not to say')),
    PRIMARY KEY (user_pid, treatment_type)
);

-- ----------------------------------------------------------------------------
-- health_checkins : bilans datés (+ EXTENSION : humeur 1–5)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS health_checkins (
    checkin_id   UUID     PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid     UUID     NOT NULL REFERENCES users(user_pid) ON DELETE CASCADE,
    checkin_date DATE     NOT NULL,
    mood         SMALLINT CHECK (mood BETWEEN 1 AND 5),                       -- EXTENSION
    CONSTRAINT health_checkins_one_per_day UNIQUE (user_pid, checkin_date)
);

-- Association : effets secondaires (+ EXTENSION : intensité 1–3)
CREATE TABLE IF NOT EXISTS checkin_side_effects (
    checkin_id  UUID        NOT NULL REFERENCES health_checkins(checkin_id) ON DELETE CASCADE,
    side_effect VARCHAR(25) NOT NULL CHECK (side_effect IN ('Fatigue', 'Nausea', 'Pain', 'Hair loss', 'Lymphedema', 'Hot flashes', 'Sleep problems', 'Anxiety', 'Low mood', 'Skin changes', 'Neuropathy')),
    intensity   SMALLINT    CHECK (intensity BETWEEN 1 AND 3),                -- EXTENSION
    PRIMARY KEY (checkin_id, side_effect)
);

-- ----------------------------------------------------------------------------
-- staff : comptes de l'équipe (ajout du projet)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS staff (
    staff_id      VARCHAR(10)  PRIMARY KEY CHECK (staff_id ~ '^[A-Z]{2}-[0-9]{2,}$'),
    login         VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,                                       -- bcrypt
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('Data steward', 'Clinical reviewer', 'Safety reviewer', 'Content team', 'Admin')),
    mfa_enabled   BOOLEAN      NOT NULL DEFAULT TRUE,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- ----------------------------------------------------------------------------
-- kb_items : fiches médicales validées
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS kb_items (
    content_id          VARCHAR(7)   PRIMARY KEY CHECK (content_id ~ '^KB-[0-9]{4}$'),
    clinical_reviewer   VARCHAR(10)  REFERENCES staff(staff_id) ON DELETE RESTRICT,
    superseded_by       VARCHAR(7)   REFERENCES kb_items(content_id) ON DELETE SET NULL,
    title               VARCHAR(200) NOT NULL,
    topic               VARCHAR(50)  NOT NULL,
    content_text        TEXT         NOT NULL,
    language            VARCHAR(10)  NOT NULL CHECK (language IN ('Darija', 'French', 'MSA')),
    source_type         VARCHAR(25)  NOT NULL CHECK (source_type IN ('Clinical guideline', 'Peer-reviewed article', 'Institutional website', 'Expert consensus', 'Patient association')),
    source_reference    TEXT         NOT NULL,
    evidence_level      VARCHAR(20)  CHECK (evidence_level IN ('High', 'Moderate', 'Low', 'Expert opinion')),
    local_applicability VARCHAR(20)  CHECK (local_applicability IN ('Applies', 'Needs adaptation', 'Not applicable')),
    content_version     VARCHAR(10)  NOT NULL CHECK (content_version ~ '^v[0-9]+\.[0-9]+$'),
    approval_status     VARCHAR(20)  NOT NULL DEFAULT 'Draft' CHECK (approval_status IN ('Draft', 'Clinically approved', 'Retired')),
    review_date         DATE,
    expiry_date         DATE         CHECK (expiry_date > review_date),
    is_fictional        BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),                  -- synchronisation hors ligne
    CONSTRAINT kb_items_approved_has_review_date CHECK (approval_status <> 'Clinically approved' OR review_date IS NOT NULL)
);

-- ----------------------------------------------------------------------------
-- organisations : annuaire de services
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS organisations (
    org_id              VARCHAR(7)   PRIMARY KEY CHECK (org_id ~ '^ORG-[0-9]{3}$'),
    org_name            VARCHAR(200) NOT NULL,
    service_type        VARCHAR(30)  NOT NULL CHECK (service_type IN ('Oncology', 'Psychological', 'Legal', 'Fertility', 'Financial', 'Peer support', 'Prostheses & wigs', 'Transport', 'CNAM assistance')),
    governorate         CHAR(5)      NOT NULL CHECK (governorate ~ '^TN-[0-9]{2}$'),
    contact_phone       VARCHAR(20),
    address             TEXT,
    cost                VARCHAR(20)  CHECK (cost IN ('Free', 'Covered by CNAM', 'Paid', 'Unknown')),
    verified_date       DATE         NOT NULL,
    verification_method VARCHAR(25)  CHECK (verification_method IN ('Phone call', 'Site visit', 'Partner confirmation')),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now()                   -- synchronisation hors ligne
);

-- Association : langues parlées par un service
CREATE TABLE IF NOT EXISTS organisation_languages (
    org_id   VARCHAR(7)  NOT NULL REFERENCES organisations(org_id) ON DELETE CASCADE,
    language VARCHAR(10) NOT NULL CHECK (language IN ('Darija', 'French', 'MSA')),
    PRIMARY KEY (org_id, language)
);

-- ----------------------------------------------------------------------------
-- chat_sessions et messages : compagnon conversationnel
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS chat_sessions (
    session_id UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid   UUID        NOT NULL REFERENCES users(user_pid) ON DELETE CASCADE,
    channel    VARCHAR(10) NOT NULL DEFAULT 'App' CHECK (channel IN ('App', 'Web', 'WhatsApp', 'Voice')),
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at   TIMESTAMPTZ CHECK (ended_at >= started_at)
);

CREATE TABLE IF NOT EXISTS messages (
    message_id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id          UUID        NOT NULL REFERENCES chat_sessions(session_id) ON DELETE CASCADE,
    content_id          VARCHAR(7)  REFERENCES kb_items(content_id) ON DELETE SET NULL,
    sender_role         VARCHAR(15) NOT NULL CHECK (sender_role IN ('User', 'AI', 'Human reviewer')),
    message_timestamp   TIMESTAMPTZ NOT NULL DEFAULT now(),
    message_text        TEXT        NOT NULL CHECK (length(btrim(message_text)) > 0),
    detected_language   VARCHAR(10) CHECK (detected_language IN ('Darija', 'French', 'MSA', 'Mixed')),
    topic_tag           VARCHAR(50),
    distress_flag       BOOLEAN     NOT NULL DEFAULT FALSE,
    rephrase_flag       BOOLEAN     NOT NULL DEFAULT FALSE,
    error_flag          BOOLEAN     NOT NULL DEFAULT FALSE,
    response_latency_ms INTEGER     CHECK (response_latency_ms >= 0),
    kb_version          VARCHAR(12) CHECK (kb_version ~ '^KB-[0-9]{8}$'),
    user_feedback       SMALLINT    CHECK (user_feedback BETWEEN 1 AND 5)
);

-- ----------------------------------------------------------------------------
-- safety_events : événements de sécurité (conservés pour l'audit)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS safety_events (
    event_id         UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid         UUID        REFERENCES users(user_pid) ON DELETE SET NULL,
    session_id       UUID        REFERENCES chat_sessions(session_id) ON DELETE SET NULL,
    reviewer_id      VARCHAR(10) REFERENCES staff(staff_id) ON DELETE RESTRICT,
    org_id           VARCHAR(7)  REFERENCES organisations(org_id) ON DELETE SET NULL,
    trigger_type     VARCHAR(30) NOT NULL CHECK (trigger_type IN ('Distress keyword', 'Self-harm mention', 'Medical emergency', 'Dosage request', 'Diagnosis request', 'Human requested', 'Reviewer flag')),
    severity         VARCHAR(10) NOT NULL CHECK (severity IN ('Low', 'Medium', 'High', 'Critical')),
    action_taken     VARCHAR(20) CHECK (action_taken IN ('Resource shared', 'Human contacted', 'Referral', 'None needed')),
    event_status     VARCHAR(12) NOT NULL DEFAULT 'Open' CHECK (event_status IN ('Open', 'In progress', 'Resolved', 'Closed')),
    flagged_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at      TIMESTAMPTZ CHECK (resolved_at >= flagged_at),             -- délai calculé, non stocké
    referral_outcome VARCHAR(10) CHECK (referral_outcome IN ('Contacted', 'Attended', 'Declined', 'Unknown', 'N/A'))
);

-- ----------------------------------------------------------------------------
-- game_modules et game_attempts : jeu éducatif
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS game_modules (
    module_id VARCHAR(5)   PRIMARY KEY CHECK (module_id ~ '^GM-[0-9]{2}$'),
    title     VARCHAR(200) NOT NULL,
    topic     VARCHAR(50)  NOT NULL,
    active    BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS game_attempts (
    attempt_id        UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid          UUID        NOT NULL REFERENCES users(user_pid) ON DELETE CASCADE,
    module_id         VARCHAR(5)  NOT NULL REFERENCES game_modules(module_id) ON DELETE RESTRICT,
    attempt_number    SMALLINT    NOT NULL CHECK (attempt_number >= 1),
    pre_score         SMALLINT    CHECK (pre_score BETWEEN 0 AND 100),
    quiz_score        SMALLINT    CHECK (quiz_score BETWEEN 0 AND 100),
    completion_status VARCHAR(10) NOT NULL CHECK (completion_status IN ('Started', 'Completed')),
    completed_at      TIMESTAMPTZ,
    CONSTRAINT game_attempts_number_unique UNIQUE (user_pid, module_id, attempt_number),
    CONSTRAINT game_attempts_completed_has_date CHECK (completion_status <> 'Completed' OR completed_at IS NOT NULL)
);

-- ----------------------------------------------------------------------------
-- survey_responses : enquête (uniquement avec consentement « Survey »)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS survey_responses (
    response_id               UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid                  UUID         NOT NULL REFERENCES users(user_pid) ON DELETE CASCADE,
    consent_id                VARCHAR(8)   NOT NULL REFERENCES consents(consent_id) ON DELETE RESTRICT,
    survey_wave               VARCHAR(5)   NOT NULL CHECK (survey_wave ~ '^W[0-9]+$'),
    survey_date               DATE         NOT NULL DEFAULT CURRENT_DATE,
    time_since_diagnosis_band VARCHAR(10)  CHECK (time_since_diagnosis_band IN ('<1 yr', '1–2 yrs', '3–5 yrs', '>5 yrs')),
    quality_of_life_score     NUMERIC(5,2),
    chifaa_satisfaction       SMALLINT     CHECK (chifaa_satisfaction BETWEEN 1 AND 5),
    open_comments             TEXT
);

-- Associations : besoins non couverts et sources de soutien
CREATE TABLE IF NOT EXISTS survey_unmet_needs (
    response_id UUID        NOT NULL REFERENCES survey_responses(response_id) ON DELETE CASCADE,
    need        VARCHAR(15) NOT NULL CHECK (need IN ('Information', 'Emotional', 'Financial', 'Legal', 'Fertility', 'Practical', 'Other')),
    PRIMARY KEY (response_id, need)
);

CREATE TABLE IF NOT EXISTS survey_support_sources (
    response_id UUID        NOT NULL REFERENCES survey_responses(response_id) ON DELETE CASCADE,
    source      VARCHAR(15) NOT NULL CHECK (source IN ('Family', 'Peers', 'Association', 'Clinician', 'Online', 'CHIFAA')),
    PRIMARY KEY (response_id, source)
);

-- ----------------------------------------------------------------------------
-- data_requests : demandes et incidents (conservés comme preuve)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS data_requests (
    request_id     VARCHAR(7)  PRIMARY KEY
                   DEFAULT ('REQ-' || lpad(nextval('request_number_seq')::text, 3, '0'))
                   CHECK (request_id ~ '^REQ-[0-9]{3}$'),
    user_pid       UUID        REFERENCES users(user_pid) ON DELETE SET NULL,
    handled_by     VARCHAR(10) REFERENCES staff(staff_id) ON DELETE RESTRICT,
    record_type    VARCHAR(25) NOT NULL CHECK (record_type IN ('Access request', 'Rectification', 'Deletion request', 'Consent withdrawal', 'Incident / breach')),
    received_at    DATE        NOT NULL DEFAULT CURRENT_DATE,
    closed_at      DATE        CHECK (closed_at >= received_at),
    outcome        TEXT,
    inpdp_notified BOOLEAN     NOT NULL DEFAULT FALSE
);

-- ----------------------------------------------------------------------------
-- access_log : journal d'accès (AJOUT SEUL : voir déclencheurs plus bas)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS access_log (
    log_id      UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    staff_id    VARCHAR(10) NOT NULL REFERENCES staff(staff_id) ON DELETE RESTRICT,
    table_name  VARCHAR(50) NOT NULL,
    record_ref  VARCHAR(50) NOT NULL,
    action      VARCHAR(10) NOT NULL CHECK (action IN ('Read', 'Export', 'Edit', 'Delete')),
    purpose     VARCHAR(20) NOT NULL CHECK (purpose IN ('Safety follow-up', 'Support', 'Analysis', 'Maintenance', 'Audit', 'Other')),
    accessed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- =============================================================================
-- EXTENSIONS (hors catalogue) : fonctions ajoutées au projet
-- =============================================================================

-- EXTENSION : rendez-vous médicaux (carte « Aujourd'hui »), heure locale du rendez-vous
CREATE TABLE IF NOT EXISTS appointments (
    appointment_id UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid       UUID        NOT NULL REFERENCES users(user_pid) ON DELETE CASCADE,
    appointment_at TIMESTAMP   NOT NULL,
    label          VARCHAR(60),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- EXTENSION : journal de bien-être (texte chiffré AES-256-GCM)
CREATE TABLE IF NOT EXISTS journal_entries (
    entry_id       UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_pid       UUID        NOT NULL REFERENCES users(user_pid) ON DELETE CASCADE,
    entry_date     DATE        NOT NULL,
    mood           SMALLINT    CHECK (mood BETWEEN 1 AND 5),
    entry_text_enc BYTEA       NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- EXTENSION : évaluation clinique des réponses du compagnon (relecteur clinique)
CREATE TABLE IF NOT EXISTS answer_reviews (
    message_id  UUID         PRIMARY KEY REFERENCES messages(message_id) ON DELETE CASCADE,
    reviewer_id VARCHAR(10)  NOT NULL REFERENCES staff(staff_id) ON DELETE RESTRICT,
    verdict     VARCHAR(20)  NOT NULL CHECK (verdict IN ('Appropriate', 'Needs improvement', 'Inappropriate')),
    comment     VARCHAR(300),
    reviewed_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- EXTENSION : jetons de renouvellement (sessions à durée limitée ; seule l'empreinte est stockée)
CREATE TABLE IF NOT EXISTS auth_refresh_tokens (
    token_hash   CHAR(64)    PRIMARY KEY,                    -- SHA-256 du jeton, jamais le jeton
    subject_type VARCHAR(5)  NOT NULL CHECK (subject_type IN ('user', 'staff')),
    user_pid     UUID        REFERENCES users(user_pid) ON DELETE CASCADE,
    staff_id     VARCHAR(10) REFERENCES staff(staff_id) ON DELETE RESTRICT,
    expires_at   TIMESTAMPTZ NOT NULL,
    revoked      BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT auth_refresh_tokens_subject CHECK (
        (subject_type = 'user' AND user_pid IS NOT NULL AND staff_id IS NULL) OR
        (subject_type = 'staff' AND staff_id IS NOT NULL AND user_pid IS NULL))
);

-- EXTENSION : notifications de l'équipe (nouvelle fiche à relire, alerte, demande…)
-- Destinataire : tout un rôle OU un membre précis. Aucune donnée personnelle : detail
-- contient au plus le titre d'une fiche, une gravité ou un type de demande.
CREATE TABLE IF NOT EXISTS staff_notifications (
    notification_id UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    target_role     VARCHAR(20)  CHECK (target_role IN ('Data steward', 'Clinical reviewer', 'Safety reviewer', 'Content team', 'Admin')),
    target_staff    VARCHAR(10)  REFERENCES staff(staff_id) ON DELETE RESTRICT,
    kind            VARCHAR(30)  NOT NULL CHECK (kind IN ('kb_draft', 'kb_approved', 'kb_retired', 'safety_new',
                                                         'safety_assigned', 'request_new')),
    ref_id          VARCHAR(50),
    detail          VARCHAR(200),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT staff_notifications_target CHECK (target_role IS NOT NULL OR target_staff IS NOT NULL)
);

-- EXTENSION : numéros d'aide affichés dans l'appli (carte de détresse, aide rapide).
-- Ils sont FOURNIS PAR L'ÉQUIPE CHIFAA (équipe contenu, dans le back-office) : les
-- développeurs n'en inventent aucun. Sans numéro saisi, l'appli affiche une consigne sans numéro.
CREATE TABLE IF NOT EXISTS help_resources (
    resource_key VARCHAR(20)  PRIMARY KEY CHECK (resource_key IN ('emergency', 'listening_line')),
    phone        VARCHAR(20)  NOT NULL CHECK (phone ~ '^[0-9+][0-9 ]{1,19}$'),
    updated_by   VARCHAR(10)  NOT NULL REFERENCES staff(staff_id) ON DELETE RESTRICT,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- EXTENSION : lecture des notifications (une ligne par membre qui l'a lue)
CREATE TABLE IF NOT EXISTS staff_notification_reads (
    notification_id UUID         NOT NULL REFERENCES staff_notifications(notification_id) ON DELETE CASCADE,
    staff_id        VARCHAR(10)  NOT NULL REFERENCES staff(staff_id) ON DELETE RESTRICT,
    read_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (notification_id, staff_id)
);

-- =============================================================================
-- Déclencheurs
-- =============================================================================

-- access_log est en ajout seul : aucune modification, aucune suppression
CREATE OR REPLACE FUNCTION access_log_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'access_log est en ajout seul' USING ERRCODE = 'insufficient_privilege';
END $$;
DROP TRIGGER IF EXISTS trg_access_log_no_update ON access_log;
CREATE TRIGGER trg_access_log_no_update BEFORE UPDATE OR DELETE ON access_log
    FOR EACH ROW EXECUTE FUNCTION access_log_append_only();
DROP TRIGGER IF EXISTS trg_access_log_no_truncate ON access_log;
CREATE TRIGGER trg_access_log_no_truncate BEFORE TRUNCATE ON access_log
    FOR EACH STATEMENT EXECUTE FUNCTION access_log_append_only();

-- Un compte du personnel se désactive (active = FALSE), il ne se supprime jamais
CREATE OR REPLACE FUNCTION staff_no_delete() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Un compte du personnel se désactive, il ne se supprime pas' USING ERRCODE = 'insufficient_privilege';
END $$;
DROP TRIGGER IF EXISTS trg_staff_no_delete ON staff;
CREATE TRIGGER trg_staff_no_delete BEFORE DELETE ON staff
    FOR EACH ROW EXECUTE FUNCTION staff_no_delete();

-- Date de mise à jour des fiches et des services (synchronisation hors ligne)
CREATE OR REPLACE FUNCTION touch_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_kb_items_touch ON kb_items;
CREATE TRIGGER trg_kb_items_touch BEFORE UPDATE ON kb_items
    FOR EACH ROW EXECUTE FUNCTION touch_updated_at();
DROP TRIGGER IF EXISTS trg_organisations_touch ON organisations;
CREATE TRIGGER trg_organisations_touch BEFORE UPDATE ON organisations
    FOR EACH ROW EXECUTE FUNCTION touch_updated_at();

-- =============================================================================
-- Index
-- =============================================================================
CREATE INDEX IF NOT EXISTS idx_consents_user         ON consents(user_pid, consent_purpose);
CREATE INDEX IF NOT EXISTS idx_checkins_user         ON health_checkins(user_pid, checkin_date);
CREATE INDEX IF NOT EXISTS idx_sessions_user         ON chat_sessions(user_pid);
CREATE INDEX IF NOT EXISTS idx_messages_session      ON messages(session_id, message_timestamp);
CREATE INDEX IF NOT EXISTS idx_kb_topic_lang         ON kb_items(topic, language, approval_status);
CREATE INDEX IF NOT EXISTS idx_org_search            ON organisations(governorate, service_type);
CREATE INDEX IF NOT EXISTS idx_safety_status         ON safety_events(event_status, severity);
CREATE INDEX IF NOT EXISTS idx_attempts_user         ON game_attempts(user_pid, module_id);
CREATE INDEX IF NOT EXISTS idx_requests_user         ON data_requests(user_pid);
CREATE INDEX IF NOT EXISTS idx_access_log_time       ON access_log(accessed_at);
CREATE INDEX IF NOT EXISTS idx_appointments_user     ON appointments(user_pid, appointment_at);
CREATE INDEX IF NOT EXISTS idx_journal_user          ON journal_entries(user_pid, entry_date);
CREATE INDEX IF NOT EXISTS idx_answer_reviews_rev    ON answer_reviews(reviewer_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user   ON auth_refresh_tokens(user_pid);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_staff  ON auth_refresh_tokens(staff_id);
CREATE INDEX IF NOT EXISTS idx_notifications_role   ON staff_notifications(target_role, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_staff  ON staff_notifications(target_staff, created_at DESC);
