'use strict';
/**
 * Règles de consentement (section 5) appliquées DANS L'API :
 * aucune lecture ni écriture de données de santé (health_profiles, health_checkins,
 * rendez-vous) sans consentement « Health data » au statut « Given » ; enquête seulement
 * avec un consentement « Survey » actif.
 */
const db = require('../db');
const { forbidden } = require('./errors');
const C = require('./constants');

async function activeConsent(userPid, purpose, client) {
  const r = await (client || db).query(
    `SELECT consent_id, consent_version FROM consents
      WHERE user_pid = $1 AND consent_purpose = $2 AND consent_status = 'Given'
      ORDER BY given_at DESC LIMIT 1`, [userPid, purpose]);
  return r.rows[0] || null;
}

async function requireHealth(userPid, client) {
  const c = await activeConsent(userPid, C.CONSENT_HEALTH, client);
  if (!c) throw forbidden('health_consent_required', 'Consentement « données de santé » requis');
  return c;
}

async function requireSurvey(userPid, client) {
  const c = await activeConsent(userPid, C.CONSENT_SURVEY, client);
  if (!c) throw forbidden('survey_consent_required', 'Consentement « enquête » requis');
  return c;
}

module.exports = { activeConsent, requireHealth, requireSurvey };
