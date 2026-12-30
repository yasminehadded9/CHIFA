'use strict';
/** Jeu éducatif (M8) et enquête de satisfaction (M9) de l'utilisatrice connectée. */
const express = require('express');
const db = require('../db');
const v = require('../lib/validation');
const C = require('../lib/constants');
const { requireSurvey } = require('../lib/consent');
const { notFound, conflict, bad } = require('../lib/errors');
const { uuid } = require('./health');

const CURRENT_WAVE = 'W1';

module.exports.gameRoutes = function gameRoutes() {
  const r = express.Router();

  /** GET /me/game/progress : progression par module actif. */
  r.get('/progress', async (req, res) => {
    res.json(await db.many(
      `SELECT m.module_id, m.title, m.topic,
              COUNT(a.*) FILTER (WHERE a.completion_status = 'Completed')::int AS attempts,
              MAX(a.quiz_score) FILTER (WHERE a.completion_status = 'Completed') AS best_score,
              (SELECT l.pre_score FROM game_attempts l WHERE l.user_pid = $1 AND l.module_id = m.module_id
                 AND l.completion_status = 'Completed' ORDER BY l.attempt_number DESC LIMIT 1) AS last_pre_score,
              (SELECT l.quiz_score FROM game_attempts l WHERE l.user_pid = $1 AND l.module_id = m.module_id
                 AND l.completion_status = 'Completed' ORDER BY l.attempt_number DESC LIMIT 1) AS last_post_score
         FROM game_modules m LEFT JOIN game_attempts a ON a.module_id = m.module_id AND a.user_pid = $1
        WHERE m.active GROUP BY m.module_id ORDER BY m.module_id`, [req.userPid]));
  });

  /** POST /me/game/attempts { module_id } : nouvelle tentative (numérotée). */
  r.post('/attempts', async (req, res) => {
    const moduleId = String(req.body.module_id || '');
    const row = await db.tx(async (client) => {
      const m = (await client.query('SELECT active FROM game_modules WHERE module_id = $1', [moduleId])).rows[0];
      if (!m) throw notFound('module_not_found');
      if (!m.active) throw conflict('module_inactive', 'Module désactivé par l\'équipe contenu');
      await client.query('SELECT pg_advisory_xact_lock(hashtext($1))', [`${req.userPid}:${moduleId}`]);
      const n = (await client.query(
        'SELECT COALESCE(MAX(attempt_number), 0) + 1 AS n FROM game_attempts WHERE user_pid = $1 AND module_id = $2',
        [req.userPid, moduleId])).rows[0].n;
      return (await client.query(
        `INSERT INTO game_attempts (user_pid, module_id, attempt_number, completion_status)
         VALUES ($1, $2, $3, 'Started') RETURNING attempt_id, attempt_number`, [req.userPid, moduleId, n])).rows[0];
    });
    res.status(201).json(row);
  });

  /** PUT /me/game/attempts/{id}/pre-score { score 0–100 } */
  r.put('/attempts/:id/pre-score', async (req, res) => {
    const score = v.int(req.body.score, 'score', { min: 0, max: 100 });
    const out = await db.query(
      "UPDATE game_attempts SET pre_score = $3 WHERE attempt_id = $1 AND user_pid = $2 AND completion_status = 'Started'",
      [uuid(req.params.id), req.userPid, score]);
    if (!out.rowCount) throw notFound('attempt_not_found');
    res.status(204).end();
  });

  /** PUT /me/game/attempts/{id}/complete { score 0–100 } */
  r.put('/attempts/:id/complete', async (req, res) => {
    const score = v.int(req.body.score, 'score', { min: 0, max: 100 });
    const out = await db.query(
      `UPDATE game_attempts SET quiz_score = $3, completion_status = 'Completed', completed_at = now()
        WHERE attempt_id = $1 AND user_pid = $2 AND completion_status = 'Started'`,
      [uuid(req.params.id), req.userPid, score]);
    if (!out.rowCount) throw notFound('attempt_not_found');
    res.status(204).end();
  });

  return r;
};

module.exports.surveyRoutes = function surveyRoutes() {
  const r = express.Router();

  // Enquête : seulement avec le consentement « Survey » actif (M9)
  r.use(async (req, res, next) => {
    req.surveyConsent = await requireSurvey(req.userPid);
    next();
  });

  /** GET /me/survey : vague en cours et date de réponse (null = pas encore répondu). */
  r.get('/', async (req, res) => {
    const row = await db.one('SELECT survey_date FROM survey_responses WHERE user_pid = $1 AND survey_wave = $2',
      [req.userPid, CURRENT_WAVE]);
    res.json({ wave: CURRENT_WAVE, answered_on: row ? row.survey_date : null });
  });

  /**
   * POST /me/survey { time_since_diagnosis_band?, satisfaction 1–5, unmet_needs[], support_sources[], comment? }
   * Une réponse par vague. « Other » dans les besoins exige un commentaire.
   */
  r.post('/', async (req, res) => {
    const b = req.body || {};
    const band = v.oneOf(b.time_since_diagnosis_band, C.DIAGNOSIS_BANDS, 'time_since_diagnosis_band', { optional: true });
    const satisfaction = v.int(b.satisfaction, 'satisfaction', { min: 1, max: 5 });
    const needs = [...new Set(Array.isArray(b.unmet_needs) ? b.unmet_needs : [])];
    const sources = [...new Set(Array.isArray(b.support_sources) ? b.support_sources : [])];
    needs.forEach((n) => v.oneOf(n, C.UNMET_NEEDS, 'unmet_needs'));
    sources.forEach((s) => v.oneOf(s, C.SUPPORT_SOURCES, 'support_sources'));
    const comment = v.text(b.comment, 'comment', { max: 500, optional: true });
    if (needs.includes('Other') && !comment) throw bad('other_needs_detail', 'Précisez le besoin « Autre » dans le commentaire');
    const row = await db.tx(async (client) => {
      const exists = await client.query('SELECT 1 FROM survey_responses WHERE user_pid = $1 AND survey_wave = $2', [req.userPid, CURRENT_WAVE]);
      if (exists.rowCount) throw conflict('already_answered', 'Vous avez déjà répondu à cette enquête');
      const resp = (await client.query(
        `INSERT INTO survey_responses (user_pid, consent_id, survey_wave, survey_date, time_since_diagnosis_band,
                                       chifaa_satisfaction, open_comments)
         VALUES ($1, $2, $3, CURRENT_DATE, $4, $5, $6) RETURNING response_id, survey_date`,
        [req.userPid, req.surveyConsent.consent_id, CURRENT_WAVE, band, satisfaction, comment])).rows[0];
      for (const n of needs) await client.query('INSERT INTO survey_unmet_needs (response_id, need) VALUES ($1, $2)', [resp.response_id, n]);
      for (const s of sources) await client.query('INSERT INTO survey_support_sources (response_id, source) VALUES ($1, $2)', [resp.response_id, s]);
      return resp;
    });
    res.status(201).json(row);
  });

  return r;
};
