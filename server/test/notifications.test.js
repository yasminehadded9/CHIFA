'use strict';
/**
 * Notifications de l'équipe, accueil par rôle et profil en libre-service.
 * Chaque événement prévient le rôle qui doit agir, et seulement lui.
 */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { startApi, call, signup, staffLogin, STAFF_PASSWORD } = require('./helpers');

let api;
before(async () => { api = await startApi(); });
after(async () => { await api.stop(); });

const FICHE = {
  title: 'Fiche notification fictive', topic: 'Nutrition', language: 'French',
  content_text: 'Contenu fictif de démonstration, sans diagnostic ni posologie, écrit pour le test automatique.',
  source_type: 'Expert consensus', source_reference: 'Référence fictive de test',
};

const home = async (s) => (await call(api.base, 'GET', '/admin/home', { token: s.access })).body;
const has = (h, kind, ref) => h.notifications.some((n) => n.kind === kind && n.ref_id === ref);

test('nouvelle fiche : le relecteur clinique est notifié, puis l\'équipe contenu à la validation', async () => {
  const ct = await staffLogin(api.base, 'Content team');
  const cr = await staffLogin(api.base, 'Clinical reviewer');
  const sr = await staffLogin(api.base, 'Safety reviewer');
  const id = (await call(api.base, 'POST', '/admin/kb', { token: ct.access, body: FICHE })).body.content_id;

  let h = await home(cr);
  assert.ok(has(h, 'kb_draft', id), 'le relecteur clinique est prévenu de la nouvelle fiche');
  assert.ok(h.unread >= 1);
  assert.ok(h.badges.content >= 1, 'badge « à relire » sur la tuile Contenus');
  assert.ok(h.stats.some((x) => x.key === 'kb_to_review' && x.value >= 1));
  assert.equal(has(await home(sr), 'kb_draft', id), false, 'le référent sécurité ne reçoit rien');

  const expiry = new Date(Date.now() + 200 * 86400000).toISOString().slice(0, 10);
  assert.equal((await call(api.base, 'POST', `/admin/kb/${id}/approve`, { token: cr.access,
    body: { expiry_date: expiry, evidence_level: 'Moderate' } })).status, 204);
  assert.ok(has(await home(ct), 'kb_approved', id), 'l\'équipe contenu apprend que sa fiche est validée');

  // Marquer comme lues : seulement pour ce membre
  assert.equal((await call(api.base, 'POST', '/admin/notifications/read', { token: cr.access, body: {} })).status, 204);
  h = await home(cr);
  assert.equal(h.notifications.find((n) => n.ref_id === id).read, true);
  const cr2 = await staffLogin(api.base, 'Clinical reviewer');
  assert.equal(cr2 && typeof (await home(cr2)).unread, 'number');
});

test('alerte de détresse : référent sécurité notifié, sans aucun texte de message', async () => {
  const sr = await staffLogin(api.base, 'Safety reviewer');
  const sr2 = await staffLogin(api.base, 'Safety reviewer');
  const ds = await staffLogin(api.base, 'Data steward');
  const u = await signup(api.base);
  const s = await call(api.base, 'POST', '/me/chat/sessions', { token: u.access });
  const m = await call(api.base, 'POST', `/me/chat/sessions/${s.body.session_id}/messages`,
    { token: u.access, body: { text: "Je n'en peux plus, je suis épuisée" } });
  assert.equal(m.body.analysis.safety_event_created, true);
  const eventId = null;
  let h = await home(sr);
  const n = h.notifications.find((x) => x.kind === 'safety_new');
  assert.ok(n, 'nouvelle alerte notifiée');
  assert.ok(!/épuisée/.test(JSON.stringify(h)), 'aucun texte de message dans l\'accueil');
  assert.ok(h.stats.some((x) => x.key === 'safety_open' && x.value >= 1));
  assert.ok(h.latest.length >= 1);
  assert.ok(!('user_pid' in h.latest[0]), 'pas de pseudonyme dans l\'accueil');
  assert.equal((await home(ds)).notifications.some((x) => x.kind === 'safety_new'), false);

  // Attribution à un collègue : lui seul est prévenu
  const ev = eventId || n.ref_id;
  assert.equal((await call(api.base, 'POST', `/admin/safety/${ev}/assign`, { token: sr.access, body: { reviewer_id: sr2.id } })).status, 204);
  assert.ok(has(await home(sr2), 'safety_assigned', ev));
  assert.equal(has(await home(sr), 'safety_assigned', ev), false);
  h = await home(sr2);
  assert.ok(h.stats.some((x) => x.key === 'safety_mine' && x.value >= 1));
});

test('demande de suppression : le responsable des données est notifié', async () => {
  const ds = await staffLogin(api.base, 'Data steward');
  const u = await signup(api.base);
  const r = await call(api.base, 'POST', '/me/requests', { token: u.access, body: { type: 'deletion' } });
  const h = await home(ds);
  assert.ok(has(h, 'request_new', String(r.body.request_id)));
  assert.ok(h.badges.requests >= 1);
  assert.ok(Array.isArray(h.kpis), 'le responsable voit les indicateurs B7 en haut de l\'accueil');
});

test('administrateur : supervision seulement (comptes, jeu de données, indicateurs agrégés)', async () => {
  const ad = await staffLogin(api.base, 'Admin');
  const h = await home(ad);
  assert.ok(Array.isArray(h.kpis));
  assert.ok(h.stats.some((x) => x.key === 'staff_active'));
  for (const [m, p] of [['GET', '/admin/kb'], ['GET', '/admin/safety'], ['GET', '/admin/requests'],
    ['GET', '/admin/organisations'], ['GET', '/admin/access-log'], ['GET', '/admin/consents/register'], ['GET', '/admin/answers']]) {
    assert.equal((await call(api.base, m, p, { token: ad.access })).status, 403, `${p} interdit à l'administrateur`);
  }
  assert.equal((await call(api.base, 'GET', '/admin/staff', { token: ad.access })).status, 200);
  assert.equal((await call(api.base, 'GET', '/admin/dashboard', { token: ad.access })).status, 200);
});

test('profil en libre-service : chacun change son mot de passe, l\'administrateur ne le peut plus', async () => {
  const ad = await staffLogin(api.base, 'Admin');
  const ct = await staffLogin(api.base, 'Content team');
  // L'ancienne route de réinitialisation par l'administrateur n'existe plus
  const reset = await call(api.base, 'POST', `/admin/staff/${ct.id}/password`, { token: ad.access, body: { password: 'Nouveau12345x' } });
  assert.equal(reset.status, 404);

  let r = await call(api.base, 'POST', '/admin/me/password', { token: ct.access, body: { current_password: 'Mauvais12345', new_password: 'Nouveau12345x' } });
  assert.equal(r.status, 400);
  assert.equal(r.body.error, 'wrong_current_password');
  r = await call(api.base, 'POST', '/admin/me/password', { token: ct.access, body: { current_password: STAFF_PASSWORD, new_password: 'faible' } });
  assert.equal(r.body.error, 'weak_password');
  r = await call(api.base, 'POST', '/admin/me/password', { token: ct.access, body: { current_password: STAFF_PASSWORD, new_password: STAFF_PASSWORD } });
  assert.equal(r.body.error, 'same_password');
  r = await call(api.base, 'POST', '/admin/me/password', { token: ct.access, body: { current_password: STAFF_PASSWORD, new_password: 'Nouveau12345x' } });
  assert.equal(r.status, 204);
  assert.equal((await call(api.base, 'GET', '/admin/me', { token: ct.access })).status, 200, 'la session en cours reste ouverte');
  const old = await call(api.base, 'POST', '/auth/staff/login', { body: { login: ct.login, password: STAFF_PASSWORD } });
  assert.equal(old.status, 401, 'l\'ancien mot de passe ne marche plus');
  const fresh = await call(api.base, 'POST', '/auth/staff/login', { body: { login: ct.login, password: 'Nouveau12345x' } });
  // Bon mot de passe accepté (201, ou 429 si un code MFA vient déjà d'être envoyé à ce compte)
  assert.ok([201, 429].includes(fresh.status), String(fresh.status));
  assert.notEqual(fresh.body.error, 'bad_credentials');
});

test('accueil : une statistique propre à chaque rôle, sur les 7 derniers jours', async () => {
  const expected = { 'Safety reviewer': 'safety_week', 'Clinical reviewer': 'kb_validated_week',
    'Content team': 'kb_published', 'Data steward': 'requests_closed_week', Admin: 'staff_logins' };
  for (const [role, key] of Object.entries(expected)) {
    const s = await staffLogin(api.base, role);
    const h = await home(s);
    assert.equal(h.chart.key, key, role);
    assert.equal(h.chart.series.length, 7, `${role} : 7 jours`);
    assert.ok(h.chart.series.every((n) => Number.isInteger(n) && n >= 0));
    assert.ok(Array.isArray(h.chart.chips) && h.chart.chips.length >= 2);
    assert.ok(h.todo === null || (typeof h.todo.kind === 'string' && h.todo.count > 0));
    if (h.todo && /^(safety|kb_|org_|requests)/.test(h.todo.kind)) assert.ok(h.todo.ref_id, `${role} : l'élément à ouvrir`);
  }
  // L'administrateur vient de se connecter : au moins 1 membre connecté aujourd'hui
  const ad = await staffLogin(api.base, 'Admin');
  assert.ok((await home(ad)).chart.value >= 1);
});

test('annuaire : la pastille de la tuile baisse dès qu\'un service est revérifié', async () => {
  const ct = await staffLogin(api.base, 'Content team');
  const before = (await home(ct)).badges.directory;
  const outdated = (await call(api.base, 'GET', '/admin/organisations?outdated=true', { token: ct.access })).body;
  assert.ok(outdated.length >= 1, 'le jeu de données contient des services à revérifier');
  assert.equal(before, outdated.length, 'même nombre que la liste « à revérifier »');
  const today = new Date().toISOString().slice(0, 10);
  const r = await call(api.base, 'POST', `/admin/organisations/${outdated[0].org_id}/verify`,
    { token: ct.access, body: { verified_date: today, verification_method: 'Phone call' } });
  assert.equal(r.status, 204);
  const after = (await home(ct)).badges.directory;
  assert.equal(after, before - 1);
});

test('numéros d\'aide : saisis par l\'équipe contenu seulement, publiés dans le catalogue', async () => {
  const ct = await staffLogin(api.base, 'Content team');
  const sr = await staffLogin(api.base, 'Safety reviewer');
  assert.equal((await call(api.base, 'PUT', '/admin/help-resources', { token: sr.access, body: { emergency: '190' } })).status, 403);
  const bad = await call(api.base, 'PUT', '/admin/help-resources', { token: ct.access, body: { emergency: 'appelez-moi' } });
  assert.equal(bad.body.error, 'invalid_phone');
  assert.equal((await call(api.base, 'PUT', '/admin/help-resources',
    { token: ct.access, body: { emergency: '000', listening_line: '00 000 000' } })).status, 204);
  let cat = (await call(api.base, 'GET', '/catalog/sync')).body;
  assert.deepEqual(cat.help, { emergency: '000', listening_line: '00 000 000' });
  // Vide = retiré : l'appli affiche une consigne sans numéro
  await call(api.base, 'PUT', '/admin/help-resources', { token: ct.access, body: { emergency: '', listening_line: '' } });
  cat = (await call(api.base, 'GET', '/catalog/sync')).body;
  assert.deepEqual(cat.help, { emergency: null, listening_line: null });
});
