'use strict';
/**
 * Jeu de données FICTIF (section 7) : 200 utilisatrices, 50 fiches, 30 services, 500+ messages.
 * Il provient du même générateur reproductible que l'application (DemoDataset.java, graine 20261126),
 * exporté dans db/seed/dataset.json par server/tools/ExportSeed.java.
 * Les téléphones fictifs sont chiffrés et hachés (HMAC) avec les clés du serveur, comme une vraie inscription.
 * Ne se charge qu'une fois. Aucun mot de passe : le relecteur CR-01 reçoit un mot de passe aléatoire
 * (l'administrateur lui en donne un dans « Comptes de l'équipe »).
 */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const bcrypt = require('bcryptjs');
const db = require('./db');
const chifaaCrypto = require('./lib/crypto');

const DATASET = path.join(__dirname, '..', 'db', 'seed', 'dataset.json');
const REVIEWER = { staff_id: 'CR-01', login: 'clinicien.demo', role: 'Clinical reviewer' };

async function insert(client, table, row) {
  const cols = Object.keys(row);
  const params = cols.map((_, i) => `$${i + 1}`);
  await client.query(`INSERT INTO ${table} (${cols.join(', ')}) VALUES (${params.join(', ')})`, cols.map((c) => row[c]));
}

async function isSeeded(client) {
  const phone1 = chifaaCrypto.phoneHash('39990001');
  return (await client.query('SELECT 1 FROM identities WHERE phone_hash = $1', [phone1])).rowCount > 0;
}

async function seed({ log = console.log } = {}) {
  const data = JSON.parse(fs.readFileSync(DATASET, 'utf8'));
  return db.tx(async (client) => {
    await client.query('LOCK TABLE users IN EXCLUSIVE MODE');
    if (await isSeeded(client)) return false;

    // 1. Relecteur clinique de démonstration (signe les fiches fictives)
    if (!(await client.query('SELECT 1 FROM staff WHERE staff_id = $1', [REVIEWER.staff_id])).rowCount) {
      const randomPassword = crypto.randomBytes(24).toString('base64url');
      await insert(client, 'staff', { ...REVIEWER, password_hash: await bcrypt.hash(randomPassword, 10) });
    }
    // 2. Référentiels : fiches de base, annuaire, modules du jeu
    for (const k of data.kb_items) {
      if ((await client.query('SELECT 1 FROM kb_items WHERE content_id = $1', [k.content_id])).rowCount) continue;
      await insert(client, 'kb_items', { ...k, superseded_by: null });
    }
    for (const k of data.kb_items) {
      if (k.superseded_by) await client.query('UPDATE kb_items SET superseded_by = $2 WHERE content_id = $1', [k.content_id, k.superseded_by]);
    }
    for (const o of data.organisations) {
      if ((await client.query('SELECT 1 FROM organisations WHERE org_id = $1', [o.org_id])).rowCount) continue;
      const { languages, ...org } = o;
      await insert(client, 'organisations', org);
      for (const l of languages) await insert(client, 'organisation_languages', { org_id: o.org_id, language: l });
    }
    for (const m of data.game_modules) {
      await client.query('INSERT INTO game_modules (module_id, title, topic, active) VALUES ($1, $2, $3, $4) ON CONFLICT DO NOTHING',
        [m.module_id, m.title, m.topic, m.active === 1]);
    }
    // 3. Jeu de données (ordre du générateur : les clés étrangères sont respectées).
    //    Les dates sont décalées pour que « aujourd'hui » du générateur soit la date du chargement :
    //    la démonstration reste récente (utilisatrices actives, bilans du mois…).
    const shift = daysBetween(data.generated_for, new Date().toISOString().slice(0, 10));
    const counts = {};
    for (const r of data.rows) {
      const row = shiftDates({ ...r.values }, shift);
      if ('__phone_plain' in row) {
        row.phone_number_enc = chifaaCrypto.encrypt(row.__phone_plain);
        row.phone_hash = chifaaCrypto.phoneHash(row.__phone_plain);
        row.display_name_enc = row.__name_plain ? chifaaCrypto.encrypt(row.__name_plain) : null;
        delete row.__phone_plain;
        delete row.__name_plain;
      }
      await insert(client, r.table, row);
      counts[r.table] = (counts[r.table] || 0) + 1;
    }
    // 4. Les numéros CS-#####, REQ-###, KB-####, ORG-### continuent après ceux du jeu de données
    await client.query("SELECT setval('consent_number_seq', GREATEST((SELECT COALESCE(MAX(CAST(substr(consent_id, 4) AS INTEGER)), 0) FROM consents), 1))");
    await client.query("SELECT setval('request_number_seq', GREATEST((SELECT COALESCE(MAX(CAST(substr(request_id, 5) AS INTEGER)), 0) FROM data_requests), 1))");
    log(`[CHIFAA] jeu de données fictif chargé : ${JSON.stringify(counts)}`);
    return true;
  });
}

function daysBetween(fromIso, toIso) {
  return Math.round((Date.parse(`${toIso}T00:00:00Z`) - Date.parse(`${fromIso}T00:00:00Z`)) / 86400000);
}

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const TS_RE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/;

function shiftDates(row, days) {
  if (!days) return row;
  for (const [k, val] of Object.entries(row)) {
    if (typeof val !== 'string') continue;
    if (DATE_RE.test(val)) {
      const d = new Date(`${val}T00:00:00Z`);
      d.setUTCDate(d.getUTCDate() + days);
      row[k] = d.toISOString().slice(0, 10);
    } else if (TS_RE.test(val)) {
      const d = new Date(val);
      d.setUTCDate(d.getUTCDate() + days);
      row[k] = d.toISOString().replace(/\.\d{3}Z$/, 'Z');
    }
  }
  return row;
}

module.exports = { seed, isSeeded, shiftDates, daysBetween };
