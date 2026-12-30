'use strict';
/**
 * Démarrage du serveur CHIFAA : secrets -> base (schéma + données fictives) -> HTTPS.
 */
const fs = require('fs');
const https = require('https');
const http = require('http');
const { load } = require('./config');
const db = require('./db');
const { migrate } = require('./migrate');
const { seed } = require('./seed');
const { createApp } = require('./app');
const chifaaCrypto = require('./lib/crypto');

async function waitForDatabase(retries = 30) {
  for (let i = 1; i <= retries; i++) {
    try {
      await db.query('SELECT 1');
      return;
    } catch (e) {
      if (i === retries) throw e;
      console.log(`[CHIFAA] base pas encore prête (${e.code || e.message}), nouvel essai…`);
      await new Promise((r) => setTimeout(r, 2000));
    }
  }
}

async function main() {
  const cfg = load();
  db.init(cfg.db);
  chifaaCrypto.init(cfg);
  await waitForDatabase();
  await migrate();
  if (cfg.seedDemoData) await seed();
  const app = createApp(cfg);
  let server;
  if (cfg.useHttps) {
    server = https.createServer({ key: fs.readFileSync(cfg.tlsKeyFile), cert: fs.readFileSync(cfg.tlsCertFile), minVersion: 'TLSv1.2' }, app);
  } else {
    console.warn('[CHIFAA] ATTENTION : HTTP sans chiffrement (USE_HTTPS=false), réservé aux tests');
    server = http.createServer(app);
  }
  server.listen(cfg.port, () => {
    console.log(`[CHIFAA] API prête sur ${cfg.useHttps ? 'https' : 'http'}://localhost:${cfg.port}  (documentation : /docs)`);
  });
  const stop = async () => {
    server.close();
    await db.close();
    process.exit(0);
  };
  process.on('SIGTERM', stop);
  process.on('SIGINT', stop);
}

main().catch((e) => {
  console.error('[CHIFAA] démarrage impossible :', e.message);
  process.exit(1);
});
