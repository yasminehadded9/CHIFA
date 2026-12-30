'use strict';
/**
 * Configuration du serveur.
 * Les SECRETS ne sont jamais dans le dépôt : ils viennent des variables d'environnement
 * ou de fichiers d'un dossier de secrets (SECRETS_DIR), créés au premier lancement
 * par `npm run init-secrets` (fait automatiquement par Docker Compose).
 */
const fs = require('fs');
const path = require('path');

// Fichier server/.env facultatif (installation sans Docker) : JAMAIS commité (voir .gitignore)
loadDotEnv(path.join(__dirname, '..', '.env'));

const SECRETS_DIR = process.env.SECRETS_DIR || path.join(__dirname, '..', 'secrets');

/** Lecteur minimal de fichier .env (CLÉ=valeur), sans écraser l'environnement existant. */
function loadDotEnv(file) {
  if (!fs.existsSync(file)) return;
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    const m = /^\s*([A-Z_][A-Z0-9_]*)\s*=\s*(.*?)\s*$/.exec(line);
    if (!m || line.trim().startsWith('#')) continue;
    if (process.env[m[1]] === undefined) process.env[m[1]] = m[2].replace(/^(['"])(.*)\1$/, '$2');
  }
}

/** Lit un secret : variable d'environnement, sinon fichier SECRETS_DIR/<file>. */
function secret(envName, file) {
  if (process.env[envName]) return process.env[envName].trim();
  const p = path.join(SECRETS_DIR, file);
  if (fs.existsSync(p)) return fs.readFileSync(p, 'utf8').trim();
  return null;
}

function required(name, value) {
  if (!value) {
    throw new Error(`Secret manquant : ${name}. Lancez « npm run init-secrets » (ou « docker compose up »).`);
  }
  return value;
}

function load() {
  const dataKeyB64 = secret('DATA_ENCRYPTION_KEY', 'data_encryption_key');
  const cfg = {
    secretsDir: SECRETS_DIR,
    port: parseInt(process.env.PORT || '8443', 10),
    // HTTPS obligatoire (section 6) ; HTTP seulement pour les tests automatiques
    useHttps: process.env.USE_HTTPS !== 'false',
    tlsKeyFile: process.env.TLS_KEY_FILE || path.join(SECRETS_DIR, 'tls', 'server.key'),
    tlsCertFile: process.env.TLS_CERT_FILE || path.join(SECRETS_DIR, 'tls', 'server.crt'),
    db: {
      host: process.env.PGHOST || 'localhost',
      port: parseInt(process.env.PGPORT || '5432', 10),
      database: process.env.PGDATABASE || 'chifaa',
      user: process.env.PGUSER || 'chifaa',
      password: secret('PGPASSWORD', 'db_password') || undefined,
    },
    jwtSecret: required('JWT_SECRET', secret('JWT_SECRET', 'jwt_secret')),
    dataKey: Buffer.from(required('DATA_ENCRYPTION_KEY', dataKeyB64), 'base64'),
    phoneHashKey: Buffer.from(required('PHONE_HASH_KEY', secret('PHONE_HASH_KEY', 'phone_hash_key')), 'base64'),
    // Durées de vie des jetons (section 6 : jetons à durée limitée)
    accessTokenSeconds: parseInt(process.env.ACCESS_TOKEN_SECONDS || '900', 10),       // 15 min
    userRefreshDays: parseInt(process.env.USER_REFRESH_DAYS || '30', 10),
    staffIdleMinutes: parseInt(process.env.STAFF_IDLE_MINUTES || '15', 10),            // 15 min d'inactivité
    // SMS et double authentification SIMULÉS (projet étudiant) : le code est renvoyé
    // dans la réponse pour être affiché dans l'appli. À désactiver avec un vrai fournisseur SMS.
    simulatedSms: process.env.SIMULATED_SMS !== 'false',
    seedDemoData: process.env.SEED_DEMO_DATA !== 'false',
  };
  if (cfg.dataKey.length !== 32) throw new Error('DATA_ENCRYPTION_KEY doit faire 32 octets (base64)');
  if (cfg.phoneHashKey.length < 32) throw new Error('PHONE_HASH_KEY doit faire au moins 32 octets (base64)');
  return cfg;
}

module.exports = { load, SECRETS_DIR };
