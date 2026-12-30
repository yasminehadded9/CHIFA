'use strict';
/**
 * Erreurs de l'API. Chaque erreur a un code stable (lu par l'application Android)
 * et un statut HTTP : 400 validation, 401 non authentifiée, 403 interdit
 * (rôle ou consentement), 404 introuvable, 409 conflit, 423 bloqué, 429 trop d'essais.
 */
class HttpError extends Error {
  constructor(status, code, message, details) {
    super(message || code);
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

const bad = (code, message, details) => new HttpError(400, code, message, details);
const unauthorized = (code = 'unauthorized', message = 'Authentification requise') => new HttpError(401, code, message);
const forbidden = (code = 'forbidden', message = 'Accès refusé') => new HttpError(403, code, message);
const notFound = (code = 'not_found', message = 'Introuvable') => new HttpError(404, code, message);
const conflict = (code, message) => new HttpError(409, code, message);

/** Middleware Express de fin de chaîne : réponse JSON homogène. */
function errorHandler(err, req, res, next) { // eslint-disable-line no-unused-vars
  if (err instanceof HttpError) {
    return res.status(err.status).json({ error: err.code, message: err.message, details: err.details });
  }
  if (err && err.type === 'entity.parse.failed') {
    return res.status(400).json({ error: 'invalid_json', message: 'Corps JSON invalide' });
  }
  if (err && err.type === 'entity.too.large') {
    return res.status(413).json({ error: 'payload_too_large', message: 'Requête trop volumineuse' });
  }
  // Erreurs PostgreSQL : la base reste le dernier rempart (CHECK, clés, unicité)
  if (err && typeof err.code === 'string' && /^[0-9A-Z]{5}$/.test(err.code)) {
    const map = {
      '23505': [409, 'duplicate'], '23503': [409, 'foreign_key'], '23514': [400, 'constraint_violation'],
      '23502': [400, 'missing_field'], '22P02': [400, 'invalid_value'], '22007': [400, 'invalid_date'],
      '22008': [400, 'invalid_date'], '22001': [400, 'value_too_long'], '42501': [403, 'forbidden_by_database'],
    };
    const m = map[err.code];
    if (m) return res.status(m[0]).json({ error: m[1], message: err.detail || err.message, constraint: err.constraint });
  }
  console.error('[CHIFAA] erreur inattendue', err);
  return res.status(500).json({ error: 'internal_error', message: 'Erreur interne' });
}

module.exports = { HttpError, bad, unauthorized, forbidden, notFound, conflict, errorHandler };
