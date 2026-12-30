'use strict';
/**
 * Chiffrement des données directement identifiantes (téléphone, prénom) et du journal :
 * AES-256-GCM avec une clé propre au serveur (jamais dans le dépôt).
 * Format stocké (BYTEA) : IV (12 octets) | texte chiffré | étiquette (16 octets).
 *
 * Empreinte du téléphone : HMAC-SHA256 avec une clé secrète (et non un simple SHA-256),
 * pour qu'on ne puisse pas retrouver un numéro en essayant les 8 chiffres possibles.
 */
const crypto = require('crypto');

let dataKey;
let phoneHashKey;

function init(cfg) {
  dataKey = cfg.dataKey;
  phoneHashKey = cfg.phoneHashKey;
}

function encrypt(plain) {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv('aes-256-gcm', dataKey, iv);
  const enc = Buffer.concat([cipher.update(String(plain), 'utf8'), cipher.final()]);
  return Buffer.concat([iv, enc, cipher.getAuthTag()]);
}

function decrypt(buf) {
  if (!buf) return null;
  const iv = buf.subarray(0, 12);
  const tag = buf.subarray(buf.length - 16);
  const data = buf.subarray(12, buf.length - 16);
  const decipher = crypto.createDecipheriv('aes-256-gcm', dataKey, iv);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(data), decipher.final()]).toString('utf8');
}

function phoneHash(phone8) {
  return crypto.createHmac('sha256', phoneHashKey).update(phone8, 'utf8').digest('hex');
}

function sha256Hex(s) {
  return crypto.createHash('sha256').update(s, 'utf8').digest('hex');
}

function randomToken(bytes = 32) {
  return crypto.randomBytes(bytes).toString('base64url');
}

/** Code numérique aléatoire (SMS ou double authentification simulés). */
function numericCode(length = 6) {
  let s = '';
  for (let i = 0; i < length; i++) s += crypto.randomInt(0, 10);
  return s;
}

/** Comparaison à temps constant. */
function safeEqual(a, b) {
  const x = Buffer.from(String(a));
  const y = Buffer.from(String(b));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

module.exports = { init, encrypt, decrypt, phoneHash, sha256Hex, randomToken, numericCode, safeEqual };
