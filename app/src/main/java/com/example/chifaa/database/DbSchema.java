package com.example.chifaa.database;

import com.example.chifaa.utils.AppConstants;

/**
 * Schéma SQLite LOCAL de CHIFAA (version 7).
 *
 * Depuis l'API, la base centrale est PostgreSQL sur le serveur (server/db/schema.sql : 21 tables
 * du catalogue + extensions). Sur le téléphone, SQLite ne garde plus qu'une COPIE HORS LIGNE des
 * référentiels publics (section 6 : « annuaire et fiches consultées disponibles hors ligne ;
 * synchronisation au retour du réseau ») :
 *   kb_items (fiches validées), organisations + organisation_languages (annuaire), game_modules.
 * Aucune donnée personnelle n'est stockée dans cette base : elles sont toutes sur le serveur.
 *
 * Les colonnes reprennent celles du catalogue ; les clés vers des tables du serveur (staff…)
 * ne sont pas recréées ici. Cette classe n'utilise aucune classe Android.
 */
public final class DbSchema {

    private DbSchema() { }

    // ============================================================ Noms des tables (catalogue)
    public static final String T_USERS = "users";
    public static final String T_IDENTITIES = "identities";
    public static final String T_CONSENTS = "consents";
    public static final String T_HEALTH_PROFILES = "health_profiles";
    public static final String T_HEALTH_TREATMENTS = "health_profile_treatments";
    public static final String T_HEALTH_CHECKINS = "health_checkins";
    public static final String T_CHECKIN_SIDE_EFFECTS = "checkin_side_effects";
    public static final String T_APPOINTMENTS = "appointments";
    public static final String T_JOURNAL = "journal_entries";
    public static final String T_ANSWER_REVIEWS = "answer_reviews";
    public static final String T_CHAT_SESSIONS = "chat_sessions";
    public static final String T_MESSAGES = "messages";
    public static final String T_SAFETY_EVENTS = "safety_events";
    public static final String T_KB_ITEMS = "kb_items";
    public static final String T_ORGANISATIONS = "organisations";
    public static final String T_ORG_LANGUAGES = "organisation_languages";
    public static final String T_GAME_MODULES = "game_modules";
    public static final String T_GAME_ATTEMPTS = "game_attempts";
    public static final String T_SURVEY_RESPONSES = "survey_responses";
    public static final String T_SURVEY_UNMET_NEEDS = "survey_unmet_needs";
    public static final String T_SURVEY_SUPPORT_SOURCES = "survey_support_sources";
    public static final String T_STAFF = "staff";
    public static final String T_DATA_REQUESTS = "data_requests";
    public static final String T_ACCESS_LOG = "access_log";

    /** Verdicts du relecteur clinique (évaluation des réponses du compagnon). */
    public static final String[] ANSWER_VERDICTS = {"Appropriate", "Needs improvement", "Inappropriate"};

    private static final String GOV_GLOB = "GLOB 'TN-[0-9][0-9]'";
    private static final String VERSION_GLOB = "GLOB 'v[0-9]*.[0-9]*'";

    /** Construit "('a','b','c')" à partir d'un tableau Java (apostrophes échappées). */
    static String in(String[] values) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append('\'').append(values[i].replace("'", "''")).append('\'');
        }
        return sb.append(')').toString();
    }

    private static String bool(String name, String defaultValue) {
        return name + " INTEGER NOT NULL DEFAULT " + defaultValue + " CHECK (" + name + " IN (0, 1))";
    }

    // ============================================================ Copie locale : fiches validées
    static final String CREATE_KB_ITEMS = "CREATE TABLE " + T_KB_ITEMS + " ("
            + "content_id TEXT PRIMARY KEY NOT NULL CHECK (content_id GLOB 'KB-[0-9][0-9][0-9][0-9]'), "
            + "clinical_reviewer TEXT, "
            + "superseded_by TEXT, "
            + "title TEXT NOT NULL CHECK (length(title) BETWEEN 1 AND 200), "
            + "topic TEXT NOT NULL, "
            + "content_text TEXT NOT NULL, "
            + "language TEXT NOT NULL CHECK (language IN " + in(AppConstants.CONTENT_LANGUAGES) + "), "
            + "source_type TEXT NOT NULL CHECK (source_type IN " + in(AppConstants.SOURCE_TYPES) + "), "
            + "source_reference TEXT NOT NULL, "
            + "evidence_level TEXT CHECK (evidence_level IN " + in(AppConstants.EVIDENCE_LEVELS) + "), "
            + "local_applicability TEXT CHECK (local_applicability IN " + in(AppConstants.LOCAL_APPLICABILITY) + "), "
            + "content_version TEXT NOT NULL CHECK (content_version " + VERSION_GLOB + "), "
            + "approval_status TEXT NOT NULL CHECK (approval_status IN " + in(AppConstants.APPROVAL_STATUSES) + "), "
            + "review_date TEXT, "
            + "expiry_date TEXT, "
            + bool("is_fictional", "1") + ")";

    // ============================================================ Copie locale : annuaire
    static final String CREATE_ORGANISATIONS = "CREATE TABLE " + T_ORGANISATIONS + " ("
            + "org_id TEXT PRIMARY KEY NOT NULL CHECK (org_id GLOB 'ORG-[0-9][0-9][0-9]'), "
            + "org_name TEXT NOT NULL CHECK (length(org_name) BETWEEN 1 AND 200), "
            + "service_type TEXT NOT NULL CHECK (service_type IN " + in(AppConstants.SERVICE_TYPES) + "), "
            + "governorate TEXT NOT NULL CHECK (governorate " + GOV_GLOB + "), "
            + "contact_phone TEXT, "
            + "address TEXT, "
            + "cost TEXT CHECK (cost IN " + in(AppConstants.COSTS) + "), "
            + "verified_date TEXT NOT NULL, "
            + "verification_method TEXT CHECK (verification_method IN " + in(AppConstants.VERIFICATION_METHODS) + "))";

    static final String CREATE_ORG_LANGUAGES = "CREATE TABLE " + T_ORG_LANGUAGES + " ("
            + "org_id TEXT NOT NULL REFERENCES " + T_ORGANISATIONS + "(org_id) ON DELETE CASCADE, "
            + "language TEXT NOT NULL CHECK (language IN " + in(AppConstants.CONTENT_LANGUAGES) + "), "
            + "PRIMARY KEY (org_id, language))";

    // ============================================================ Copie locale : modules du jeu
    static final String CREATE_GAME_MODULES = "CREATE TABLE " + T_GAME_MODULES + " ("
            + "module_id TEXT PRIMARY KEY NOT NULL CHECK (module_id GLOB 'GM-[0-9][0-9]'), "
            + "title TEXT NOT NULL, "
            + "topic TEXT NOT NULL, "
            + bool("active", "1") + ")";

    static final String[] INDEXES = {
            "CREATE INDEX idx_kb_topic_lang ON " + T_KB_ITEMS + "(topic, language, approval_status)",
            "CREATE INDEX idx_org_search ON " + T_ORGANISATIONS + "(governorate, service_type)"
    };

    /** Tables de la copie locale (ordre de création). */
    public static final String[] CREATE_TABLES = {
            CREATE_KB_ITEMS, CREATE_ORGANISATIONS, CREATE_ORG_LANGUAGES, CREATE_GAME_MODULES
    };

    /**
     * Toutes les tables qu'ont pu créer les versions 1 à 6 (enfants d'abord) : supprimées à la
     * mise à jour v7, car les données personnelles ne sont plus gardées sur le téléphone.
     */
    public static final String[] DROP_ORDER = {
            T_ANSWER_REVIEWS, T_JOURNAL, T_APPOINTMENTS,
            T_ACCESS_LOG, T_DATA_REQUESTS,
            T_SURVEY_SUPPORT_SOURCES, T_SURVEY_UNMET_NEEDS, T_SURVEY_RESPONSES,
            T_GAME_ATTEMPTS, T_GAME_MODULES,
            T_SAFETY_EVENTS, T_MESSAGES, T_CHAT_SESSIONS,
            T_ORG_LANGUAGES, T_ORGANISATIONS,
            T_KB_ITEMS,
            T_CHECKIN_SIDE_EFFECTS, T_HEALTH_CHECKINS,
            T_HEALTH_TREATMENTS, T_HEALTH_PROFILES,
            T_CONSENTS, T_IDENTITIES, T_USERS,
            T_STAFF
    };
}
