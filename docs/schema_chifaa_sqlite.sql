-- Copie HORS LIGNE du téléphone (SQLite, version 7), générée depuis DbSchema.java : 4 tables, 2 index.
-- Elle ne contient que des contenus publics, remplacés par l'API (GET /catalog/sync) :
-- fiches validées non expirées, annuaire, modules du jeu. AUCUNE donnée personnelle.
-- La base de données du projet est PostgreSQL : voir server/db/schema.sql.

CREATE TABLE kb_items (
    content_id TEXT PRIMARY KEY NOT NULL CHECK (content_id GLOB 'KB-[0-9][0-9][0-9][0-9]'),
    clinical_reviewer TEXT,
    superseded_by TEXT,
    title TEXT NOT NULL CHECK (length(title) BETWEEN 1 AND 200),
    topic TEXT NOT NULL,
    content_text TEXT NOT NULL,
    language TEXT NOT NULL CHECK (language IN ('French', 'MSA', 'Darija')),
    source_type TEXT NOT NULL CHECK (source_type IN ('Clinical guideline', 'Peer-reviewed article', 'Institutional website', 'Expert consensus', 'Patient association')),
    source_reference TEXT NOT NULL,
    evidence_level TEXT CHECK (evidence_level IN ('High', 'Moderate', 'Low', 'Expert opinion')),
    local_applicability TEXT CHECK (local_applicability IN ('Applies', 'Needs adaptation', 'Not applicable')),
    content_version TEXT NOT NULL CHECK (content_version GLOB 'v[0-9]*.[0-9]*'),
    approval_status TEXT NOT NULL CHECK (approval_status IN ('Draft', 'Clinically approved', 'Retired')),
    review_date TEXT,
    expiry_date TEXT,
    is_fictional INTEGER NOT NULL DEFAULT 1 CHECK (is_fictional IN (0, 1))
);

CREATE TABLE organisations (
    org_id TEXT PRIMARY KEY NOT NULL CHECK (org_id GLOB 'ORG-[0-9][0-9][0-9]'),
    org_name TEXT NOT NULL CHECK (length(org_name) BETWEEN 1 AND 200),
    service_type TEXT NOT NULL CHECK (service_type IN ('Oncology', 'Psychological', 'Legal', 'Fertility', 'Financial', 'Peer support', 'Prostheses & wigs', 'Transport', 'CNAM assistance')),
    governorate TEXT NOT NULL CHECK (governorate GLOB 'TN-[0-9][0-9]'),
    contact_phone TEXT,
    address TEXT,
    cost TEXT CHECK (cost IN ('Free', 'Covered by CNAM', 'Paid', 'Unknown')),
    verified_date TEXT NOT NULL,
    verification_method TEXT CHECK (verification_method IN ('Phone call', 'Site visit', 'Partner confirmation'))
);

CREATE TABLE organisation_languages (
    org_id TEXT NOT NULL REFERENCES organisations(org_id) ON DELETE CASCADE,
    language TEXT NOT NULL CHECK (language IN ('French', 'MSA', 'Darija')),
    PRIMARY KEY (org_id, language)
);

CREATE TABLE game_modules (
    module_id TEXT PRIMARY KEY NOT NULL CHECK (module_id GLOB 'GM-[0-9][0-9]'),
    title TEXT NOT NULL,
    topic TEXT NOT NULL,
    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1))
);

CREATE INDEX idx_kb_topic_lang ON kb_items(topic, language, approval_status);
CREATE INDEX idx_org_search ON organisations(governorate, service_type);
