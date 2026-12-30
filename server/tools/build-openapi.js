'use strict';
/**
 * Génère openapi.yaml (documentation OpenAPI 3.0 de l'API CHIFAA).
 * Usage : node tools/build-openapi.js   (depuis server/)
 * Un test (test/openapi.test.js) vérifie que CHAQUE route du code est documentée.
 */
const fs = require('fs');
const path = require('path');
const YAML = require('yaml');
const C = require('../src/lib/constants');

const ref = (name) => ({ $ref: `#/components/schemas/${name}` });
const arr = (items) => ({ type: 'array', items });
const str = (extra = {}) => ({ type: 'string', ...extra });
const int = (min, max, extra = {}) => ({ type: 'integer', minimum: min, maximum: max, ...extra });
const en = (values, extra = {}) => ({ type: 'string', enum: values, ...extra });
const obj = (properties, required = []) => ({ type: 'object', properties, ...(required.length ? { required } : {}) });
const date = { type: 'string', format: 'date', example: '2026-12-27' };
const dateTime = { type: 'string', format: 'date-time', example: '2026-12-27T10:15:00Z' };
const uuid = { type: 'string', format: 'uuid' };

const schemas = {
  Error: obj({ error: str({ description: 'Code stable lu par l\'application', example: 'health_consent_required' }),
    message: str(), details: { type: 'object', additionalProperties: true } }, ['error']),
  Tokens: obj({ access_token: str({ description: 'JWT HS256, 15 minutes' }), refresh_token: str({ description: 'Aléatoire, usage unique (rotation)' }),
    token_type: en(['Bearer']), expires_in: int(1, 3600, { example: 900 }) }, ['access_token', 'refresh_token']),
  Challenge: obj({ challenge_id: str(), expires_in: int(1, 600, { example: 300 }),
    simulated_code: str({ pattern: '^\\d{6}$', description: 'SMS SIMULÉ (projet étudiant) : le code est renvoyé pour être affiché dans l\'appli' }) }, ['challenge_id']),
  CodeCheck: obj({ challenge_id: str(), code: str({ pattern: '^\\d{6}$' }) }, ['challenge_id', 'code']),
  Signup: obj({
    challenge_id: str(), code: str({ pattern: '^\\d{6}$' }), age_confirmed_18plus: { type: 'boolean', enum: [true] },
    consents: obj({ service_at: dateTime, health_at: dateTime, survey_at: dateTime }, ['service_at']),
    profile: ref('ProfileInput'), display_name: str({ minLength: 2, maxLength: 30, nullable: true }),
  }, ['challenge_id', 'code', 'age_confirmed_18plus', 'consents', 'profile']),
  ProfileInput: obj({ age_band: en(C.AGE_BANDS), governorate: en(C.GOVERNORATES), preferred_language: en(C.LANGUAGES) },
    ['age_band', 'governorate', 'preferred_language']),
  Me: obj({ user_pid: uuid, age_band: en(C.AGE_BANDS), governorate: en(C.GOVERNORATES), preferred_language: en(C.LANGUAGES),
    registration_date: date, last_active_date: date, display_name: str({ nullable: true }), given_consents: arr(en(C.CONSENT_PURPOSES)) }),
  Consent: obj({ consent_id: str({ pattern: '^CS-\\d{5}$' }), purpose: en(C.CONSENT_PURPOSES), version: str({ example: 'v1.0' }),
    status: en(C.CONSENT_STATUSES), given_at: dateTime, withdrawn_at: { ...dateTime, nullable: true }, capture_method: en(C.CAPTURE_METHODS) }),
  DataRequest: obj({ request_id: str({ pattern: '^REQ-\\d{3}$' }), record_type: en(C.RECORD_TYPES), received_at: date,
    closed_at: { ...date, nullable: true }, outcome: str({ nullable: true }), user_pid: { ...uuid, nullable: true },
    handled_by: str({ nullable: true }), inpdp_notified: { type: 'boolean' } }),
  HealthProfile: obj({ cancer_type: en(C.CANCER_TYPES, { nullable: true }), care_phase: en(C.CARE_PHASES, { nullable: true }),
    diagnosis_period_band: en(C.DIAGNOSIS_BANDS, { nullable: true }), diagnosis_year: int(1950, 2100, { nullable: true }),
    facility_type: en(C.FACILITY_TYPES, { nullable: true }), fertility_info_interest: { type: 'boolean', nullable: true },
    treatments: arr(en(C.TREATMENT_TYPES)), health_consent_version: str(), updated_at: dateTime }),
  Checkin: obj({ checkin_id: uuid, date, mood: int(1, 5),
    side_effects: arr(obj({ side_effect: en(C.SIDE_EFFECTS), intensity: int(1, 3) })) }),
  CheckinInput: obj({ date, mood: int(1, 5),
    intensities: { type: 'object', description: 'Effet -> intensité 0 (aucun) à 3 (fort)', additionalProperties: int(0, 3),
      example: { Fatigue: 3, Nausea: 1 } } }, ['date', 'mood']),
  Appointment: obj({ appointment_id: uuid, at: str({ example: '2027-01-05T09:30', description: 'Heure locale' }), label: str({ maxLength: 60, nullable: true }) }),
  JournalEntry: obj({ entry_id: uuid, date, mood: int(1, 5, { nullable: true }), text: str({ minLength: 3, maxLength: 1000 }) }),
  KbItem: obj({ content_id: str({ pattern: '^KB-\\d{4}$' }), title: str(), topic: en(C.KB_TOPICS), language: en(C.CONTENT_LANGUAGES),
    content_text: str(), source_type: en(C.SOURCE_TYPES), source_reference: str(), evidence_level: en(C.EVIDENCE_LEVELS, { nullable: true }),
    local_applicability: en(C.LOCAL_APPLICABILITY, { nullable: true }), content_version: str({ example: 'v1.0' }),
    approval_status: en(C.APPROVAL_STATUSES), review_date: { ...date, nullable: true }, expiry_date: { ...date, nullable: true },
    is_fictional: { type: 'boolean' }, clinical_reviewer: str({ nullable: true }), superseded_by: str({ nullable: true }) }),
  KbInput: obj({ title: str({ minLength: 5, maxLength: 200 }), topic: en(C.KB_TOPICS), language: en(C.CONTENT_LANGUAGES),
    content_text: str({ minLength: 50, maxLength: 5000 }), source_type: en(C.SOURCE_TYPES), source_reference: str({ minLength: 5, maxLength: 300 }),
    evidence_level: en(C.EVIDENCE_LEVELS), local_applicability: en(C.LOCAL_APPLICABILITY) },
  ['title', 'topic', 'language', 'content_text', 'source_type', 'source_reference']),
  Organisation: obj({ org_id: str({ pattern: '^ORG-\\d{3}$' }), org_name: str(), service_type: en(C.SERVICE_TYPES), governorate: en(C.GOVERNORATES),
    contact_phone: str({ nullable: true }), address: str({ nullable: true }), cost: en(C.COSTS, { nullable: true }), verified_date: date,
    verification_method: en(C.VERIFICATION_METHODS, { nullable: true }), languages: arr(en(C.CONTENT_LANGUAGES)) }),
  OrganisationInput: obj({ org_name: str({ minLength: 3, maxLength: 200 }), service_type: en(C.SERVICE_TYPES), governorate: en(C.GOVERNORATES),
    contact_phone: str({ nullable: true }), address: str({ maxLength: 300, nullable: true }), cost: en(C.COSTS), languages: arr(en(C.CONTENT_LANGUAGES)),
    verified_date: date, verification_method: en(C.VERIFICATION_METHODS) }, ['org_name', 'service_type', 'governorate', 'languages']),
  ChatMessage: obj({ message_id: uuid, session_id: uuid, role: en(C.SENDER_ROLES), text: str(), timestamp: dateTime, content_id: str({ nullable: true }),
    content_title: str({ nullable: true }), topic_tag: str({ nullable: true }), distress: { type: 'boolean' }, feedback: int(1, 5, { nullable: true }),
    language: en(C.LANGUAGES, { nullable: true }) }),
  ChatAnalysis: obj({ kind: en(['DISTRESS', 'DOSAGE', 'DIAGNOSIS', 'ANSWER', 'NO_MATCH']), severity: en(['High', 'Critical'], { nullable: true }),
    language: en(C.LANGUAGES), reply_language: en(C.CONTENT_LANGUAGES), topic: str(), content_id: str({ nullable: true }), content_title: str({ nullable: true }),
    content_language: str({ nullable: true }), excerpt: str({ nullable: true }), safety_event_created: { type: 'boolean' }, analysis_ms: { type: 'integer' } }),
  SafetyEvent: obj({ event_id: uuid, user_pid: { ...uuid, nullable: true }, session_id: { ...uuid, nullable: true }, reviewer_id: str({ nullable: true }),
    org_id: str({ nullable: true }), org_name: str({ nullable: true }), trigger_type: en(C.TRIGGER_TYPES), severity: en(C.SEVERITIES),
    action_taken: en(C.ACTIONS_TAKEN, { nullable: true }), status: en(C.EVENT_STATUSES), flagged_at: dateTime, resolved_at: { ...dateTime, nullable: true },
    referral_outcome: en(C.REFERRAL_OUTCOMES, { nullable: true }) }),
  Staff: obj({ staff_id: str({ pattern: '^[A-Z]{2}-\\d{2,}$' }), login: str(), role: en(C.STAFF_ROLES), mfa_enabled: { type: 'boolean' },
    active: { type: 'boolean' }, created_at: dateTime }),
  Stat: obj({ key: str(), value: { type: 'number', nullable: true, description: 'null si le groupe compte moins de 5 personnes' },
    group_size: { type: 'integer', nullable: true, description: 'Taille du groupe (null si masqué)' },
    group_size_ok: { type: 'boolean' } }),
  AccessLogEntry: obj({ log_id: uuid, staff_id: str(), table_name: str(), record_ref: str(), action: en(C.LOG_ACTIONS), purpose: en(C.LOG_PURPOSES), accessed_at: dateTime }),
};

// ------------------------------------------------------------------ opérations
const ops = [];
/**
 * @param m méthode, p chemin (style OpenAPI), tag, summary, sec ('none'|'user'|'staff'),
 *        o : { right, body, ok:[code, schema], errors:[...], params, query, description }
 */
function op(m, p, tag, summary, sec, o = {}) { ops.push({ m, p, tag, summary, sec, ...o }); }
const ID = (name, d) => ({ name, in: 'path', required: true, schema: str(), description: d });

// Authentification
op('post', '/auth/otp', 'Authentification', 'Demander un code SMS (simulé)', 'none', {
  body: obj({ phone: str({ example: '22123456', description: '8 chiffres, +216 accepté' }), purpose: en(['signup', 'login']) }, ['phone', 'purpose']),
  ok: [201, ref('Challenge')], errors: [400, 404, 409, 429],
  description: 'signup : refusé (409) si le numéro a déjà un compte ; login : refusé (404) sans compte. Un code toutes les 30 s ; 5 minutes de validité ; 3 essais.' });
op('post', '/auth/signup', 'Authentification', 'Créer un compte (M1)', 'none', {
  body: ref('Signup'), ok: [201, { allOf: [ref('Tokens'), obj({ user_pid: uuid })] }], errors: [400, 403, 409],
  description: '18 ans et plus, consentement au service obligatoire, un consentement enregistré par finalité acceptée (version, date, mode de recueil). Téléphone chiffré (AES-256-GCM) et haché (HMAC-SHA256) dans identities uniquement.' });
op('post', '/auth/login', 'Authentification', 'Se connecter avec le code SMS', 'none', { body: ref('CodeCheck'), ok: [200, { allOf: [ref('Tokens'), obj({ user_pid: uuid })] }], errors: [400, 404] });
op('post', '/auth/refresh', 'Authentification', 'Renouveler les jetons (rotation)', 'none', { body: obj({ refresh_token: str() }, ['refresh_token']), ok: [200, ref('Tokens')], errors: [401] });
op('post', '/auth/logout', 'Authentification', 'Se déconnecter (session révoquée immédiatement)', 'none', { body: obj({ refresh_token: str() }), ok: [204] });
op('get', '/auth/staff/setup', 'Authentification', 'Faut-il créer le premier administrateur ?', 'none', { ok: [200, obj({ setup_needed: { type: 'boolean' } })] });
op('post', '/auth/staff/setup', 'Authentification', 'Créer le premier administrateur (une seule fois)', 'none', {
  body: obj({ login: str({ pattern: '^[a-z0-9._-]{3,30}$' }), password: str({ minLength: 10, description: '72 octets max., majuscule, minuscule, chiffre' }) }, ['login', 'password']),
  ok: [201, ref('Staff')], errors: [400, 403, 409] });
op('post', '/auth/staff/login', 'Authentification', 'Connexion de l\'équipe : mot de passe (bcrypt)', 'none', {
  body: obj({ login: str(), password: str() }, ['login', 'password']), ok: [201, ref('Challenge')], errors: [400, 401, 403, 423],
  description: 'Renvoie un défi de double authentification. 5 échecs de suite : compte bloqué 5 minutes (423).' });
op('post', '/auth/staff/mfa', 'Authentification', 'Double authentification (code simulé)', 'none', {
  body: ref('CodeCheck'), ok: [200, { allOf: [ref('Tokens'), obj({ staff_id: str(), login: str(), role: en(C.STAFF_ROLES) })] }], errors: [400, 403],
  description: 'Session de l\'équipe : expire après 15 minutes d\'inactivité.' });

// Catalogue
op('get', '/catalog/sync', 'Catalogue (hors ligne)', 'Tout le référentiel pour la copie locale', 'none', {
  query: [{ name: 'version', in: 'query', schema: str(), description: 'Version déjà en cache : 304 si inchangée' }],
  ok: [200, obj({ version: str(), synced_at: dateTime, kb_items: arr(ref('KbItem')), organisations: arr(ref('Organisation')),
    game_modules: arr(obj({ module_id: str(), title: str(), topic: str(), active: { type: 'boolean' } })) })], extra: { 304: { description: 'Déjà à jour' } },
  description: 'Fiches approuvées et non expirées, annuaire et modules du jeu. L\'application les garde dans SQLite et se resynchronise au retour du réseau.' });
op('get', '/catalog/kb', 'Catalogue (hors ligne)', 'Fiches validées (M4)', 'none', { ok: [200, arr(ref('KbItem'))] });
op('get', '/catalog/kb/{id}', 'Catalogue (hors ligne)', 'Une fiche validée', 'none', { params: [ID('id', 'KB-####')], ok: [200, ref('KbItem')], errors: [404] });
op('get', '/catalog/organisations', 'Catalogue (hors ligne)', 'Annuaire (M6)', 'none', {
  query: [{ name: 'governorate', in: 'query', schema: en(C.GOVERNORATES) }, { name: 'service_type', in: 'query', schema: en(C.SERVICE_TYPES) }], ok: [200, arr(ref('Organisation'))] });
op('get', '/catalog/organisations/{id}', 'Catalogue (hors ligne)', 'Un service', 'none', { params: [ID('id', 'ORG-###')], ok: [200, ref('Organisation')], errors: [404] });
op('get', '/catalog/game/modules', 'Catalogue (hors ligne)', 'Modules actifs du jeu (M8)', 'none', { ok: [200, arr(obj({ module_id: str(), title: str(), topic: str(), active: { type: 'boolean' } }))] });

// Moi
op('get', '/me', 'Utilisatrice : profil et données', 'Mon profil (M2)', 'user', { ok: [200, ref('Me')], errors: [401] });
op('patch', '/me/profile', 'Utilisatrice : profil et données', 'Modifier mon profil (M2)', 'user', {
  body: { allOf: [ref('ProfileInput'), obj({ display_name: str({ nullable: true, minLength: 2, maxLength: 30, description: 'Chiffré ; null efface le prénom' }) })] },
  ok: [204], errors: [400, 401], description: 'Android : envoyer en POST avec l\'en-tête X-HTTP-Method-Override: PATCH.' });
op('get', '/me/consents', 'Utilisatrice : profil et données', 'Mes consentements (M7)', 'user', { ok: [200, arr(ref('Consent'))] });
op('post', '/me/consents', 'Utilisatrice : profil et données', 'Donner un consentement', 'user', { body: obj({ purpose: en(C.CONSENT_PURPOSES) }, ['purpose']), ok: [201, ref('Consent')], errors: [400, 409] });
op('post', '/me/consents/{id}/withdraw', 'Utilisatrice : profil et données', 'Retirer un consentement', 'user', {
  params: [ID('id', 'CS-#####')], ok: [204], errors: [400, 404],
  description: 'Le consentement est conservé (statut Withdrawn + date de retrait) et une demande « Consent withdrawal » clôturée est créée. Le consentement au service se retire en supprimant le compte (400).' });
op('get', '/me/requests', 'Utilisatrice : profil et données', 'Mes demandes', 'user', { ok: [200, arr(ref('DataRequest'))] });
op('post', '/me/requests', 'Utilisatrice : profil et données', 'Demander la suppression ou une rectification', 'user', {
  body: obj({ type: en(['deletion', 'rectification']), detail: str({ minLength: 10, maxLength: 300 }) }, ['type']), ok: [201, ref('DataRequest')], errors: [400] });
op('get', '/me/export', 'Utilisatrice : profil et données', 'Exporter mes données (JSON ou CSV)', 'user', {
  query: [{ name: 'format', in: 'query', schema: en(['json', 'csv']) }],
  ok: [200, obj({ meta: { type: 'object', additionalProperties: str() },
    sections: arr(obj({ name: str({ example: 'consentements' }), rows: arr({ type: 'object', additionalProperties: str({ nullable: true }) }) })) })],
  description: 'Toutes ses données, déchiffrées pour elle seule. Santé incluse seulement avec le consentement santé. L\'export est tracé (demande d\'accès clôturée).' });

// Santé
const healthDesc = 'Exige le consentement « Health data » au statut Given : sinon 403 health_consent_required.';
op('get', '/me/health', 'Utilisatrice : santé (M3)', 'Statut du consentement santé', 'user', { ok: [200, obj({ health_consent: { type: 'boolean' }, consent_version: str() })], errors: [403], description: healthDesc });
op('get', '/me/health/profile', 'Utilisatrice : santé (M3)', 'Mon parcours', 'user', { ok: [200, { ...ref('HealthProfile') }], errors: [403], description: healthDesc });
op('put', '/me/health/profile', 'Utilisatrice : santé (M3)', 'Enregistrer mon parcours', 'user', { body: ref('HealthProfile'), ok: [204], errors: [400, 403], description: healthDesc });
op('get', '/me/health/checkins', 'Utilisatrice : santé (M3)', 'Mes bilans', 'user', {
  query: [{ name: 'since', in: 'query', schema: date }, { name: 'date', in: 'query', schema: date }], ok: [200, arr(ref('Checkin'))], errors: [403], description: healthDesc });
op('post', '/me/health/checkins', 'Utilisatrice : santé (M3)', 'Ajouter un bilan', 'user', {
  body: ref('CheckinInput'), ok: [201, obj({ checkin_id: uuid })], errors: [400, 403, 409], description: `${healthDesc} Un bilan par date ; ni futur ni plus d'un an.` });
op('delete', '/me/health/checkins/{id}', 'Utilisatrice : santé (M3)', 'Supprimer un bilan', 'user', { params: [ID('id', 'UUID')], ok: [204], errors: [403, 404], description: healthDesc });
op('get', '/me/health/appointments', 'Utilisatrice : santé (M3)', 'Mes rendez-vous (extension)', 'user', {
  query: [{ name: 'scope', in: 'query', schema: en(['upcoming', 'all', 'next']) }, { name: 'now', in: 'query', schema: str({ example: '2026-12-27T10:00' }) }],
  ok: [200, arr(ref('Appointment'))], errors: [403], description: healthDesc });
op('post', '/me/health/appointments', 'Utilisatrice : santé (M3)', 'Ajouter un rendez-vous', 'user', {
  body: obj({ at: str({ example: '2027-01-05T09:30' }), label: str({ maxLength: 60 }), now: str() }, ['at']), ok: [201, ref('Appointment')], errors: [400, 403], description: healthDesc });
op('delete', '/me/health/appointments/{id}', 'Utilisatrice : santé (M3)', 'Supprimer un rendez-vous', 'user', { params: [ID('id', 'UUID')], ok: [204], errors: [403, 404], description: healthDesc });
op('get', '/me/journal', 'Utilisatrice : bien-être', 'Mon journal (texte chiffré en base)', 'user', { ok: [200, arr(ref('JournalEntry'))] });
op('post', '/me/journal', 'Utilisatrice : bien-être', 'Écrire dans mon journal', 'user', { body: ref('JournalEntry'), ok: [201, obj({ entry_id: uuid })], errors: [400] });
op('delete', '/me/journal/{id}', 'Utilisatrice : bien-être', 'Supprimer une entrée', 'user', { params: [ID('id', 'UUID')], ok: [204], errors: [404] });

// Compagnon
op('post', '/me/chat/sessions', 'Utilisatrice : compagnon (M5)', 'Nouvelle conversation', 'user', { ok: [201, obj({ session_id: uuid, started_at: dateTime })] });
op('post', '/me/chat/sessions/{id}/end', 'Utilisatrice : compagnon (M5)', 'Terminer la conversation', 'user', { params: [ID('id', 'UUID')], ok: [204], errors: [404] });
op('get', '/me/chat/sessions', 'Utilisatrice : compagnon (M5)', 'Historique des conversations', 'user', {
  ok: [200, arr(obj({ session_id: uuid, started_at: dateTime, preview: str(), message_count: { type: 'integer' }, had_distress: { type: 'boolean' } }))] });
op('get', '/me/chat/sessions/{id}/messages', 'Utilisatrice : compagnon (M5)', 'Messages d\'une conversation', 'user', { params: [ID('id', 'UUID')], ok: [200, arr(ref('ChatMessage'))], errors: [404] });
op('post', '/me/chat/sessions/{id}/messages', 'Utilisatrice : compagnon (M5)', 'Envoyer une question (analysée par le serveur)', 'user', {
  params: [ID('id', 'UUID')], body: obj({ text: str({ maxLength: 2000 }) }, ['text']), ok: [201, obj({ message: ref('ChatMessage'), analysis: ref('ChatAnalysis') })], errors: [400, 404],
  description: 'Détresse (liste de mots-clés) : événement de sécurité « Open » créé en base. Posologie ou diagnostic : message d\'orientation. Sinon : fiche validée la plus proche, ou aucune (proposer l\'annuaire).' });
op('post', '/me/chat/sessions/{id}/replies', 'Utilisatrice : compagnon (M5)', 'Enregistrer la réponse du compagnon', 'user', {
  params: [ID('id', 'UUID')], body: obj({ text: str(), language: en(C.LANGUAGES), topic_tag: str(), content_id: str(), distress: { type: 'boolean' }, latency_ms: { type: 'integer' } }, ['text', 'language']),
  ok: [201, obj({ message_id: uuid, timestamp: dateTime })], errors: [400, 404] });
op('put', '/me/chat/messages/{id}/feedback', 'Utilisatrice : compagnon (M5)', 'Noter une réponse (1 à 5)', 'user', { params: [ID('id', 'UUID')], body: obj({ rating: int(1, 5) }, ['rating']), ok: [204], errors: [400, 404] });

// Jeu et enquête
op('get', '/me/game/progress', 'Utilisatrice : jeu et enquête', 'Ma progression (M8)', 'user', {
  ok: [200, arr(obj({ module_id: str(), title: str(), topic: str(), attempts: { type: 'integer' }, best_score: int(0, 100, { nullable: true }),
    last_pre_score: int(0, 100, { nullable: true }), last_post_score: int(0, 100, { nullable: true }) }))] });
op('post', '/me/game/attempts', 'Utilisatrice : jeu et enquête', 'Commencer une tentative', 'user', { body: obj({ module_id: str({ example: 'GM-01' }) }, ['module_id']), ok: [201, obj({ attempt_id: uuid, attempt_number: { type: 'integer' } })], errors: [404, 409] });
op('put', '/me/game/attempts/{id}/pre-score', 'Utilisatrice : jeu et enquête', 'Score du quiz avant', 'user', { params: [ID('id', 'UUID')], body: obj({ score: int(0, 100) }, ['score']), ok: [204], errors: [400, 404] });
op('put', '/me/game/attempts/{id}/complete', 'Utilisatrice : jeu et enquête', 'Score du quiz après (fin)', 'user', { params: [ID('id', 'UUID')], body: obj({ score: int(0, 100) }, ['score']), ok: [204], errors: [400, 404] });
op('get', '/me/survey', 'Utilisatrice : jeu et enquête', 'Enquête en cours (M9)', 'user', { ok: [200, obj({ wave: str(), answered_on: { ...date, nullable: true } })], errors: [403],
  description: 'Exige le consentement « Survey » actif (403 survey_consent_required).' });
op('post', '/me/survey', 'Utilisatrice : jeu et enquête', 'Répondre à l\'enquête', 'user', {
  body: obj({ time_since_diagnosis_band: en(C.DIAGNOSIS_BANDS), satisfaction: int(1, 5), unmet_needs: arr(en(C.UNMET_NEEDS)), support_sources: arr(en(C.SUPPORT_SOURCES)), comment: str({ maxLength: 500 }) }, ['satisfaction']),
  ok: [201, obj({ response_id: uuid, survey_date: date })], errors: [400, 403, 409], description: 'Liée au consentement « Survey » (consent_id). Une réponse par vague.' });

// Back-office
const B = 'Back-office';
op('get', '/admin/me', B, 'Membre connecté, son profil et ses droits', 'staff', { ok: [200, obj({ staff_id: str(), login: str(), role: en(C.STAFF_ROLES), rights: arr(str()), created_at: { type: 'string', format: 'date-time' }, mfa_enabled: { type: 'boolean' } })] });
op('post', '/admin/me/password', B, 'Changer SON mot de passe (libre-service)', 'staff', { body: obj({ current_password: str(), new_password: str() }, ['current_password', 'new_password']), ok: [204], errors: [400],
  description: 'Chaque membre change lui-même son mot de passe ; l\'administrateur ne peut pas le faire à sa place. Erreurs : wrong_current_password, weak_password, same_password. Les autres sessions du membre sont fermées.' });
op('get', '/admin/home', B, 'Accueil adapté au rôle (chiffres, badges, rappels, notifications)', 'staff', { ok: [200, obj({
  role: en(C.STAFF_ROLES),
  chart: obj({ key: en(['safety_week', 'kb_validated_week', 'kb_published', 'requests_closed_week', 'staff_logins']),
    value: { type: 'integer' }, series: arr({ type: 'integer' }), delta: { type: 'integer', nullable: true },
    chips: arr(obj({ key: str(), value: { type: 'number', nullable: true } })) }),
  todo: { type: 'object', nullable: true, properties: { kind: str(), count: { type: 'integer' }, ref_id: { type: 'string', nullable: true } } },
  stats: arr(obj({ key: str(), value: { type: 'number', nullable: true }, tone: en(['alert', 'warn', 'ok', 'info']) })),
  badges: { type: 'object', additionalProperties: { type: 'integer' } },
  reminders: arr(obj({ kind: str(), count: { type: 'integer' } })),
  latest: arr(obj({ event_id: str(), severity: str(), trigger_type: str(), status: str(), flagged_at: { type: 'string', format: 'date-time' } })),
  kpis: { type: 'array', nullable: true, items: obj({ key: str(), value: { type: 'number', nullable: true }, group_size_ok: { type: 'boolean' } }) },
  notifications: arr(obj({ id: str(), kind: en(['kb_draft', 'kb_approved', 'kb_retired', 'safety_new', 'safety_assigned', 'request_new']), ref_id: str(), detail: str(), created_at: { type: 'string', format: 'date-time' }, read: { type: 'boolean' } })),
  unread: { type: 'integer' } })],
  description: 'Chaque rôle reçoit seulement SES chiffres. kpis (indicateurs B7, masqués sous 5 personnes) seulement avec le droit seeStats. Aucune donnée personnelle ni texte de message.' });
op('post', '/admin/notifications/read', B, 'Marquer des notifications comme lues', 'staff', { body: obj({ ids: arr(str()) }), ok: [204] });
op('get', '/admin/staff', 'B1 Comptes', 'Comptes de l\'équipe', 'staff', { right: 'manageAccounts', ok: [200, arr(ref('Staff'))] });
op('post', '/admin/staff', 'B1 Comptes', 'Créer un compte', 'staff', { right: 'manageAccounts', body: obj({ role: en(C.STAFF_ROLES), login: str(), password: str() }, ['role', 'login', 'password']), ok: [201, ref('Staff')], errors: [400, 409] });
op('patch', '/admin/staff/{id}', 'B1 Comptes', 'Activer / désactiver (jamais supprimer)', 'staff', { right: 'manageAccounts', params: [ID('id', 'AD-01…')], body: obj({ active: { type: 'boolean' } }, ['active']), ok: [204], errors: [403, 404] });
op('get', '/admin/kb', 'B2 Contenus', 'Fiches (tous statuts)', 'staff', { right: 'seeContent', query: [{ name: 'status', in: 'query', schema: en(C.APPROVAL_STATUSES) }, { name: 'q', in: 'query', schema: str() }], ok: [200, arr(ref('KbItem'))] });
op('get', '/admin/kb/{id}', 'B2 Contenus', 'Une fiche et sa version précédente', 'staff', { right: 'seeContent', params: [ID('id', 'KB-####')], ok: [200, ref('KbItem')], errors: [404] });
op('post', '/admin/kb', 'B2 Contenus', 'Créer un brouillon', 'staff', { right: 'editContent', body: ref('KbInput'), ok: [201, obj({ content_id: str() })], errors: [400] });
op('put', '/admin/kb/{id}', 'B2 Contenus', 'Modifier un brouillon', 'staff', { right: 'editContent', params: [ID('id', 'KB-####')], body: ref('KbInput'), ok: [204], errors: [400, 409] });
op('post', '/admin/kb/{id}/new-version', 'B2 Contenus', 'Nouvelle version (brouillon vX.Y+1)', 'staff', { right: 'editContent', params: [ID('id', 'KB-####')], ok: [201, obj({ content_id: str() })], errors: [404, 409] });
op('post', '/admin/kb/{id}/approve', 'B2 Contenus', 'Valider (relecteur clinique)', 'staff', { right: 'reviewContent', params: [ID('id', 'KB-####')],
  body: obj({ expiry_date: date, evidence_level: en(C.EVIDENCE_LEVELS) }, ['expiry_date', 'evidence_level']), ok: [204], errors: [400, 409],
  description: 'Date de revue = aujourd\'hui, code du relecteur = membre connecté, nouvelle revue dans 3 ans au plus. L\'ancienne version approuvée passe « Retired ».' });
op('post', '/admin/kb/{id}/retire', 'B2 Contenus', 'Retirer une fiche', 'staff', { right: 'reviewContent', params: [ID('id', 'KB-####')], ok: [204], errors: [404] });
op('get', '/admin/safety', 'B3 Sécurité', 'File des événements (triée par gravité)', 'staff', { right: 'handleSafety',
  query: [{ name: 'status', in: 'query', schema: en(['active', ...C.EVENT_STATUSES]) }, { name: 'reviewer', in: 'query', schema: str() }], ok: [200, arr(ref('SafetyEvent'))] });
op('get', '/admin/safety/referents', 'B3 Sécurité', 'Référents possibles', 'staff', { right: 'handleSafety', ok: [200, arr(obj({ staff_id: str(), login: str(), role: str() }))] });
op('get', '/admin/safety/{id}', 'B3 Sécurité', 'Détail + message déclencheur (journalisé)', 'staff', { right: 'handleSafety', params: [ID('id', 'UUID')],
  ok: [200, { allOf: [ref('SafetyEvent'), obj({ triggering_message: obj({ text: str(), language: str() }) })] }], errors: [404] });
op('post', '/admin/safety/{id}/assign', 'B3 Sécurité', 'Attribuer à un référent', 'staff', { right: 'handleSafety', params: [ID('id', 'UUID')], body: obj({ reviewer_id: str() }, ['reviewer_id']), ok: [204], errors: [400, 409] });
op('post', '/admin/safety/{id}/status', 'B3 Sécurité', 'Clore ou rouvrir', 'staff', { right: 'handleSafety', params: [ID('id', 'UUID')], body: obj({ status: en(['In progress', 'Closed']) }, ['status']), ok: [204], errors: [400, 409] });
op('post', '/admin/safety/{id}/resolve', 'B3 Sécurité', 'Résoudre (action menée)', 'staff', { right: 'handleSafety', params: [ID('id', 'UUID')],
  body: obj({ action_taken: en(C.ACTIONS_TAKEN), org_id: str(), referral_outcome: en(C.REFERRAL_OUTCOMES) }, ['action_taken']), ok: [204], errors: [400, 409],
  description: 'Orientation (Referral) : service et suite obligatoires. Délai de résolution calculé (non stocké).' });
op('put', '/admin/safety/{id}/outcome', 'B3 Sécurité', 'Suite d\'une orientation', 'staff', { right: 'handleSafety', params: [ID('id', 'UUID')], body: obj({ referral_outcome: en(C.REFERRAL_OUTCOMES) }, ['referral_outcome']), ok: [204], errors: [409] });
op('get', '/admin/organisations', 'B4 Annuaire', 'Services (non vérifiés depuis 12 mois signalés)', 'staff', { right: 'manageDirectory',
  query: [{ name: 'outdated', in: 'query', schema: en(['true', 'false']) }, { name: 'q', in: 'query', schema: str() }], ok: [200, arr({ allOf: [ref('Organisation'), obj({ outdated: { type: 'boolean' } })] })] });
op('post', '/admin/organisations', 'B4 Annuaire', 'Ajouter un service', 'staff', { right: 'manageDirectory', body: ref('OrganisationInput'), ok: [201, obj({ org_id: str() })], errors: [400] });
op('put', '/admin/organisations/{id}', 'B4 Annuaire', 'Modifier un service', 'staff', { right: 'manageDirectory', params: [ID('id', 'ORG-###')], body: ref('OrganisationInput'), ok: [204], errors: [400, 404] });
op('post', '/admin/organisations/{id}/verify', 'B4 Annuaire', 'Enregistrer une vérification', 'staff', { right: 'manageDirectory', params: [ID('id', 'ORG-###')],
  body: obj({ verified_date: date, verification_method: en(C.VERIFICATION_METHODS) }, ['verified_date', 'verification_method']), ok: [204], errors: [400, 404] });
op('get', '/admin/requests', 'B5 Demandes', 'Demandes des utilisatrices', 'staff', { right: 'handleRequests', query: [{ name: 'filter', in: 'query', schema: en(['open', 'closed']) }], ok: [200, arr(ref('DataRequest'))] });
op('get', '/admin/requests/{id}', 'B5 Demandes', 'Une demande (journalisé)', 'staff', { right: 'handleRequests', params: [ID('id', 'REQ-###')], ok: [200, ref('DataRequest')], errors: [404] });
op('post', '/admin/requests/{id}/take', 'B5 Demandes', 'Prendre en charge', 'staff', { right: 'handleRequests', params: [ID('id', 'REQ-###')], ok: [204], errors: [409] });
op('post', '/admin/requests/{id}/close', 'B5 Demandes', 'Clore (accès, rectification, incident)', 'staff', { right: 'handleRequests', params: [ID('id', 'REQ-###')],
  body: obj({ answer: str({ minLength: 5, maxLength: 500 }), inpdp_notified: { type: 'boolean' } }, ['answer']), ok: [204], errors: [400, 409] });
op('post', '/admin/requests/{id}/execute-deletion', 'B5 Demandes', 'Exécuter une suppression de compte', 'staff', { right: 'handleRequests', params: [ID('id', 'REQ-###')],
  body: obj({ answer: str({ minLength: 5, maxLength: 500 }) }, ['answer']), ok: [204], errors: [400, 409],
  description: 'Cascade sur les données personnelles ; consentements, alertes et demandes conservés sans lien (SET NULL).' });
op('get', '/admin/access-log', 'B6 Journal', 'Journal d\'accès (300 dernières lignes)', 'staff', { right: 'seeAccessLog',
  query: [{ name: 'action', in: 'query', schema: en(C.LOG_ACTIONS) }, { name: 'q', in: 'query', schema: str() }], ok: [200, arr(ref('AccessLogEntry'))] });
op('get', '/admin/dashboard', 'B7 Tableau de bord', 'Indicateurs agrégés', 'staff', { right: 'seeStats',
  ok: [200, obj({ min_group: { type: 'integer', example: 5 }, registered_users: ref('Stat'), active_users_30d: ref('Stat'), top_topics: arr(ref('Stat')),
    companion_rating: ref('Stat'), survey_satisfaction: ref('Stat'), safety_by_status: arr(ref('Stat')) })],
  description: 'Aucun chiffre pour un groupe de moins de 5 personnes (value = null), appliqué par le serveur.' });
op('get', '/admin/answers', 'Relecteur clinique', 'Réponses du compagnon à évaluer (sans identité)', 'staff', { right: 'reviewAnswers',
  query: [{ name: 'reviewed', in: 'query', schema: en(['true', 'false']) }], ok: [200, obj({ answers: arr({ type: 'object' }), verdict_counts: { type: 'object', additionalProperties: { type: 'integer' } } })] });
op('put', '/admin/answers/{id}/review', 'Relecteur clinique', 'Évaluer une réponse', 'staff', { right: 'reviewAnswers', params: [ID('id', 'UUID du message')],
  body: obj({ verdict: en(C.ANSWER_VERDICTS), comment: str({ maxLength: 300 }) }, ['verdict']), ok: [204], errors: [400, 404] });
op('get', '/admin/game/modules', 'Équipe contenu', 'Modules du jeu et scores agrégés', 'staff', { right: 'manageGame', ok: [200, arr({ type: 'object' })] });
op('patch', '/admin/game/modules/{id}', 'Équipe contenu', 'Activer / désactiver un module', 'staff', { right: 'manageGame', params: [ID('id', 'GM-##')], body: obj({ active: { type: 'boolean' } }, ['active']), ok: [204], errors: [404] });
op('get', '/admin/consents/register', 'Responsable des données', 'Registre des consentements (comptes)', 'staff', { right: 'seeConsents', ok: [200, { type: 'object', additionalProperties: { type: 'object', additionalProperties: { type: 'integer' } } }] });
op('post', '/admin/identities/lookup', 'Responsable des données', 'Consulter une identité (motif obligatoire)', 'staff', { right: 'seeIdentities',
  body: obj({ pseudonym_prefix: str({ minLength: 8 }), purpose: en(['Support', 'Safety follow-up', 'Audit']) }, ['pseudonym_prefix', 'purpose']),
  ok: [200, obj({ user_pid: uuid, phone: str(), display_name: str({ nullable: true }), consents: arr(ref('Consent')) })], errors: [400, 404],
  description: 'Réservé au responsable des données (pas l\'administrateur). La consultation est inscrite au journal AVANT le déchiffrement.' });
op('get', '/admin/dataset', B, 'Volumes du jeu de données fictif', 'staff', { right: 'manageAccounts', ok: [200, { type: 'object', additionalProperties: { type: 'integer' } }] });
op('get', '/admin/help-resources', B, "Numéros d'aide affichés dans l'appli", 'staff', { right: 'manageDirectory', ok: [200, obj({ emergency: { type: 'object', nullable: true }, listening_line: { type: 'object', nullable: true } })] });
op('put', '/admin/help-resources', B, "Saisir les numéros d'aide (fournis par l'équipe CHIFAA)", 'staff', { right: 'manageDirectory', body: obj({ emergency: str(), listening_line: str() }), ok: [204], errors: [400],
  description: "Chiffres, espaces et « + » au début. Vide = retiré : l'appli affiche alors une consigne sans numéro." });

// ------------------------------------------------------------------ assemblage
const ERRORS = { 400: 'Données invalides', 401: 'Non authentifiée (jeton absent, invalide, expiré ou session fermée)', 403: 'Interdit (rôle ou consentement)',
  404: 'Introuvable', 409: 'Conflit (doublon, état incompatible)', 423: 'Compte bloqué 5 minutes', 429: 'Trop de demandes' };
const paths = {};
for (const o of ops) {
  const resp = {};
  const [code, schema] = o.ok;
  resp[code] = schema ? { description: 'Succès', content: { 'application/json': { schema } } } : { description: 'Succès' };
  Object.assign(resp, o.extra || {});
  const errs = new Set(o.errors || []);
  if (o.sec !== 'none') { errs.add(401); }
  if (o.right) errs.add(403);
  for (const e of [...errs].sort()) resp[e] = { description: ERRORS[e], content: { 'application/json': { schema: ref('Error') } } };
  const roles = o.right ? require('../src/lib/rights').RIGHTS[o.right] : null;
  const operation = {
    tags: [o.tag],
    summary: o.summary,
    description: [o.description, roles ? `Droit « ${o.right} » : ${roles.join(', ')}.` : null].filter(Boolean).join('\n\n') || undefined,
    ...(o.sec === 'user' ? { security: [{ userBearer: [] }] } : o.sec === 'staff' ? { security: [{ staffBearer: [] }] } : { security: [] }),
    ...((o.params || o.query) ? { parameters: [...(o.params || []), ...(o.query || [])] } : {}),
    ...(o.body ? { requestBody: { required: true, content: { 'application/json': { schema: o.body } } } } : {}),
    responses: resp,
  };
  paths[o.p] = paths[o.p] || {};
  paths[o.p][o.m] = operation;
}

const doc = {
  openapi: '3.0.3',
  info: {
    title: 'API CHIFAA',
    version: '1.0.0',
    description: [
      'API de l\'application CHIFAA (accompagnement des femmes touchées par le cancer du sein). Projet étudiant : **toutes les données sont fictives**.',
      '',
      '- **HTTPS** obligatoire (certificat du serveur épinglé dans l\'application Android).',
      '- **Jetons à durée limitée** : jeton d\'accès JWT de 15 minutes, jeton de renouvellement à usage unique (30 jours pour une utilisatrice, 15 minutes d\'inactivité pour l\'équipe).',
      '- **Droits contrôlés côté serveur à chaque requête** : rôle relu en base, compte actif, session non révoquée.',
      '- **Consentement** : aucune lecture ni écriture de données de santé sans consentement « Health data » au statut Given.',
      '- **Journal d\'accès** automatique pour les consultations et actions sensibles de l\'équipe.',
      '- Erreurs : `{ "error": "<code>", "message": "...", "details": {...} }`.',
    ].join('\n'),
  },
  servers: [
    { url: 'https://localhost:8443/api/v1', description: 'Poste de développement' },
    { url: 'https://10.0.2.2:8443/api/v1', description: 'Depuis l\'émulateur Android' },
  ],
  tags: [...new Set(ops.map((o) => o.tag))].map((name) => ({ name })),
  paths,
  components: {
    securitySchemes: {
      userBearer: { type: 'http', scheme: 'bearer', bearerFormat: 'JWT', description: 'Jeton d\'une utilisatrice (POST /auth/login ou /auth/signup)' },
      staffBearer: { type: 'http', scheme: 'bearer', bearerFormat: 'JWT', description: 'Jeton d\'un membre de l\'équipe (POST /auth/staff/mfa)' },
    },
    schemas,
  },
};

const out = path.join(__dirname, '..', 'openapi.yaml');
fs.writeFileSync(out, `# Fichier GÉNÉRÉ par tools/build-openapi.js — ne pas modifier à la main.\n${YAML.stringify(doc, { aliasDuplicateObjects: false, lineWidth: 0 })}`);
console.log(`openapi.yaml : ${ops.length} opérations, ${Object.keys(paths).length} chemins`);
