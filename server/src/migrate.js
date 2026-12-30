'use strict';
/** Crée ou met à jour le schéma (db/schema.sql est idempotent). */
const fs = require('fs');
const path = require('path');
const db = require('./db');

async function migrate() {
  const sql = fs.readFileSync(path.join(__dirname, '..', 'db', 'schema.sql'), 'utf8');
  const client = await db.pool.connect();
  try {
    await client.query("SET client_min_messages TO 'warning'");
    await client.query(sql);
  } finally {
    client.release();
  }
}

module.exports = { migrate };
