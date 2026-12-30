'use strict';
const { Pool, types } = require('pg');

// DATE (1082) : renvoyée telle quelle 'AAAA-MM-JJ' (pas de conversion en Date locale)
types.setTypeParser(1082, (v) => v);
// TIMESTAMP sans fuseau (1114, rendez-vous en heure locale) : 'AAAA-MM-JJTHH:MM'
types.setTypeParser(1114, (v) => v.replace(' ', 'T').slice(0, 16));
// TIMESTAMPTZ (1184) : ISO 8601 UTC 'AAAA-MM-JJTHH:MM:SSZ'
types.setTypeParser(1184, (v) => new Date(v).toISOString().replace(/\.\d{3}Z$/, 'Z'));
// NUMERIC (1700) : nombre JavaScript
types.setTypeParser(1700, (v) => (v === null ? null : parseFloat(v)));
// BIGINT (20, COUNT(*)) : nombre JavaScript (les comptes restent petits)
types.setTypeParser(20, (v) => parseInt(v, 10));

let pool;

function init(dbConfig) {
  // Toutes les dates en UTC (section 5) : fuseau fixé à l'ouverture de chaque connexion
  pool = new Pool({ ...dbConfig, max: 10, options: '-c TimeZone=UTC' });
  return pool;
}

function query(text, params) {
  return pool.query(text, params);
}

async function one(text, params) {
  const r = await pool.query(text, params);
  return r.rows[0] || null;
}

async function many(text, params) {
  const r = await pool.query(text, params);
  return r.rows;
}

/** Exécute fn(client) dans une transaction : tout ou rien. */
async function tx(fn) {
  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    const result = await fn(client);
    await client.query('COMMIT');
    return result;
  } catch (e) {
    await client.query('ROLLBACK');
    throw e;
  } finally {
    client.release();
  }
}

async function close() {
  if (pool) await pool.end();
  pool = null;
}

module.exports = { init, query, one, many, tx, close, get pool() { return pool; } };
