'use strict';
/**
 * Authentification.
 *  Utilisatrices (M1) : code SMS simulé -> inscription ou connexion -> jetons.
 *  Équipe (B1)       : identifiant + mot de passe (bcrypt) -> double authentification simulée -> jetons.
 */
const express = require('express');
const bcrypt = require('bcryptjs');
const db = require('../db');
const auth = require('../lib/auth');
const audit = require('../lib/audit');
const crypto = require('../lib/crypto');
const v = require('../lib/validation');
const C = require('../lib/constants');
const { HttpError, bad, conflict, notFound, unauthorized, forbidden } = require('../lib/errors');

const BCRYPT_COST = 10;

module.exports = function authRoutes(cfg) {
  const r = express.Router();

  /** Code SMS montré seulement en mode simulé (aucun SMS réel n'est envoyé). */
  const smsPayload = (ch) => ({
    challenge_id: ch.id,
    expires_in: ch.expiresIn,
    ...(cfg.simulatedSms ? { simulated_code: ch.code } : {}),
  });

  // ------------------------------------------------------ utilisatrices

  /**
   * POST /auth/otp  { phone, purpose: "signup" | "login" }
   * signup : refusé si le numéro a déjà un compte ; login : refusé s'il n'en a pas.
   */
  r.post('/otp', async (req, res) => {
    const phone = v.requirePhone(req.body.phone);
    const purpose = v.oneOf(req.body.purpose, ['signup', 'login'], 'purpose');
    const exists = await db.one('SELECT 1 FROM identities WHERE phone_hash = $1', [crypto.phoneHash(phone)]);
    if (purpose === 'signup' && exists) throw conflict('phone_already_registered', 'Ce numéro a déjà un compte');
    if (purpose === 'login' && !exists) throw notFound('no_account', 'Aucun compte pour ce numéro');
    const ch = auth.newChallenge(`otp-${purpose}`, phone, { phone });
    res.status(201).json(smsPayload(ch));
  });

  /** Date d'accord envoyée par l'application (moment du « J'accepte ») : 24 h max., pas dans le futur. */
  function consentDate(iso) {
    const now = Date.now();
    const t = iso ? Date.parse(iso) : NaN;
    if (Number.isNaN(t) || t > now + 5 * 60 * 1000 || t < now - 24 * 3600 * 1000) return new Date(now).toISOString();
    return new Date(t).toISOString();
  }

  /**
   * POST /auth/signup
   * { challenge_id, code, age_confirmed_18plus: true,
   *   consents: { service_at, health_at?, survey_at? },
   *   profile: { age_band, governorate, preferred_language }, display_name? }
   */
  r.post('/signup', async (req, res) => {
    const b = req.body || {};
    // Validations AVANT de consommer le code
    if (b.age_confirmed_18plus !== true) throw forbidden('age_not_confirmed', 'Réservé aux personnes de 18 ans et plus');
    const consents = b.consents || {};
    if (!consents.service_at) throw bad('service_consent_required', 'Le consentement au service est obligatoire');
    const p = b.profile || {};
    const ageBand = v.oneOf(p.age_band, C.AGE_BANDS, 'age_band');
    const gov = v.oneOf(p.governorate, C.GOVERNORATES, 'governorate');
    const lang = v.oneOf(p.preferred_language, C.LANGUAGES, 'preferred_language');
    const nameCheck = v.displayNameResult(b.display_name);
    if (nameCheck !== 'OK' && nameCheck !== 'EMPTY_OPTIONAL') throw bad('invalid_display_name', 'Prénom invalide', { reason: nameCheck });
    const displayName = nameCheck === 'OK' ? String(b.display_name).trim().replace(/\s+/g, ' ') : null;

    const ch = auth.checkChallenge('otp-signup', b.challenge_id, b.code);
    const phone = ch.payload.phone;

    const result = await db.tx(async (client) => {
      const hash = crypto.phoneHash(phone);
      if ((await client.query('SELECT 1 FROM identities WHERE phone_hash = $1', [hash])).rowCount) {
        throw conflict('phone_already_registered', 'Ce numéro a déjà un compte');
      }
      const user = (await client.query(
        `INSERT INTO users (age_band, governorate, preferred_language, access_channel, age_confirmed_18plus,
                            registration_date, last_active_date)
         VALUES ($1, $2, $3, 'App', TRUE, CURRENT_DATE, CURRENT_DATE) RETURNING user_pid`,
        [ageBand, gov, lang])).rows[0];
      await client.query(
        `INSERT INTO identities (user_pid, phone_number_enc, phone_hash, display_name_enc)
         VALUES ($1, $2, $3, $4)`,
        [user.user_pid, crypto.encrypt(phone), hash, displayName ? crypto.encrypt(displayName) : null]);
      const give = (purpose, at) => client.query(
        `INSERT INTO consents (user_pid, consent_purpose, consent_version, consent_status, given_at, capture_method)
         VALUES ($1, $2, $3, 'Given', $4, 'In-app')`,
        [user.user_pid, purpose, C.CONSENT_TEXT_VERSION, consentDate(at)]);
      await give(C.CONSENT_SERVICE, consents.service_at);
      if (consents.health_at) await give(C.CONSENT_HEALTH, consents.health_at);
      if (consents.survey_at) await give(C.CONSENT_SURVEY, consents.survey_at);
      const tokens = await auth.createSession(client, { type: 'user', id: user.user_pid });
      return { user_pid: user.user_pid, ...tokens };
    });
    res.status(201).json(result);
  });

  /** POST /auth/login { challenge_id, code } */
  r.post('/login', async (req, res) => {
    const ch = auth.checkChallenge('otp-login', req.body.challenge_id, req.body.code);
    const row = await db.one('SELECT user_pid FROM identities WHERE phone_hash = $1', [crypto.phoneHash(ch.payload.phone)]);
    if (!row) throw notFound('no_account', 'Aucun compte pour ce numéro');
    const tokens = await db.tx((client) => auth.createSession(client, { type: 'user', id: row.user_pid }));
    res.json({ user_pid: row.user_pid, ...tokens });
  });

  /** POST /auth/refresh { refresh_token } — utilisatrices et équipe */
  r.post('/refresh', async (req, res) => {
    res.json(await auth.refresh(req.body.refresh_token));
  });

  /** POST /auth/logout { refresh_token } */
  r.post('/logout', async (req, res) => {
    await auth.revoke(req.body.refresh_token);
    res.status(204).end();
  });

  // ------------------------------------------------------------- équipe

  /** GET /auth/staff/setup : faut-il créer le premier administrateur ? */
  r.get('/staff/setup', async (req, res) => {
    const admin = await db.one("SELECT 1 FROM staff WHERE role = 'Admin' AND active");
    res.json({ setup_needed: !admin });
  });

  /**
   * POST /auth/staff/setup { login, password }
   * Crée le PREMIER administrateur, uniquement s'il n'en existe aucun (aucun mot de passe dans le dépôt).
   */
  r.post('/staff/setup', async (req, res) => {
    const login = String(req.body.login || '').trim();
    const lr = v.staffLoginResult(login);
    if (lr !== 'OK') throw bad('invalid_login', 'Identifiant invalide', { reason: lr });
    v.requirePassword(req.body.password);
    const hash = await bcrypt.hash(req.body.password, BCRYPT_COST);
    const member = await db.tx(async (client) => {
      await client.query('LOCK TABLE staff IN SHARE ROW EXCLUSIVE MODE');
      if ((await client.query("SELECT 1 FROM staff WHERE role = 'Admin' AND active")).rowCount) {
        throw forbidden('setup_done', 'Un administrateur existe déjà');
      }
      if ((await client.query('SELECT 1 FROM staff WHERE login = $1', [login])).rowCount) {
        throw conflict('login_taken', 'Identifiant déjà utilisé');
      }
      const id = await nextStaffId(client, 'AD');
      return (await client.query(
        `INSERT INTO staff (staff_id, login, password_hash, role) VALUES ($1, $2, $3, 'Admin')
         RETURNING staff_id, login, role`, [id, login, hash])).rows[0];
    });
    res.status(201).json(member);
  });

  /**
   * POST /auth/staff/login { login, password } -> { challenge_id, simulated_code }
   * 5 échecs de suite : blocage 5 minutes.
   */
  r.post('/staff/login', async (req, res) => {
    const login = String(req.body.login || '').trim().toLowerCase();
    const password = req.body.password;
    if (!login || !password) throw bad('missing_field', 'Identifiant et mot de passe obligatoires');
    auth.assertNotLocked(login);
    const s = await db.one('SELECT staff_id, password_hash, active, mfa_enabled FROM staff WHERE login = $1', [login]);
    const ok = s ? await bcrypt.compare(String(password), s.password_hash) : false;
    if (!ok) {
      const left = auth.recordFailure(login);
      if (left === 0) throw new HttpError(423, 'account_locked', 'Trop d\'échecs : compte bloqué 5 minutes', { retry_after: 300 });
      throw Object.assign(unauthorized('bad_credentials', 'Identifiant ou mot de passe incorrect'), { details: { attempts_left: left } });
    }
    if (!s.active) throw forbidden('account_disabled', 'Compte désactivé');
    auth.clearFailures(login);
    const ch = auth.newChallenge('mfa', s.staff_id, { staffId: s.staff_id });
    res.status(201).json({ ...smsPayload(ch), mfa_required: true });
  });

  /** POST /auth/staff/mfa { challenge_id, code } -> jetons */
  r.post('/staff/mfa', async (req, res) => {
    const ch = auth.checkChallenge('mfa', req.body.challenge_id, req.body.code);
    const s = await db.one('SELECT staff_id, login, role, active FROM staff WHERE staff_id = $1', [ch.payload.staffId]);
    if (!s || !s.active) throw forbidden('account_disabled', 'Compte désactivé');
    const tokens = await db.tx(async (client) => {
      await audit.log(s.staff_id, 'staff', s.staff_id, 'Read', 'Audit', client);   // connexion tracée
      return auth.createSession(client, { type: 'staff', id: s.staff_id });
    });
    res.json({ staff_id: s.staff_id, login: s.login, role: s.role, ...tokens });
  });

  return r;
};

/** Prochain code libre pour un préfixe de rôle : AD-01, CR-02… */
async function nextStaffId(client, prefix) {
  const row = (await client.query(
    `SELECT COALESCE(MAX(CAST(substr(staff_id, 4) AS INTEGER)), 0) + 1 AS n FROM staff WHERE staff_id LIKE $1`,
    [`${prefix}-%`])).rows[0];
  return `${prefix}-${String(row.n).padStart(2, '0')}`;
}

module.exports.nextStaffId = nextStaffId;
module.exports.BCRYPT_COST = BCRYPT_COST;
