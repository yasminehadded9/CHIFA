'use strict';
/**
 * Outils des tests : base PostgreSQL de test NEUVE pour chaque fichier (schéma + jeu fictif),
 * API lancée en mémoire sur un port libre, secrets aléatoires (jamais écrits sur disque).
 * Variables : PGHOST, PGPORT, PGUSER, PGPASSWORD (base d'administration : PGADMIN_DB, défaut « postgres »).
 */
const crypto = require('crypto');
const http = require('http');
const { Client } = require('pg');
const bcrypt = require('bcryptjs');
const db = require('../src/db');
const { migrate } = require('../src/migrate');
const { seed } = require('../src/seed');
const { createApp } = require('../src/app');
const chifaaCrypto = require('../src/lib/crypto');
const auth = require('../src/lib/auth');

const TEST_DB = process.env.PGDATABASE_TEST || 'chifaa_test';

function testConfig() {
  return {
    port: 0,
    useHttps: false,
    db: {
      host: process.env.PGHOST || 'localhost',
      port: parseInt(process.env.PGPORT || '5432', 10),
      database: TEST_DB,
      user: process.env.PGUSER || 'postgres',
      password: process.env.PGPASSWORD || undefined,
    },
    jwtSecret: crypto.randomBytes(32).toString('hex'),
    dataKey: crypto.randomBytes(32),
    phoneHashKey: crypto.randomBytes(32),
    accessTokenSeconds: 900,
    userRefreshDays: 30,
    staffIdleMinutes: 15,
    simulatedSms: true,
    seedDemoData: true,
  };
}

async function recreateDatabase(cfg) {
  const admin = new Client({ ...cfg.db, database: process.env.PGADMIN_DB || 'postgres' });
  await admin.connect();
  await admin.query(`DROP DATABASE IF EXISTS ${TEST_DB} WITH (FORCE)`);
  await admin.query(`CREATE DATABASE ${TEST_DB}`);
  await admin.end();
}

/** Démarre une API de test : { base, cfg, stop() }. */
async function startApi({ withSeed = true } = {}) {
  const cfg = testConfig();
  await recreateDatabase(cfg);
  db.init(cfg.db);
  chifaaCrypto.init(cfg);
  await migrate();
  if (withSeed) await seed({ log: () => {} });
  auth.resetMemory();
  const app = createApp(cfg);
  const server = http.createServer(app);
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const base = `http://127.0.0.1:${server.address().port}/api/v1`;
  return {
    base,
    cfg,
    async stop() {
      await new Promise((r) => server.close(r));
      await db.close();
    },
  };
}

/** Appel JSON : renvoie { status, body }. */
async function call(base, method, path, { token, body } = {}) {
  const res = await fetch(base + path, {
    method,
    headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch (e) { json = text; }
  return { status: res.status, body: json };
}

let phoneCounter = 0;
/** Numéro de test unique (préfixe 2, jamais un numéro du jeu fictif 3999xxxx). */
function newPhone() {
  phoneCounter += 1;
  return `2${String(process.pid % 1000).padStart(3, '0')}${String(phoneCounter).padStart(4, '0')}`;
}

/** Inscription complète d'une utilisatrice : renvoie { pid, access, refresh, phone }. */
async function signup(base, { health = true, survey = false, phone = newPhone(), displayName } = {}) {
  const otp = await call(base, 'POST', '/auth/otp', { body: { phone, purpose: 'signup' } });
  if (otp.status !== 201) throw new Error(`otp ${otp.status} ${JSON.stringify(otp.body)}`);
  const now = new Date().toISOString();
  const r = await call(base, 'POST', '/auth/signup', {
    body: {
      challenge_id: otp.body.challenge_id, code: otp.body.simulated_code, age_confirmed_18plus: true,
      consents: { service_at: now, health_at: health ? now : undefined, survey_at: survey ? now : undefined },
      profile: { age_band: '30–39', governorate: 'TN-11', preferred_language: 'French' },
      display_name: displayName,
    },
  });
  if (r.status !== 201) throw new Error(`signup ${r.status} ${JSON.stringify(r.body)}`);
  return { pid: r.body.user_pid, access: r.body.access_token, refresh: r.body.refresh_token, phone };
}

let staffCounter = 0;
const STAFF_PASSWORD = `Test${crypto.randomBytes(6).toString('hex')}9`;   // aléatoire à chaque exécution

/** Crée un membre de l'équipe directement en base puis se connecte (mot de passe + MFA). */
async function staffLogin(base, role) {
  staffCounter += 1;
  const prefix = { 'Data steward': 'DS', 'Clinical reviewer': 'CR', 'Safety reviewer': 'SR', 'Content team': 'CT', Admin: 'AD' }[role];
  const id = `${prefix}-${String(50 + staffCounter).padStart(2, '0')}`;
  const login = `test.${prefix.toLowerCase()}${staffCounter}`;
  await db.query('INSERT INTO staff (staff_id, login, password_hash, role) VALUES ($1, $2, $3, $4)',
    [id, login, await bcrypt.hash(STAFF_PASSWORD, 4), role]);
  const l = await call(base, 'POST', '/auth/staff/login', { body: { login, password: STAFF_PASSWORD } });
  if (l.status !== 201) throw new Error(`staff login ${l.status} ${JSON.stringify(l.body)}`);
  const m = await call(base, 'POST', '/auth/staff/mfa', { body: { challenge_id: l.body.challenge_id, code: l.body.simulated_code } });
  if (m.status !== 200) throw new Error(`mfa ${m.status} ${JSON.stringify(m.body)}`);
  return { id, login, access: m.body.access_token, refresh: m.body.refresh_token };
}

module.exports = { startApi, call, signup, staffLogin, newPhone, STAFF_PASSWORD, db };
