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

/**
 * Noms des services de démonstration renommés (sans « Démo » dans le nom : l'annuaire affiche
 * déjà « Services et numéros fictifs »). Appliqué aussi à une base déjà remplie, seulement si
 * le nom n'a pas été modifié depuis par l'équipe contenu.
 */
const ORG_RENAMES = [
  ['ORG-001', "Service d'oncologie – Hôpital de démonstration", "Service d'oncologie – Hôpital central, Tunis"],
  ['ORG-002', "Écoute et soutien psychologique – Espace Démo", "Écoute et soutien psychologique – Espace Sérénité"],
  ['ORG-003', "Permanence juridique – Association fictive", "Permanence juridique – Association Droits et Santé"],
  ['ORG-004', "Atelier perruques et prothèses – Boutique Démo", "Atelier perruques et prothèses – Tunis centre"],
  ['ORG-005', "Guichet d'aide CNAM – Bureau de démonstration", "Guichet d'aide CNAM – Bureau central, Tunis"],
  ['ORG-006', "Consultation de fertilité – Clinique Démo", "Consultation de fertilité – Clinique des Jasmins"],
  ['ORG-009', "Aide financière ponctuelle – Fonds Démo", "Aide financière ponctuelle – Fonds solidaire"],
  ['ORG-010', "Soutien psychologique – Centre régional (démo)", "Soutien psychologique – Centre régional de Nabeul"],
  ['ORG-011', "Association d'entraide – Cap Bon (démo)", "Association d'entraide – Cap Bon"],
  ['ORG-012', "Unité d'oncologie – Hôpital régional (démo)", "Unité d'oncologie – Hôpital régional de Bizerte"],
  ['ORG-013', "Transport vers Tunis pour les séances – Démo", "Transport vers Tunis pour les séances – Jendouba"],
  ['ORG-014', "Accompagnement CNAM – Le Kef (démo)", "Accompagnement CNAM – Le Kef"],
  ['ORG-015', "Service d'oncologie – Kairouan (démo)", "Service d'oncologie – Kairouan"],
  ['ORG-016', "Écoute psychologique par téléphone – Démo", "Écoute psychologique par téléphone"],
  ['ORG-017', "Centre d'oncologie du Sahel (démo)", "Centre d'oncologie du Sahel"],
  ['ORG-018', "Préservation de la fertilité – Sousse (démo)", "Préservation de la fertilité – Sousse"],
  ['ORG-019', "Conseil juridique gratuit – Sousse (démo)", "Conseil juridique gratuit – Sousse"],
  ['ORG-020', "Perruques solidaires – Monastir (démo)", "Perruques solidaires – Monastir"],
  ['ORG-021', "Service d'oncologie – CHU de démonstration, Sfax", "Service d'oncologie – CHU de Sfax"],
  ['ORG-022', "Soutien psychologique – Sfax (démo)", "Soutien psychologique – Sfax"],
  ['ORG-023', "Groupe de femmes en rémission – Sfax (démo)", "Groupe de femmes en rémission – Sfax"],
  ['ORG-024', "Aide aux frais de traitement – Sfax (démo)", "Aide aux frais de traitement – Sfax"],
  ['ORG-025', "Guichet CNAM – Sfax (démo)", "Guichet CNAM – Sfax"],
  ['ORG-026', "Navette vers Sfax pour les soins – Gafsa (démo)", "Navette vers Sfax pour les soins – Gafsa"],
  ['ORG-027', "Assistance juridique – Gabès (démo)", "Assistance juridique – Gabès"],
  ['ORG-028', "Prothèses mammaires externes – Gabès (démo)", "Prothèses mammaires externes – Gabès"],
  ['ORG-029', "Fonds d'entraide du Sud (démo)", "Fonds d'entraide du Sud"],
  ['ORG-030', "Consultation fertilité itinérante (démo)", "Consultation fertilité itinérante"]
];

async function renameDemoOrganisations(client) {
  for (const [id, before, after] of ORG_RENAMES) {
    await client.query('UPDATE organisations SET org_name = $3 WHERE org_id = $1 AND org_name = $2', [id, before, after]);
  }
}

async function seed({ log = console.log } = {}) {
  const data = JSON.parse(fs.readFileSync(DATASET, 'utf8'));
  return db.tx(async (client) => {
    await client.query('LOCK TABLE users IN EXCLUSIVE MODE');
    await renameDemoOrganisations(client);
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
