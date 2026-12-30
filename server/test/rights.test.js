'use strict';
/**
 * Contrôle des droits CÔTÉ SERVEUR, à chaque requête (section 2 et 6) :
 * pour chaque droit, exactement les rôles prévus y ont accès, les autres reçoivent 403.
 */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { startApi, call, staffLogin } = require('./helpers');
const { RIGHTS } = require('../src/lib/rights');

const ROLES = ['Admin', 'Data steward', 'Clinical reviewer', 'Safety reviewer', 'Content team'];

/** Une route représentative par droit (corps vide : un rôle autorisé reçoit 400, jamais 403). */
const ROUTE = {
  manageAccounts: ['GET', '/admin/staff'],
  seeContent: ['GET', '/admin/kb'],
  editContent: ['POST', '/admin/kb', {}],
  reviewContent: ['POST', '/admin/kb/KB-0001/approve', {}],
  reviewAnswers: ['GET', '/admin/answers'],
  handleSafety: ['GET', '/admin/safety'],
  manageDirectory: ['GET', '/admin/organisations'],
  manageGame: ['GET', '/admin/game/modules'],
  handleRequests: ['GET', '/admin/requests'],
  seeAccessLog: ['GET', '/admin/access-log'],
  seeStats: ['GET', '/admin/dashboard'],
  seeConsents: ['GET', '/admin/consents/register'],
  seeIdentities: ['POST', '/admin/identities/lookup', {}],
};

let api;
const tokens = {};
before(async () => {
  api = await startApi();
  for (const role of ROLES) tokens[role] = (await staffLogin(api.base, role)).access;
});
after(async () => { await api.stop(); });

test('chaque droit a une route testée', () => {
  assert.deepEqual(Object.keys(ROUTE).sort(), Object.keys(RIGHTS).sort());
});

for (const [right, allowed] of Object.entries(RIGHTS)) {
  test(`droit ${right} : seulement ${allowed.join(', ')}`, async () => {
    const [method, path, body] = ROUTE[right];
    for (const role of ROLES) {
      const r = await call(api.base, method, path, { token: tokens[role], body });
      if (allowed.includes(role)) {
        assert.notEqual(r.status, 403, `${role} doit avoir accès à ${method} ${path}`);
        assert.ok(r.status < 500, `${role} ${method} ${path} -> ${r.status}`);
      } else {
        assert.equal(r.status, 403, `${role} ne doit PAS avoir accès à ${method} ${path}`);
        assert.equal(r.body.error, 'insufficient_role');
      }
    }
  });
}

test('moindre privilège : l\'administrateur ne voit ni les identités ni les contenus des autres rôles', async () => {
  const r = await call(api.base, 'POST', '/admin/identities/lookup', { token: tokens.Admin, body: { pseudonym_prefix: '00000000', purpose: 'Audit' } });
  assert.equal(r.status, 403);
});

test('séparation des tâches : l\'équipe contenu rédige mais ne valide pas', async () => {
  const draft = await call(api.base, 'POST', '/admin/kb', { token: tokens['Content team'], body: {
    title: 'Fiche de test fictive', topic: 'Nutrition', language: 'French',
    content_text: 'Contenu fictif de démonstration, sans diagnostic ni posologie, écrit pour le test automatique.',
    source_type: 'Expert consensus', source_reference: 'Référence fictive de test' } });
  assert.equal(draft.status, 201);
  const id = draft.body.content_id;
  const expiry = new Date(Date.now() + 200 * 86400000).toISOString().slice(0, 10);
  let r = await call(api.base, 'POST', `/admin/kb/${id}/approve`, { token: tokens['Content team'], body: { expiry_date: expiry, evidence_level: 'Moderate' } });
  assert.equal(r.status, 403);
  r = await call(api.base, 'POST', `/admin/kb/${id}/approve`, { token: tokens['Clinical reviewer'], body: { expiry_date: expiry, evidence_level: 'Moderate' } });
  assert.equal(r.status, 204);
  r = await call(api.base, 'PUT', `/admin/kb/${id}`, { token: tokens['Content team'], body: {
    title: 'Titre modifié fictif', topic: 'Nutrition', language: 'French',
    content_text: 'Contenu fictif de démonstration, sans diagnostic ni posologie, écrit pour le test automatique.',
    source_type: 'Expert consensus', source_reference: 'Référence fictive de test' } });
  assert.equal(r.status, 409, 'une fiche validée ne se modifie pas');
  r = await call(api.base, 'POST', `/admin/kb/${id}/new-version`, { token: tokens['Content team'] });
  assert.equal(r.status, 201);
  const v2 = await call(api.base, 'GET', `/admin/kb/${r.body.content_id}`, { token: tokens['Clinical reviewer'] });
  assert.equal(v2.body.content_version, 'v1.1');
  assert.equal(v2.body.approval_status, 'Draft');
  assert.equal(v2.body.previous_version.content_id, id);
});
