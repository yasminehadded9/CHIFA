'use strict';
/**
 * Règles de validation côté serveur (mêmes règles que ValidationUtils.java).
 * L'API ne fait jamais confiance à l'application : tout est revérifié ici,
 * et la base (CHECK) reste le dernier rempart.
 */
const { bad } = require('./errors');

const VALID_FIRST_DIGITS = '234579';

function normalizePhone(raw) {
  if (raw === undefined || raw === null) return '';
  let s = String(raw).replace(/[\s\-.()]/g, '');
  if (s.startsWith('+216')) s = s.slice(4);
  else if (s.startsWith('00216')) s = s.slice(5);
  return s;
}

/** 'OK' | 'EMPTY' | 'INVALID_CHARS' | 'WRONG_LENGTH' | 'BAD_PREFIX' */
function phoneResult(raw) {
  const p = normalizePhone(raw);
  if (!p) return 'EMPTY';
  if (!/^\d+$/.test(p)) return 'INVALID_CHARS';
  if (p.length !== 8) return 'WRONG_LENGTH';
  if (!VALID_FIRST_DIGITS.includes(p[0])) return 'BAD_PREFIX';
  return 'OK';
}

function requirePhone(raw) {
  const r = phoneResult(raw);
  if (r !== 'OK') throw bad('invalid_phone', 'Numéro de téléphone invalide', { reason: r });
  return normalizePhone(raw);
}

function displayNameResult(raw) {
  const name = raw === undefined || raw === null ? '' : String(raw).trim().replace(/\s+/g, ' ');
  if (!name) return 'EMPTY_OPTIONAL';
  if (name.length < 2) return 'TOO_SHORT';
  if (name.length > 30) return 'TOO_LONG';
  if (!/^\p{L}[\p{L} '\-]*$/u.test(name)) return 'INVALID_CHARS';
  return 'OK';
}

function staffLoginResult(raw) {
  const s = raw === undefined || raw === null ? '' : String(raw).trim();
  if (!s) return 'EMPTY';
  if (s.length < 3) return 'TOO_SHORT';
  if (!/^[a-z0-9._-]{3,30}$/.test(s)) return 'INVALID_CHARS';
  return 'OK';
}

/** Mot de passe de l'équipe : 10 caractères min., 72 octets max. (bcrypt), majuscule, minuscule, chiffre. */
function staffPasswordResult(p) {
  p = p === undefined || p === null ? '' : String(p);
  if (!p) return 'EMPTY';
  if (p.length < 10) return 'TOO_SHORT';
  if (Buffer.byteLength(p, 'utf8') > 72) return 'TOO_LONG';
  if (!/[A-Z]/.test(p)) return 'NO_UPPER';
  if (!/[a-z]/.test(p)) return 'NO_LOWER';
  if (!/\d/.test(p)) return 'NO_DIGIT';
  return 'OK';
}

function requirePassword(p) {
  const r = staffPasswordResult(p);
  if (r !== 'OK') throw bad('weak_password', 'Mot de passe non conforme', { reason: r });
  return p;
}

function oneOf(value, list, field, { optional = false } = {}) {
  if (value === undefined || value === null || value === '') {
    if (optional) return null;
    throw bad('missing_field', `Champ obligatoire : ${field}`, { field });
  }
  if (!list.includes(value)) throw bad('invalid_value', `Valeur non autorisée pour ${field}`, { field, allowed: list });
  return value;
}

function text(value, field, { min = 1, max, optional = false } = {}) {
  const s = value === undefined || value === null ? '' : String(value).trim();
  if (!s) {
    if (optional) return null;
    throw bad('missing_field', `Champ obligatoire : ${field}`, { field });
  }
  if (s.length < min) throw bad('too_short', `${field} : ${min} caractères minimum`, { field, min });
  if (max && s.length > max) throw bad('too_long', `${field} : ${max} caractères maximum`, { field, max });
  return s;
}

function int(value, field, { min, max, optional = false } = {}) {
  if (value === undefined || value === null || value === '') {
    if (optional) return null;
    throw bad('missing_field', `Champ obligatoire : ${field}`, { field });
  }
  const n = Number(value);
  if (!Number.isInteger(n) || (min !== undefined && n < min) || (max !== undefined && n > max)) {
    throw bad('invalid_value', `${field} doit être un entier entre ${min} et ${max}`, { field, min, max });
  }
  return n;
}

function bool(value, field, { optional = false } = {}) {
  if (value === undefined || value === null) {
    if (optional) return null;
    throw bad('missing_field', `Champ obligatoire : ${field}`, { field });
  }
  if (typeof value !== 'boolean') throw bad('invalid_value', `${field} doit être vrai ou faux`, { field });
  return value;
}

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

function parseIsoDate(value) {
  if (typeof value !== 'string' || !ISO_DATE.test(value)) return null;
  const d = new Date(`${value}T00:00:00Z`);
  return Number.isNaN(d.getTime()) || d.toISOString().slice(0, 10) !== value ? null : d;
}

function date(value, field, { optional = false } = {}) {
  if (value === undefined || value === null || value === '') {
    if (optional) return null;
    throw bad('missing_field', `Champ obligatoire : ${field}`, { field });
  }
  if (!parseIsoDate(value)) throw bad('invalid_date', `${field} : date AAAA-MM-JJ attendue`, { field });
  return value;
}

function todayUtc() {
  return new Date().toISOString().slice(0, 10);
}

function addDays(iso, days) {
  const d = parseIsoDate(iso);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

function addMonths(iso, months) {
  const d = parseIsoDate(iso);
  d.setUTCMonth(d.getUTCMonth() + months);
  return d.toISOString().slice(0, 10);
}

function addYears(iso, years) {
  return addMonths(iso, years * 12);
}

/** Date d'un bilan : pas dans le futur, pas plus d'un an en arrière. */
function checkinDate(value, today = todayUtc()) {
  date(value, 'checkin_date');
  if (value > today) throw bad('date_in_future', 'La date du bilan ne peut pas être dans le futur');
  if (value < addYears(today, -1)) throw bad('date_too_old', 'La date du bilan date de plus d\'un an');
  return value;
}

/** Date de vérification d'un service (B4) : pas future, moins de 12 mois. */
function verificationDate(value, today = todayUtc()) {
  date(value, 'verified_date');
  if (value > today) throw bad('date_in_future', 'Date de vérification dans le futur');
  if (value < addMonths(today, -12)) throw bad('date_too_old', 'Date de vérification de plus de 12 mois');
  return value;
}

function isVerificationOutdated(verifiedIso, today = todayUtc()) {
  return !parseIsoDate(verifiedIso) || verifiedIso < addMonths(today, -12);
}

/** Rendez-vous : 'AAAA-MM-JJTHH:MM' (heure locale), dans le futur, au plus 730 jours. */
function appointment(when, label, nowLocal) {
  if (typeof when !== 'string' || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(when)) {
    throw bad('invalid_date', 'Date et heure du rendez-vous attendues (AAAA-MM-JJTHH:MM)');
  }
  const d = new Date(`${when}:00Z`);
  if (Number.isNaN(d.getTime()) || d.toISOString().slice(0, 16) !== when) throw bad('invalid_date', 'Date invalide');
  if (when <= nowLocal) throw bad('appointment_in_past', 'Le rendez-vous doit être dans le futur');
  const max = new Date(`${nowLocal}:00Z`);
  max.setUTCDate(max.getUTCDate() + 730);
  if (d > max) throw bad('appointment_too_far', 'Rendez-vous à plus de 2 ans');
  return { when, label: text(label, 'label', { max: 60, optional: true }) };
}

function nextMinorVersion(version) {
  const m = /^v(\d+)\.(\d+)$/.exec(version || '');
  return m ? `v${m[1]}.${parseInt(m[2], 10) + 1}` : 'v1.0';
}

module.exports = {
  normalizePhone, phoneResult, requirePhone, displayNameResult, staffLoginResult, staffPasswordResult,
  requirePassword, oneOf, text, int, bool, date, parseIsoDate, todayUtc, addDays, addMonths, addYears,
  checkinDate, verificationDate, isVerificationOutdated, appointment, nextMinorVersion,
};
