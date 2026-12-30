'use strict';
const { load } = require('../config');
const db = require('../db');
const { migrate } = require('../migrate');
const { seed } = require('../seed');
const chifaaCrypto = require('../lib/crypto');

(async () => {
  const cfg = load();
  db.init(cfg.db);
  chifaaCrypto.init(cfg);
  await migrate();
  const done = await seed();
  if (!done) console.log('[CHIFAA] jeu de données déjà présent');
  await db.close();
})().catch((e) => { console.error(e); process.exit(1); });
