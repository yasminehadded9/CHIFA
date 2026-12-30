'use strict';
/**
 * Crée les secrets du serveur s'ils n'existent pas encore (jamais dans le dépôt) :
 * mot de passe PostgreSQL, clé de signature des jetons, clé de chiffrement AES-256,
 * clé HMAC du téléphone, puis le certificat HTTPS. Idempotent : ne remplace rien.
 *
 * Usage : node src/cli/init-secrets.js [--copy-cert <chemin du fichier .pem de l'appli>]
 */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { SECRETS_DIR } = require('../config');
const { ensureCertificate } = require('../tls');

function writeIfMissing(file, value) {
  const p = path.join(SECRETS_DIR, file);
  if (fs.existsSync(p)) return false;
  fs.writeFileSync(p, value, { mode: 0o600 });
  return true;
}

async function main() {
  fs.mkdirSync(SECRETS_DIR, { recursive: true, mode: 0o700 });
  const created = [];
  if (writeIfMissing('db_password', crypto.randomBytes(24).toString('base64url'))) created.push('db_password');
  if (writeIfMissing('jwt_secret', crypto.randomBytes(48).toString('base64'))) created.push('jwt_secret');
  if (writeIfMissing('data_encryption_key', crypto.randomBytes(32).toString('base64'))) created.push('data_encryption_key');
  if (writeIfMissing('phone_hash_key', crypto.randomBytes(32).toString('base64'))) created.push('phone_hash_key');

  const keyFile = process.env.TLS_KEY_FILE || path.join(SECRETS_DIR, 'tls', 'server.key');
  const certFile = process.env.TLS_CERT_FILE || path.join(SECRETS_DIR, 'tls', 'server.crt');
  const extra = (process.env.TLS_EXTRA_HOSTS || '').split(',').map((s) => s.trim()).filter(Boolean);
  if (await ensureCertificate(keyFile, certFile, extra)) created.push('tls');

  // Copie du certificat PUBLIC dans l'application Android (épinglage)
  const i = process.argv.indexOf('--copy-cert');
  const target = i > 0 ? process.argv[i + 1] : process.env.APP_CERT_COPY;
  if (target) {
    try {
      fs.mkdirSync(path.dirname(target), { recursive: true });
      fs.copyFileSync(certFile, target);
      console.log(`[CHIFAA] certificat public copié dans ${target}`);
    } catch (e) {
      console.warn(`[CHIFAA] copie du certificat impossible (${target}) : ${e.message}`);
    }
  }
  console.log(created.length ? `[CHIFAA] secrets créés : ${created.join(', ')}` : '[CHIFAA] secrets déjà présents');
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
