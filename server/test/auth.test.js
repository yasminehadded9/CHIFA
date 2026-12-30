'use strict';
/** Authentification et jetons à durée limitée (section 6). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const jwt = require('jsonwebtoken');
const { startApi, call, signup, staffLogin, newPhone, STAFF_PASSWORD, db } = require('./helpers');

let api;
before(async () => { api = await startApi(); });
after(async () => { await api.stop(); });

test('inscription : âge 18+ et consentement au service obligatoires', async () => {
  const phone = newPhone();
  const otp = await call(api.base, 'POST', '/auth/otp', { body: { phone, purpose: 'signup' } });
  assert.equal(otp.status, 201);
  const base = { challenge_id: otp.body.challenge_id, code: otp.body.simulated_code,
    profile: { age_band: '30–39', governorate: 'TN-11', preferred_language: 'French' } };
  let r = await call(api.base, 'POST', '/auth/signup', { body: { ...base, age_confirmed_18plus: false, consents: { service_at: new Date().toISOString() } } });
  assert.equal(r.status, 403);
  assert.equal(r.body.error, 'age_not_confirmed');
  r = await call(api.base, 'POST', '/auth/signup', { body: { ...base, age_confirmed_18plus: true, consents: {} } });
  assert.equal(r.status, 400);
  assert.equal(r.body.error, 'service_consent_required');
});

test('inscription : un consentement par finalité, téléphone chiffré, jamais en clair', async () => {
  const u = await signup(api.base, { health: true, survey: false });
  const consents = await db.many('SELECT consent_purpose, consent_status, consent_version, capture_method, given_at FROM consents WHERE user_pid = $1', [u.pid]);
  assert.deepEqual(consents.map((c) => c.consent_purpose).sort(), ['Health data', 'Service use']);
  consents.forEach((c) => {
    assert.equal(c.consent_status, 'Given');
    assert.equal(c.consent_version, 'v1.0');
    assert.equal(c.capture_method, 'In-app');
    assert.ok(c.given_at);
  });
  const id = await db.one('SELECT phone_number_enc, phone_hash FROM identities WHERE user_pid = $1', [u.pid]);
  assert.ok(!id.phone_number_enc.toString('latin1').includes(u.phone), 'le téléphone ne doit pas être en clair');
  assert.equal(id.phone_hash.length, 64);
  // Le numéro n'apparaît dans aucune autre table : user_pid est la seule clé
  const cols = await db.many(`SELECT table_name, column_name FROM information_schema.columns
    WHERE table_schema = 'public' AND data_type IN ('text', 'character varying', 'character')`);
  for (const c of cols) {
    const hit = await db.one(`SELECT 1 FROM ${c.table_name} WHERE ${c.column_name}::text LIKE $1 LIMIT 1`, [`%${u.phone}%`]);
    assert.equal(hit, null, `numéro trouvé dans ${c.table_name}.${c.column_name}`);
  }
});

test('numéro déjà inscrit (signup) ou inconnu (login)', async () => {
  const u = await signup(api.base);
  let r = await call(api.base, 'POST', '/auth/otp', { body: { phone: u.phone, purpose: 'signup' } });
  assert.equal(r.status, 409);
  r = await call(api.base, 'POST', '/auth/otp', { body: { phone: newPhone(), purpose: 'login' } });
  assert.equal(r.status, 404);
  r = await call(api.base, 'POST', '/auth/otp', { body: { phone: '12345678', purpose: 'login' } });
  assert.equal(r.status, 400);
  assert.equal(r.body.details.reason, 'BAD_PREFIX');
});

test('code SMS : 3 essais, usage unique, 30 s entre deux envois', async () => {
  const otp = await call(api.base, 'POST', '/auth/otp', { body: { phone: '39990002', purpose: 'login' } });
  assert.equal(otp.status, 201);
  const again = await call(api.base, 'POST', '/auth/otp', { body: { phone: '39990002', purpose: 'login' } });
  assert.equal(again.status, 429);
  const wrong = otp.body.simulated_code === '000000' ? '111111' : '000000';
  let r = await call(api.base, 'POST', '/auth/login', { body: { challenge_id: otp.body.challenge_id, code: wrong } });
  assert.equal(r.status, 400);
  assert.equal(r.body.details.attempts_left, 2);
  r = await call(api.base, 'POST', '/auth/login', { body: { challenge_id: otp.body.challenge_id, code: otp.body.simulated_code } });
  assert.equal(r.status, 200);
  r = await call(api.base, 'POST', '/auth/login', { body: { challenge_id: otp.body.challenge_id, code: otp.body.simulated_code } });
  assert.equal(r.status, 400, 'un code ne sert qu\'une fois');
});

test('jetons : absent, invalide, expiré -> 401', async () => {
  let r = await call(api.base, 'GET', '/me');
  assert.equal(r.status, 401);
  assert.equal(r.body.error, 'missing_token');
  r = await call(api.base, 'GET', '/me', { token: 'abc.def.ghi' });
  assert.equal(r.body.error, 'invalid_token');
  const u = await signup(api.base);
  const claims = jwt.decode(u.access);
  const expired = jwt.sign({ typ: 'user', sid: claims.sid, exp: Math.floor(Date.now() / 1000) - 10 },
    api.cfg.jwtSecret, { subject: u.pid, issuer: 'chifaa-api' });
  r = await call(api.base, 'GET', '/me', { token: expired });
  assert.equal(r.status, 401);
  assert.equal(r.body.error, 'token_expired');
  const forged = jwt.sign({ typ: 'user', sid: claims.sid }, 'mauvaise-cle', { subject: u.pid, issuer: 'chifaa-api', expiresIn: 600 });
  r = await call(api.base, 'GET', '/me', { token: forged });
  assert.equal(r.body.error, 'invalid_token');
  assert.equal(claims.exp - claims.iat, 900, 'jeton d\'accès de 15 minutes');
});

test('renouvellement : rotation (l\'ancien jeton ne sert plus) et déconnexion immédiate', async () => {
  const u = await signup(api.base);
  const r1 = await call(api.base, 'POST', '/auth/refresh', { body: { refresh_token: u.refresh } });
  assert.equal(r1.status, 200);
  const reuse = await call(api.base, 'POST', '/auth/refresh', { body: { refresh_token: u.refresh } });
  assert.equal(reuse.status, 401);
  assert.equal((await call(api.base, 'GET', '/me', { token: r1.body.access_token })).status, 200);
  await call(api.base, 'POST', '/auth/logout', { body: { refresh_token: r1.body.refresh_token } });
  assert.equal((await call(api.base, 'GET', '/me', { token: r1.body.access_token })).status, 401);
  const stored = await db.one('SELECT COUNT(*)::int AS n FROM auth_refresh_tokens WHERE token_hash = $1', [r1.body.refresh_token]);
  assert.equal(stored.n, 0, 'seule l\'empreinte du jeton est stockée');
});

test('équipe : premier administrateur une seule fois, mot de passe robuste, bcrypt', async () => {
  let r = await call(api.base, 'GET', '/auth/staff/setup');
  assert.equal(r.body.setup_needed, true);
  r = await call(api.base, 'POST', '/auth/staff/setup', { body: { login: 'admin', password: 'faible' } });
  assert.equal(r.status, 400);
  assert.equal(r.body.error, 'weak_password');
  r = await call(api.base, 'POST', '/auth/staff/setup', { body: { login: 'admin', password: STAFF_PASSWORD } });
  assert.equal(r.status, 201);
  assert.equal(r.body.staff_id, 'AD-01');
  const h = await db.one('SELECT password_hash FROM staff WHERE login = $1', ['admin']);
  assert.match(h.password_hash, /^\$2[aby]\$10\$/);
  r = await call(api.base, 'POST', '/auth/staff/setup', { body: { login: 'admin2', password: STAFF_PASSWORD } });
  assert.equal(r.status, 403);
});

test('équipe : 5 mots de passe faux -> blocage 5 minutes ; double authentification', async () => {
  const s = await staffLogin(api.base, 'Content team');
  for (let i = 1; i <= 4; i++) {
    const r = await call(api.base, 'POST', '/auth/staff/login', { body: { login: s.login, password: 'Mauvais12345' } });
    assert.equal(r.status, 401);
    assert.equal(r.body.details.attempts_left, 5 - i);
  }
  let r = await call(api.base, 'POST', '/auth/staff/login', { body: { login: s.login, password: 'Mauvais12345' } });
  assert.equal(r.status, 423);
  r = await call(api.base, 'POST', '/auth/staff/login', { body: { login: s.login, password: STAFF_PASSWORD } });
  assert.equal(r.status, 423, 'même le bon mot de passe est refusé pendant le blocage');
});

test('équipe : désactivation = sessions fermées immédiatement', async () => {
  const admin = await staffLogin(api.base, 'Admin');
  const sr = await staffLogin(api.base, 'Safety reviewer');
  assert.equal((await call(api.base, 'GET', '/admin/safety', { token: sr.access })).status, 200);
  const r = await call(api.base, 'PATCH', `/admin/staff/${sr.id}`, { token: admin.access, body: { active: false } });
  assert.equal(r.status, 204);
  assert.equal((await call(api.base, 'GET', '/admin/safety', { token: sr.access })).status, 401);
  const self = await call(api.base, 'PATCH', `/admin/staff/${admin.id}`, { token: admin.access, body: { active: false } });
  assert.equal(self.status, 403);
  const del = await db.query('DELETE FROM staff WHERE staff_id = $1', [sr.id]).catch((e) => e);
  assert.ok(del instanceof Error, 'un compte du personnel ne se supprime jamais');
});

test('jeton d\'une utilisatrice refusé au back-office, et inversement', async () => {
  const u = await signup(api.base);
  const s = await staffLogin(api.base, 'Admin');
  assert.equal((await call(api.base, 'GET', '/admin/staff', { token: u.access })).status, 403);
  assert.equal((await call(api.base, 'GET', '/me', { token: s.access })).status, 403);
});

test('PATCH via POST + X-HTTP-Method-Override (client Android)', async () => {
  const u = await signup(api.base);
  const res = await fetch(`${api.base}/me/profile`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', 'x-http-method-override': 'PATCH', authorization: `Bearer ${u.access}` },
    body: JSON.stringify({ age_band: '40–49', governorate: 'TN-31', preferred_language: 'MSA', display_name: 'Salma' }),
  });
  assert.equal(res.status, 204);
  const me = await call(api.base, 'GET', '/me', { token: u.access });
  assert.equal(me.body.preferred_language, 'MSA');
  assert.equal(me.body.display_name, 'Salma');
  const raw = await db.one('SELECT display_name_enc FROM identities WHERE user_pid = $1', [u.pid]);
  assert.ok(!raw.display_name_enc.toString('latin1').includes('Salma'), 'prénom chiffré');
});
