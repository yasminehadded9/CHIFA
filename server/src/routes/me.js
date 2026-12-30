'use strict';
/**
 * Espace de l'utilisatrice connectée : profil (M2), consentements, demandes et export (M7).
 * Chaque route ne lit et n'écrit QUE les données de l'utilisatrice du jeton (req.userPid).
 */
const express = require('express');
const db = require('../db');
const crypto = require('../lib/crypto');
const v = require('../lib/validation');
const C = require('../lib/constants');
const { activeConsent } = require('../lib/consent');
const notify = require('../lib/notify');
const { notFound, conflict, bad } = require('../lib/errors');

const DETAIL_PREFIX = 'Demande : ';

async function insertRequest(client, userPid, type, outcome, closed) {
  return (await client.query(
    `INSERT INTO data_requests (user_pid, record_type, received_at, closed_at, outcome)
     VALUES ($1, $2, CURRENT_DATE, ${closed ? 'CURRENT_DATE' : 'NULL'}, $3)
     RETURNING request_id, record_type, received_at, closed_at, outcome`, [userPid, type, outcome])).rows[0];
}

module.exports = function meRoutes() {
  const r = express.Router();

  /** GET /me : profil, prénom (déchiffré pour elle seule) et consentements actifs. */
  r.get('/', async (req, res) => {
    const u = await db.one(
      `SELECT u.user_pid, u.age_band, u.governorate, u.preferred_language, u.registration_date,
              u.last_active_date, i.display_name_enc
         FROM users u LEFT JOIN identities i ON i.user_pid = u.user_pid WHERE u.user_pid = $1`, [req.userPid]);
    if (!u) throw notFound('no_account');
    const given = await db.many(
      "SELECT DISTINCT consent_purpose FROM consents WHERE user_pid = $1 AND consent_status = 'Given'", [req.userPid]);
    res.json({
      user_pid: u.user_pid,
      age_band: u.age_band,
      governorate: u.governorate,
      preferred_language: u.preferred_language,
      registration_date: u.registration_date,
      last_active_date: u.last_active_date,
      display_name: u.display_name_enc ? crypto.decrypt(u.display_name_enc) : null,
      given_consents: given.map((g) => g.consent_purpose),
    });
  });

  /**
   * PATCH /me/profile { age_band, governorate, preferred_language, display_name? }
   * Le prénom (facultatif) est chiffré dans identities ; null ou vide l'efface. Absent : inchangé.
   */
  r.patch('/profile', async (req, res) => {
    const b = req.body || {};
    const values = [req.userPid, v.oneOf(b.age_band, C.AGE_BANDS, 'age_band'), v.oneOf(b.governorate, C.GOVERNORATES, 'governorate'),
      v.oneOf(b.preferred_language, C.LANGUAGES, 'preferred_language')];
    let name;
    if ('display_name' in b) {
      const check = v.displayNameResult(b.display_name);
      if (check !== 'OK' && check !== 'EMPTY_OPTIONAL') throw bad('invalid_display_name', 'Prénom invalide', { reason: check });
      name = check === 'OK' ? String(b.display_name).trim().replace(/\s+/g, ' ') : null;
    }
    await db.tx(async (client) => {
      await client.query('UPDATE users SET age_band = $2, governorate = $3, preferred_language = $4 WHERE user_pid = $1', values);
      if (name !== undefined) {
        await client.query('UPDATE identities SET display_name_enc = $2 WHERE user_pid = $1', [req.userPid, name ? crypto.encrypt(name) : null]);
      }
    });
    res.status(204).end();
  });

  // ------------------------------------------------------- consentements

  r.get('/consents', async (req, res) => {
    res.json(await db.many(
      `SELECT consent_id, consent_purpose AS purpose, consent_version AS version, consent_status AS status,
              given_at, withdrawn_at, capture_method
         FROM consents WHERE user_pid = $1 ORDER BY given_at DESC, consent_id DESC`, [req.userPid]));
  });

  /** POST /me/consents { purpose } : donner (ou redonner) un consentement. */
  r.post('/consents', async (req, res) => {
    const purpose = v.oneOf(req.body.purpose, C.CONSENT_PURPOSES, 'purpose');
    if (await activeConsent(req.userPid, purpose)) throw conflict('already_given', 'Consentement déjà donné');
    const row = (await db.query(
      `INSERT INTO consents (user_pid, consent_purpose, consent_version, consent_status, given_at, capture_method)
       VALUES ($1, $2, $3, 'Given', now(), 'In-app')
       RETURNING consent_id, consent_purpose AS purpose, consent_version AS version, consent_status AS status,
                 given_at, withdrawn_at, capture_method`, [req.userPid, purpose, C.CONSENT_TEXT_VERSION])).rows[0];
    res.status(201).json(row);
  });

  /**
   * POST /me/consents/{id}/withdraw : le consentement n'est PAS supprimé (preuve) :
   * statut Withdrawn + date de retrait, et une demande « Consent withdrawal » clôturée.
   */
  r.post('/consents/:id/withdraw', async (req, res) => {
    const id = req.params.id;
    await db.tx(async (client) => {
      const row = (await client.query(
        `UPDATE consents SET consent_status = 'Withdrawn', withdrawn_at = now()
          WHERE consent_id = $1 AND user_pid = $2 AND consent_status = 'Given' RETURNING consent_purpose`,
        [id, req.userPid])).rows[0];
      if (!row) throw notFound('consent_not_active', 'Consentement introuvable ou déjà retiré');
      if (row.consent_purpose === C.CONSENT_SERVICE) {
        throw bad('service_consent_locked', 'Le consentement au service se retire en supprimant le compte');
      }
      await insertRequest(client, req.userPid, 'Consent withdrawal', `Retrait en libre-service (${id})`, true);
    });
    res.status(204).end();
  });

  // ------------------------------------------------------------ demandes

  r.get('/requests', async (req, res) => {
    res.json(await db.many(
      `SELECT request_id, record_type, received_at, closed_at, outcome, inpdp_notified
         FROM data_requests WHERE user_pid = $1 ORDER BY received_at DESC, request_id DESC`, [req.userPid]));
  });

  /**
   * POST /me/requests { type: "deletion" | "rectification", detail? }
   * Suppression : une seule demande en cours. Rectification : 10 à 300 caractères.
   */
  r.post('/requests', async (req, res) => {
    const type = v.oneOf(req.body.type, ['deletion', 'rectification'], 'type');
    const row = await db.tx(async (client) => {
      if (type === 'deletion') {
        const open = (await client.query(
          `SELECT request_id, record_type, received_at, closed_at, outcome FROM data_requests
            WHERE user_pid = $1 AND record_type = 'Deletion request' AND closed_at IS NULL`, [req.userPid])).rows[0];
        if (open) return open;   // pas de doublon
        const created = await insertRequest(client, req.userPid, 'Deletion request', null, false);
        await notify.toRole('Data steward', 'request_new', created.request_id, 'Deletion request', client);
        return created;
      }
      const detail = v.text(req.body.detail, 'detail', { min: 10, max: 300 });
      const created = await insertRequest(client, req.userPid, 'Rectification', DETAIL_PREFIX + detail, false);
      await notify.toRole('Data steward', 'request_new', created.request_id, 'Rectification', client);
      return created;
    });
    res.status(201).json(row);
  });

  // ------------------------------------------------------------- export

  /**
   * GET /me/export?format=json|csv : toutes ses données (portabilité). L'export est
   * enregistré comme demande d'accès clôturée. Les données de santé ne sont incluses
   * qu'avec le consentement santé actif. Le format final (JSON ou CSV) est produit par l'appli.
   */
  r.get('/export', async (req, res) => {
    const format = v.oneOf(req.query.format || 'json', ['json', 'csv'], 'format');
    const pid = req.userPid;
    const rows = (sql) => db.many(sql, [pid]).then((list) => list.map(stringify));
    const sections = {};
    sections.profil = await rows(`SELECT user_pid, age_band, governorate, preferred_language, access_channel,
      registration_date, last_active_date FROM users WHERE user_pid = $1`);
    const id = await db.one('SELECT phone_number_enc, display_name_enc, created_at FROM identities WHERE user_pid = $1', [pid]);
    sections.identite = id ? [{
      phone_number: crypto.decrypt(id.phone_number_enc),
      display_name: id.display_name_enc ? crypto.decrypt(id.display_name_enc) : null,
      created_at: id.created_at,
    }] : [];
    sections.consentements = await rows(`SELECT consent_id, consent_purpose, consent_version, consent_status,
      given_at, withdrawn_at, capture_method FROM consents WHERE user_pid = $1 ORDER BY given_at`);
    if (await activeConsent(pid, C.CONSENT_HEALTH)) {
      sections.parcours_sante = await rows(`SELECT cancer_type, care_phase, diagnosis_period_band, diagnosis_year,
        facility_type, fertility_info_interest, health_consent_version, updated_at FROM health_profiles WHERE user_pid = $1`);
      sections.traitements = await rows('SELECT treatment_type FROM health_profile_treatments WHERE user_pid = $1');
      sections.bilans = await rows(`SELECT h.checkin_date, h.mood,
          string_agg(e.side_effect || CASE WHEN e.intensity IS NULL THEN '' ELSE ':' || e.intensity END, ', '
                     ORDER BY e.side_effect) AS side_effects
        FROM health_checkins h LEFT JOIN checkin_side_effects e ON e.checkin_id = h.checkin_id
        WHERE h.user_pid = $1 GROUP BY h.checkin_id, h.checkin_date, h.mood ORDER BY h.checkin_date`);
      sections.rendez_vous = await rows(
        'SELECT appointment_at, label FROM appointments WHERE user_pid = $1 ORDER BY appointment_at');
    } else {
      sections.sante = [{ information: 'Données de santé non exportées : consentement santé inactif' }];
    }
    sections.conversations = await rows(`SELECT session_id, channel, started_at, ended_at FROM chat_sessions
      WHERE user_pid = $1 ORDER BY started_at`);
    sections.messages = await rows(`SELECT m.session_id, m.message_timestamp, m.sender_role, m.message_text,
        m.detected_language, m.topic_tag, m.content_id, m.user_feedback
      FROM messages m JOIN chat_sessions s ON s.session_id = m.session_id
      WHERE s.user_pid = $1 ORDER BY m.message_timestamp`);
    sections.jeu_tentatives = await rows(`SELECT module_id, attempt_number, pre_score, quiz_score, completion_status,
      completed_at FROM game_attempts WHERE user_pid = $1 ORDER BY module_id, attempt_number`);
    sections.enquete = await rows(`SELECT r.survey_wave, r.survey_date, r.time_since_diagnosis_band,
        r.chifaa_satisfaction, r.open_comments,
        (SELECT string_agg(need, ', ' ORDER BY need) FROM survey_unmet_needs n WHERE n.response_id = r.response_id) AS unmet_needs,
        (SELECT string_agg(source, ', ' ORDER BY source) FROM survey_support_sources x WHERE x.response_id = r.response_id) AS support_sources
      FROM survey_responses r WHERE r.user_pid = $1`);
    const journal = await db.many(
      'SELECT entry_date, mood, entry_text_enc FROM journal_entries WHERE user_pid = $1 ORDER BY entry_date, created_at', [pid]);
    sections.journal = journal.map((j) => ({
      entry_date: j.entry_date, mood: j.mood === null ? null : String(j.mood), text: crypto.decrypt(j.entry_text_enc),
    }));
    // Trace de l'export (demande d'accès clôturée), AVANT de lister les demandes
    await insertRequest(db.pool, pid, 'Access request', `Export ${format.toUpperCase()} en libre-service`, true);
    sections.demandes = await rows(`SELECT request_id, record_type, received_at, closed_at, outcome
      FROM data_requests WHERE user_pid = $1 ORDER BY received_at, request_id`);
    res.json({
      meta: {
        application: 'CHIFAA',
        export_date_utc: new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'),
        user_pid: pid,
        note: 'Données fictives de démonstration (projet étudiant)',
      },
      // Tableau ordonné (l'ordre des rubriques est conservé dans le fichier exporté)
      sections: Object.entries(sections).map(([name, rows]) => ({ name, rows })),
    });
  });

  return r;
};

/** Toutes les valeurs en texte (null conservé), comme l'export de l'application. */
function stringify(row) {
  const out = {};
  for (const [k, val] of Object.entries(row)) {
    if (val === null || val === undefined) out[k] = null;
    else if (typeof val === 'boolean') out[k] = val ? '1' : '0';
    else out[k] = String(val);
  }
  return out;
}

module.exports.insertRequest = insertRequest;
