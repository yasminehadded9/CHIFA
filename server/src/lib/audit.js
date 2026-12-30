'use strict';
/**
 * Journal d'accès (B6) : chaque consultation, export ou modification de données
 * sensibles par l'équipe est inscrit automatiquement CÔTÉ SERVEUR (qui, quoi, quand, pourquoi).
 * La table est en ajout seul (déclencheurs PostgreSQL).
 */
const db = require('../db');

async function log(staffId, table, recordRef, action, purpose, client) {
  const q = client || db;
  await q.query(
    'INSERT INTO access_log (staff_id, table_name, record_ref, action, purpose) VALUES ($1, $2, $3, $4, $5)',
    [staffId, String(table).slice(0, 50), String(recordRef).slice(0, 50), action, purpose],
  );
}

/** Référence pseudonyme courte d'une utilisatrice (jamais de téléphone ni de nom). */
const ref = (pid) => (pid ? String(pid).slice(0, 8) : '-');

module.exports = { log, ref };
