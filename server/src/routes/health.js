'use strict';
/**
 * Espace santé (M3) et extensions (rendez-vous, journal).
 * TOUTES les routes santé exigent le consentement « Health data » au statut « Given » :
 * sinon 403 health_consent_required, même pour une simple lecture (section 5).
 */
const express = require('express');
const db = require('../db');
const crypto = require('../lib/crypto');
const v = require('../lib/validation');
const C = require('../lib/constants');
const { requireHealth } = require('../lib/consent');
const { bad, conflict, notFound } = require('../lib/errors');

const PROFILE_FIELDS = `cancer_type, care_phase, diagnosis_period_band, diagnosis_year, facility_type,
  fertility_info_interest, health_consent_version, updated_at`;

async function checkinsOf(userPid, whereExtra = '', params = []) {
  const rows = await db.many(
    `SELECT h.checkin_id, h.checkin_date, h.mood,
            COALESCE(json_agg(json_build_object('side_effect', e.side_effect, 'intensity', e.intensity)
                     ORDER BY e.side_effect) FILTER (WHERE e.side_effect IS NOT NULL), '[]') AS effects
       FROM health_checkins h LEFT JOIN checkin_side_effects e ON e.checkin_id = h.checkin_id
      WHERE h.user_pid = $1 ${whereExtra}
      GROUP BY h.checkin_id ORDER BY h.checkin_date DESC`, [userPid, ...params]);
  return rows.map((r) => ({ checkin_id: r.checkin_id, date: r.checkin_date, mood: r.mood, side_effects: r.effects }));
}

module.exports = function healthRoutes() {
  const r = express.Router();

  // Le consentement santé est vérifié pour TOUTES les routes de ce routeur
  r.use(async (req, res, next) => {
    req.healthConsent = await requireHealth(req.userPid);
    next();
  });

  /** GET /me/health : statut (la présence de la réponse prouve le consentement actif). */
  r.get('/', async (req, res) => {
    res.json({ health_consent: true, consent_version: req.healthConsent.consent_version });
  });

  // ------------------------------------------------------- mon parcours

  r.get('/profile', async (req, res) => {
    const p = await db.one(`SELECT ${PROFILE_FIELDS} FROM health_profiles WHERE user_pid = $1`, [req.userPid]);
    if (!p) return res.json(null);
    const t = await db.many('SELECT treatment_type FROM health_profile_treatments WHERE user_pid = $1 ORDER BY treatment_type', [req.userPid]);
    res.json({ ...p, treatments: t.map((x) => x.treatment_type) });
  });

  /**
   * PUT /me/health/profile : chaque champ accepte « Prefer not to say » (ou null = pas de réponse).
   * { cancer_type, care_phase, diagnosis_period_band, diagnosis_year, facility_type,
   *   fertility_info_interest, treatments: [] }
   */
  r.put('/profile', async (req, res) => {
    const b = req.body || {};
    const year = v.int(b.diagnosis_year, 'diagnosis_year', { min: 1950, max: new Date().getUTCFullYear(), optional: true });
    const treatments = Array.isArray(b.treatments) ? [...new Set(b.treatments)] : [];
    treatments.forEach((t) => v.oneOf(t, C.TREATMENT_TYPES, 'treatments'));
    const values = [
      req.userPid,
      v.oneOf(b.cancer_type, C.CANCER_TYPES, 'cancer_type', { optional: true }),
      v.oneOf(b.care_phase, C.CARE_PHASES, 'care_phase', { optional: true }),
      v.oneOf(b.diagnosis_period_band, C.DIAGNOSIS_BANDS, 'diagnosis_period_band', { optional: true }),
      year,
      v.oneOf(b.facility_type, C.FACILITY_TYPES, 'facility_type', { optional: true }),
      v.bool(b.fertility_info_interest, 'fertility_info_interest', { optional: true }),
      req.healthConsent.consent_version,
    ];
    await db.tx(async (client) => {
      await client.query(
        `INSERT INTO health_profiles (user_pid, cancer_type, care_phase, diagnosis_period_band, diagnosis_year,
                                      facility_type, fertility_info_interest, health_consent_version, updated_at)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, now())
         ON CONFLICT (user_pid) DO UPDATE SET cancer_type = $2, care_phase = $3, diagnosis_period_band = $4,
           diagnosis_year = $5, facility_type = $6, fertility_info_interest = $7, health_consent_version = $8,
           updated_at = now()`, values);
      await client.query('DELETE FROM health_profile_treatments WHERE user_pid = $1', [req.userPid]);
      for (const t of treatments) {
        await client.query('INSERT INTO health_profile_treatments (user_pid, treatment_type) VALUES ($1, $2)', [req.userPid, t]);
      }
    });
    res.status(204).end();
  });

  // ------------------------------------------------------------- bilans

  /** GET /me/health/checkins?since=AAAA-MM-JJ&date=AAAA-MM-JJ */
  r.get('/checkins', async (req, res) => {
    if (req.query.date) {
      const d = v.date(req.query.date, 'date');
      return res.json(await checkinsOf(req.userPid, 'AND h.checkin_date = $2', [d]));
    }
    if (req.query.since) {
      const d = v.date(req.query.since, 'since');
      return res.json(await checkinsOf(req.userPid, 'AND h.checkin_date >= $2', [d]));
    }
    res.json(await checkinsOf(req.userPid));
  });

  /**
   * POST /me/health/checkins { date, mood (1–5), intensities: { "Fatigue": 3, ... } (0–3) }
   * Un seul bilan par date (409). Intensité 0 = effet non ressenti (non enregistré).
   */
  r.post('/checkins', async (req, res) => {
    const b = req.body || {};
    const date = v.checkinDate(b.date);
    const mood = v.int(b.mood, 'mood', { min: 1, max: 5 });
    const intensities = b.intensities && typeof b.intensities === 'object' ? b.intensities : {};
    const effects = [];
    for (const [effect, level] of Object.entries(intensities)) {
      v.oneOf(effect, C.SIDE_EFFECTS, 'side_effect');
      const l = v.int(level, `intensity ${effect}`, { min: 0, max: 3 });
      if (l > 0) effects.push([effect, l]);
    }
    const row = await db.tx(async (client) => {
      const exists = await client.query('SELECT 1 FROM health_checkins WHERE user_pid = $1 AND checkin_date = $2', [req.userPid, date]);
      if (exists.rowCount) throw conflict('checkin_exists', 'Un bilan existe déjà pour cette date');
      const c = (await client.query(
        'INSERT INTO health_checkins (user_pid, checkin_date, mood) VALUES ($1, $2, $3) RETURNING checkin_id',
        [req.userPid, date, mood])).rows[0];
      for (const [effect, l] of effects) {
        await client.query('INSERT INTO checkin_side_effects (checkin_id, side_effect, intensity) VALUES ($1, $2, $3)',
          [c.checkin_id, effect, l]);
      }
      return c;
    });
    res.status(201).json({ checkin_id: row.checkin_id });
  });

  r.delete('/checkins/:id', async (req, res) => {
    const out = await db.query('DELETE FROM health_checkins WHERE checkin_id = $1::uuid AND user_pid = $2', [uuid(req.params.id), req.userPid]);
    if (!out.rowCount) throw notFound('checkin_not_found');
    res.status(204).end();
  });

  // ------------------------------------------------- rendez-vous (extension)

  /** GET /me/health/appointments?scope=upcoming|all|next ; now=AAAA-MM-JJTHH:MM (heure locale du téléphone) */
  r.get('/appointments', async (req, res) => {
    const scope = v.oneOf(req.query.scope || 'upcoming', ['upcoming', 'all', 'next'], 'scope');
    const now = localNow(req.query.now);
    let sql = 'SELECT appointment_id, appointment_at AS at, label FROM appointments WHERE user_pid = $1';
    const params = [req.userPid];
    if (scope !== 'all') {
      sql += ' AND appointment_at >= $2::timestamp';
      params.push(now);
    }
    sql += ' ORDER BY appointment_at';
    if (scope === 'next') sql += ' LIMIT 1';
    res.json(await db.many(sql, params));
  });

  /** POST /me/health/appointments { at: "AAAA-MM-JJTHH:MM" (heure locale), label?, now } */
  r.post('/appointments', async (req, res) => {
    const a = v.appointment(req.body.at, req.body.label, localNow(req.body.now));
    const row = await db.one(
      `INSERT INTO appointments (user_pid, appointment_at, label) VALUES ($1, $2::timestamp, $3)
       RETURNING appointment_id, appointment_at AS at, label`, [req.userPid, a.when, a.label]);
    res.status(201).json(row);
  });

  r.delete('/appointments/:id', async (req, res) => {
    const out = await db.query('DELETE FROM appointments WHERE appointment_id = $1::uuid AND user_pid = $2', [uuid(req.params.id), req.userPid]);
    if (!out.rowCount) throw notFound('appointment_not_found');
    res.status(204).end();
  });

  return r;
};

/** Journal de bien-être (extension) : pas une donnée de santé, mais texte chiffré. */
module.exports.journalRoutes = function journalRoutes() {
  const r = express.Router();

  r.get('/', async (req, res) => {
    const rows = await db.many(
      `SELECT entry_id, entry_date, mood, entry_text_enc FROM journal_entries
        WHERE user_pid = $1 ORDER BY entry_date DESC, created_at DESC`, [req.userPid]);
    res.json(rows.map((e) => ({ entry_id: e.entry_id, date: e.entry_date, mood: e.mood, text: crypto.decrypt(e.entry_text_enc) })));
  });

  /** POST /me/journal { date, mood?, text (3–1000) } */
  r.post('/', async (req, res) => {
    const date = v.date(req.body.date, 'date');
    if (date > v.addDays(v.todayUtc(), 1)) throw bad('date_in_future', 'Date dans le futur');
    const mood = v.int(req.body.mood, 'mood', { min: 1, max: 5, optional: true });
    const text = v.text(req.body.text, 'text', { min: 3, max: 1000 });
    const row = await db.one(
      'INSERT INTO journal_entries (user_pid, entry_date, mood, entry_text_enc) VALUES ($1, $2, $3, $4) RETURNING entry_id',
      [req.userPid, date, mood, crypto.encrypt(text)]);
    res.status(201).json(row);
  });

  r.delete('/:id', async (req, res) => {
    const out = await db.query('DELETE FROM journal_entries WHERE entry_id = $1::uuid AND user_pid = $2', [uuid(req.params.id), req.userPid]);
    if (!out.rowCount) throw notFound('entry_not_found');
    res.status(204).end();
  });

  return r;
};

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function uuid(s) {
  if (!UUID_RE.test(String(s))) throw notFound('not_found');
  return s;
}

/** Heure locale du téléphone 'AAAA-MM-JJTHH:MM' (les rendez-vous sont en heure locale). */
function localNow(raw) {
  if (typeof raw === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(raw)) return raw;
  // Par défaut : heure de Tunis (UTC+1, sans heure d'été)
  return new Date(Date.now() + 3600 * 1000).toISOString().slice(0, 16);
}

module.exports.uuid = uuid;
