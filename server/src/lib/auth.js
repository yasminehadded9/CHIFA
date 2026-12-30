'use strict';
/**
 * Authentification et jetons à durée limitée (section 6).
 *
 *  - Jeton d'accès : JWT signé (HS256), 15 minutes, porte l'identifiant de session (sid).
 *  - Jeton de renouvellement : aléatoire, seule son empreinte SHA-256 est en base
 *    (auth_refresh_tokens) ; il est remplacé à chaque utilisation (rotation).
 *      utilisatrice : 30 jours ; équipe : 15 minutes d'INACTIVITÉ (prolongé à chaque requête).
 *  - À CHAQUE requête, le serveur vérifie la signature, l'expiration, que la session n'est pas
 *    révoquée, que le compte existe (et pour l'équipe : qu'il est actif) et relit le rôle en base.
 *    Une désactivation, une suppression de compte ou une déconnexion prend effet immédiatement.
 *  - Codes SMS et double authentification SIMULÉS : en mémoire, 5 minutes, 3 essais.
 *  - Équipe : 5 mots de passe faux de suite -> compte bloqué 5 minutes.
 */
const jwt = require('jsonwebtoken');
const db = require('../db');
const crypto = require('./crypto');
const { unauthorized, forbidden, HttpError } = require('./errors');
const rights = require('./rights');

let cfg;

function init(config) {
  cfg = config;
}

// ---------------------------------------------------------------- jetons

async function createSession(client, subject) {
  const refresh = crypto.randomToken(32);
  const hash = crypto.sha256Hex(refresh);
  const expires = subject.type === 'user'
    ? `now() + interval '${cfg.userRefreshDays} days'`
    : `now() + interval '${cfg.staffIdleMinutes} minutes'`;
  await client.query(
    `INSERT INTO auth_refresh_tokens (token_hash, subject_type, user_pid, staff_id, expires_at)
     VALUES ($1, $2, $3, $4, ${expires})`,
    [hash, subject.type, subject.type === 'user' ? subject.id : null, subject.type === 'staff' ? subject.id : null],
  );
  const access = jwt.sign(
    { typ: subject.type, sid: hash.slice(0, 32) },
    cfg.jwtSecret,
    { subject: subject.id, expiresIn: cfg.accessTokenSeconds, algorithm: 'HS256', issuer: 'chifaa-api' },
  );
  return { access_token: access, refresh_token: refresh, token_type: 'Bearer', expires_in: cfg.accessTokenSeconds };
}

/** Échange un jeton de renouvellement contre une nouvelle paire (l'ancien est révoqué). */
async function refresh(refreshToken) {
  if (!refreshToken || typeof refreshToken !== 'string') throw unauthorized('invalid_refresh_token', 'Jeton de renouvellement manquant');
  const hash = crypto.sha256Hex(refreshToken);
  return db.tx(async (client) => {
    // Rotation : l'ancien jeton est révoqué ; les jetons d'accès déjà émis restent valables
    // jusqu'à leur terme (au plus 15 min), puis la session disparaît.
    const row = (await client.query(
      `UPDATE auth_refresh_tokens
          SET revoked = TRUE, expires_at = LEAST(expires_at, now() + ($2 || ' seconds')::interval)
        WHERE token_hash = $1 AND NOT revoked AND expires_at > now()
        RETURNING subject_type, user_pid, staff_id`, [hash, String(cfg.accessTokenSeconds)])).rows[0];
    if (!row) throw unauthorized('session_expired', 'Session expirée : reconnectez-vous');
    if (row.subject_type === 'staff') {
      const s = (await client.query('SELECT active FROM staff WHERE staff_id = $1', [row.staff_id])).rows[0];
      if (!s || !s.active) throw unauthorized('account_disabled', 'Compte désactivé');
      return createSession(client, { type: 'staff', id: row.staff_id });
    }
    return createSession(client, { type: 'user', id: row.user_pid });
  });
}

/** Déconnexion : la session et tous ses jetons d'accès sont invalidés immédiatement. */
async function revoke(refreshToken) {
  if (!refreshToken) return;
  await db.query('UPDATE auth_refresh_tokens SET revoked = TRUE, expires_at = now() WHERE token_hash = $1',
    [crypto.sha256Hex(refreshToken)]);
}

/** Révoque toutes les sessions d'un membre de l'équipe (désactivation, nouveau mot de passe). */
async function revokeStaff(staffId, client) {
  await (client || db).query(
    'UPDATE auth_refresh_tokens SET revoked = TRUE, expires_at = now() WHERE staff_id = $1 AND expires_at > now()', [staffId]);
}

function bearer(req) {
  const h = req.headers.authorization || '';
  const m = /^Bearer (.+)$/.exec(h);
  if (!m) throw unauthorized('missing_token', 'Jeton d\'accès manquant');
  try {
    return jwt.verify(m[1], cfg.jwtSecret, { algorithms: ['HS256'], issuer: 'chifaa-api' });
  } catch (e) {
    if (e.name === 'TokenExpiredError') throw unauthorized('token_expired', 'Jeton expiré');
    throw unauthorized('invalid_token', 'Jeton invalide');
  }
}

// ---------------------------------------------------------- middlewares

/**
 * Utilisatrice connectée : req.userPid.
 * La session (sid) doit encore être valable : une déconnexion ou une suppression de compte
 * rend le jeton d'accès inutilisable tout de suite. Après un renouvellement, l'ancien jeton
 * d'accès reste accepté jusqu'à son terme (15 min au plus).
 */
async function requireUser(req, res, next) {
  const claims = bearer(req);
  if (claims.typ !== 'user') throw forbidden('wrong_account_type', 'Réservé aux utilisatrices');
  const row = await db.one(
    `SELECT 1 FROM auth_refresh_tokens
      WHERE substr(token_hash, 1, 32) = $1 AND user_pid = $2 AND expires_at > now()`,
    [claims.sid, claims.sub]);
  if (!row) throw unauthorized('session_expired', 'Session expirée : reconnectez-vous');
  req.userPid = claims.sub;
  await db.query(
    `UPDATE users SET last_active_date = CURRENT_DATE
      WHERE user_pid = $1 AND (last_active_date IS NULL OR last_active_date < CURRENT_DATE)`, [claims.sub]);
  next();
}

/**
 * Membre de l'équipe connecté, avec contrôle du DROIT demandé.
 * Le rôle est relu en base à chaque requête (pas seulement dans le jeton).
 * @param {string|null} right droit de rights.RIGHTS, ou null = tout membre actif
 */
function requireStaff(right) {
  return async (req, res, next) => {
    const claims = bearer(req);
    if (claims.typ !== 'staff') throw forbidden('wrong_account_type', 'Réservé à l\'équipe');
    // Inactivité : la session est prolongée de 15 min à chaque requête, sinon elle expire
    const row = await db.one(
      `UPDATE auth_refresh_tokens t SET expires_at = now() + ($3 || ' minutes')::interval
         FROM staff s
        WHERE substr(t.token_hash, 1, 32) = $1 AND t.staff_id = $2 AND s.staff_id = t.staff_id
          AND NOT t.revoked AND t.expires_at > now()
        RETURNING s.role, s.active, s.login`,
      [claims.sid, claims.sub, String(cfg.staffIdleMinutes)]);
    if (!row) throw unauthorized('session_expired', 'Session expirée (15 minutes d\'inactivité) : reconnectez-vous');
    if (!row.active) throw unauthorized('account_disabled', 'Compte désactivé');
    if (right && !rights.can(row.role, right)) throw forbidden('insufficient_role', 'Votre rôle ne permet pas cette action');
    req.staff = { id: claims.sub, role: row.role, login: row.login, sid: claims.sid };
    next();
  };
}

// ------------------------------------------------- codes SMS et MFA simulés

const CODE_VALIDITY_MS = 5 * 60 * 1000;
const RESEND_DELAY_MS = 30 * 1000;
const MAX_CODE_ATTEMPTS = 3;
const challenges = new Map();      // id -> { kind, key, code, createdAt, attempts, payload }
const lastSentByKey = new Map();   // anti-abus : un code toutes les 30 s par numéro / compte

function purgeChallenges() {
  const now = Date.now();
  for (const [id, c] of challenges) if (now - c.createdAt > CODE_VALIDITY_MS) challenges.delete(id);
  for (const [k, t] of lastSentByKey) if (now - t > RESEND_DELAY_MS) lastSentByKey.delete(k);
}

function newChallenge(kind, key, payload) {
  purgeChallenges();
  const last = lastSentByKey.get(`${kind}:${key}`);
  if (last && Date.now() - last < RESEND_DELAY_MS) {
    const wait = Math.ceil((RESEND_DELAY_MS - (Date.now() - last)) / 1000);
    throw new HttpError(429, 'resend_too_soon', `Patientez ${wait} s avant un nouveau code`, { retry_after: wait });
  }
  // Un nouveau code annule les anciens pour la même clé
  for (const [id, c] of challenges) if (c.kind === kind && c.key === key) challenges.delete(id);
  const id = crypto.randomToken(18);
  const code = crypto.numericCode(6);
  challenges.set(id, { kind, key, code, createdAt: Date.now(), attempts: 0, payload });
  lastSentByKey.set(`${kind}:${key}`, Date.now());
  return { id, code, expiresIn: CODE_VALIDITY_MS / 1000 };
}

/** Vérifie un code ; consomme le défi s'il est bon (usage unique). */
function checkChallenge(kind, id, code) {
  purgeChallenges();
  const c = challenges.get(id);
  if (!c || c.kind !== kind) throw new HttpError(400, 'code_expired', 'Code expiré : demandez un nouveau code');
  if (typeof code !== 'string' || !/^\d{6}$/.test(code)) throw new HttpError(400, 'code_format', 'Le code fait 6 chiffres');
  if (!crypto.safeEqual(code, c.code)) {
    c.attempts += 1;
    const left = MAX_CODE_ATTEMPTS - c.attempts;
    if (left <= 0) {
      challenges.delete(id);
      throw new HttpError(400, 'code_too_many_attempts', 'Trop d\'essais : demandez un nouveau code');
    }
    throw new HttpError(400, 'code_wrong', 'Code incorrect', { attempts_left: left });
  }
  challenges.delete(id);
  return c;
}

// ------------------------------------------------ blocage après 5 échecs

const MAX_FAILURES = 5;
const LOCK_MS = 5 * 60 * 1000;
const failures = new Map();   // login -> { count, lockedUntil }

function assertNotLocked(login) {
  const f = failures.get(login);
  if (f && f.lockedUntil && f.lockedUntil > Date.now()) {
    const wait = Math.ceil((f.lockedUntil - Date.now()) / 1000);
    throw new HttpError(423, 'account_locked', 'Trop d\'échecs : compte bloqué 5 minutes', { retry_after: wait });
  }
}

function recordFailure(login) {
  const f = failures.get(login) || { count: 0, lockedUntil: 0 };
  if (f.lockedUntil && f.lockedUntil <= Date.now()) {
    f.count = 0;
    f.lockedUntil = 0;
  }
  f.count += 1;
  if (f.count >= MAX_FAILURES) {
    f.count = 0;
    f.lockedUntil = Date.now() + LOCK_MS;
  }
  failures.set(login, f);
  return f.lockedUntil ? 0 : MAX_FAILURES - f.count;
}

function clearFailures(login) {
  failures.delete(login);
}

/** Pour les tests automatiques uniquement. */
function resetMemory() {
  challenges.clear();
  lastSentByKey.clear();
  failures.clear();
}

module.exports = {
  init, createSession, refresh, revoke, revokeStaff, requireUser, requireStaff,
  newChallenge, checkChallenge, assertNotLocked, recordFailure, clearFailures, resetMemory,
};
