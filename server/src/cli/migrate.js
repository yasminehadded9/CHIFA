'use strict';
const { load } = require('../config');
const db = require('../db');
const { migrate } = require('../migrate');

(async () => {
  const cfg = load();
  db.init(cfg.db);
  await migrate();
  console.log('[CHIFAA] schéma à jour');
  await db.close();
})().catch((e) => { console.error(e); process.exit(1); });
