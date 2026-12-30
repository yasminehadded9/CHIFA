'use strict';
/** Règles de consentement appliquées dans l'API (section 5). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { startApi, call, signup, db } = require('./helpers');

let api;
before(async () => { api = await startApi(); });
after(async () => { await api.stop(); });

const today = () => new Date().toISOString().slice(0, 10);

test('aucune lecture ni écriture santé sans consentement « Health data »', async () => {
  const u = await signup(api.base, { health: false });
  for (const [m, p, body] of [
    ['GET', '/me/health'], ['GET', '/me/health/profile'], ['GET', '/me/health/checkins'],
    ['POST', '/me/health/checkins', { date: today(), mood: 3, intensities: {} }],
    ['PUT', '/me/health/profile', { cancer_type: 'Breast' }], ['GET', '/me/health/appointments'],
  ]) {
    const r = await call(api.base, m, p, { token: u.access, body });
    assert.equal(r.status, 403, `${m} ${p}`);
    assert.equal(r.body.error, 'health_consent_required');
  }
  assert.equal((await db.one('SELECT COUNT(*)::int AS n FROM health_checkins WHERE user_pid = $1', [u.pid])).n, 0);
});

test('donner, retirer, redonner le consentement santé : effet immédiat, preuve conservée', async () => {
  const u = await signup(api.base, { health: false });
  let r = await call(api.base, 'POST', '/me/consents', { token: u.access, body: { purpose: 'Health data' } });
  assert.equal(r.status, 201);
  const consentId = r.body.consent_id;
  assert.match(consentId, /^CS-\d{5}$/);
  r = await call(api.base, 'POST', '/me/health/checkins', { token: u.access, body: { date: today(), mood: 4, intensities: { Fatigue: 3, Nausea: 0 } } });
  assert.equal(r.status, 201);
  r = await call(api.base, 'GET', '/me/health/checkins', { token: u.access });
  assert.equal(r.body.length, 1);
  assert.deepEqual(r.body[0].side_effects, [{ side_effect: 'Fatigue', intensity: 3 }]);

  r = await call(api.base, 'POST', `/me/consents/${consentId}/withdraw`, { token: u.access });
  assert.equal(r.status, 204);
  r = await call(api.base, 'GET', '/me/health/checkins', { token: u.access });
  assert.equal(r.status, 403, 'plus aucune lecture après le retrait');
  const row = await db.one('SELECT consent_status, withdrawn_at FROM consents WHERE consent_id = $1', [consentId]);
  assert.equal(row.consent_status, 'Withdrawn');
  assert.ok(row.withdrawn_at);
  const req = await db.one("SELECT closed_at FROM data_requests WHERE user_pid = $1 AND record_type = 'Consent withdrawal'", [u.pid]);
  assert.ok(req && req.closed_at, 'le retrait est tracé comme demande clôturée');

  r = await call(api.base, 'POST', '/me/consents', { token: u.access, body: { purpose: 'Health data' } });
  assert.equal(r.status, 201);
  r = await call(api.base, 'GET', '/me/health/checkins', { token: u.access });
  assert.equal(r.status, 200);
  assert.equal(r.body.length, 1, 'les anciens bilans sont toujours là');
});

test('le consentement au service ne se retire pas seul (suppression du compte)', async () => {
  const u = await signup(api.base);
  const c = await db.one("SELECT consent_id FROM consents WHERE user_pid = $1 AND consent_purpose = 'Service use'", [u.pid]);
  const r = await call(api.base, 'POST', `/me/consents/${c.consent_id}/withdraw`, { token: u.access });
  assert.equal(r.status, 400);
  assert.equal((await db.one('SELECT consent_status FROM consents WHERE consent_id = $1', [c.consent_id])).consent_status, 'Given');
});

test('on ne peut pas retirer le consentement d\'une autre personne', async () => {
  const a = await signup(api.base);
  const b = await signup(api.base);
  const c = await db.one("SELECT consent_id FROM consents WHERE user_pid = $1 AND consent_purpose = 'Health data'", [a.pid]);
  const r = await call(api.base, 'POST', `/me/consents/${c.consent_id}/withdraw`, { token: b.access });
  assert.equal(r.status, 404);
});

test('enquête : seulement avec le consentement « Survey », liée à ce consentement', async () => {
  const u = await signup(api.base, { survey: false });
  let r = await call(api.base, 'POST', '/me/survey', { token: u.access, body: { satisfaction: 4 } });
  assert.equal(r.status, 403);
  assert.equal(r.body.error, 'survey_consent_required');
  const s = await signup(api.base, { survey: true });
  r = await call(api.base, 'POST', '/me/survey', { token: s.access, body: { satisfaction: 4, unmet_needs: ['Other'], support_sources: ['Family'] } });
  assert.equal(r.status, 400, '« Other » exige un commentaire');
  r = await call(api.base, 'POST', '/me/survey', { token: s.access, body: { satisfaction: 4, unmet_needs: ['Emotional'], support_sources: ['Family', 'Peers'], comment: 'Merci' } });
  assert.equal(r.status, 201);
  const resp = await db.one(`SELECT c.consent_purpose FROM survey_responses r JOIN consents c ON c.consent_id = r.consent_id WHERE r.user_pid = $1`, [s.pid]);
  assert.equal(resp.consent_purpose, 'Survey');
  r = await call(api.base, 'POST', '/me/survey', { token: s.access, body: { satisfaction: 5 } });
  assert.equal(r.status, 409);
});

test('export : données de santé exclues sans consentement ; export tracé', async () => {
  const u = await signup(api.base, { health: false, displayName: 'Amina' });
  const r = await call(api.base, 'GET', '/me/export?format=csv', { token: u.access });
  assert.equal(r.status, 200);
  const sec = Object.fromEntries(r.body.sections.map((x) => [x.name, x.rows]));
  assert.equal(r.body.sections[0].name, 'profil', 'ordre des rubriques conservé');
  assert.ok(sec.sante);
  assert.equal(sec.bilans, undefined);
  assert.equal(sec.identite[0].phone_number, u.phone);
  assert.equal(sec.identite[0].display_name, 'Amina');
  assert.ok(sec.demandes.some((d) => d.record_type === 'Access request' && d.outcome === 'Export CSV en libre-service'));
});
