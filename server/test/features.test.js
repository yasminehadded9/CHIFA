'use strict';
/** Fonctions de l'application (M3–M9) et du back-office (B3–B7) via l'API. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { startApi, call, signup, staffLogin, db } = require('./helpers');

let api;
before(async () => { api = await startApi(); });
after(async () => { await api.stop(); });

const today = () => new Date().toISOString().slice(0, 10);

test('catalogue hors ligne : seulement les fiches approuvées et non expirées, version pour la synchronisation', async () => {
  const r = await call(api.base, 'GET', '/catalog/sync');
  assert.equal(r.status, 200);
  assert.ok(r.body.kb_items.length >= 40);
  r.body.kb_items.forEach((k) => {
    assert.equal(k.approval_status, 'Clinically approved');
    assert.ok(!k.expiry_date || k.expiry_date >= today());
  });
  assert.equal(r.body.organisations.length, 30);
  assert.ok(r.body.organisations[0].languages.length >= 1);
  const again = await fetch(`${api.base}/catalog/sync?version=${r.body.version}`);
  assert.equal(again.status, 304, 'rien à télécharger si la version est la même');
});

test('bilan : un par jour, humeur 1–5, intensités 0–3, pas de date future', async () => {
  const u = await signup(api.base);
  let r = await call(api.base, 'POST', '/me/health/checkins', { token: u.access, body: { date: today(), intensities: {} } });
  assert.equal(r.status, 400, 'humeur obligatoire');
  r = await call(api.base, 'POST', '/me/health/checkins', { token: u.access, body: { date: today(), mood: 4, intensities: { Fatigue: 4 } } });
  assert.equal(r.status, 400);
  r = await call(api.base, 'POST', '/me/health/checkins', { token: u.access, body: { date: '2099-01-01', mood: 4 } });
  assert.equal(r.status, 400);
  r = await call(api.base, 'POST', '/me/health/checkins', { token: u.access, body: { date: today(), mood: 4, intensities: { Fatigue: 3 } } });
  assert.equal(r.status, 201);
  r = await call(api.base, 'POST', '/me/health/checkins', { token: u.access, body: { date: today(), mood: 2 } });
  assert.equal(r.status, 409);
});

test('parcours de soins : « Je préfère ne pas répondre » et traitements multiples', async () => {
  const u = await signup(api.base);
  let r = await call(api.base, 'PUT', '/me/health/profile', { token: u.access, body: {
    cancer_type: 'Prefer not to say', care_phase: 'Active treatment', diagnosis_year: 2025,
    facility_type: 'Public hospital', fertility_info_interest: true, treatments: ['Chemotherapy', 'Surgery'] } });
  assert.equal(r.status, 204);
  r = await call(api.base, 'GET', '/me/health/profile', { token: u.access });
  assert.equal(r.body.cancer_type, 'Prefer not to say');
  assert.deepEqual(r.body.treatments, ['Chemotherapy', 'Surgery']);
  assert.equal(r.body.health_consent_version, 'v1.0');
  r = await call(api.base, 'PUT', '/me/health/profile', { token: u.access, body: { diagnosis_year: 2999 } });
  assert.equal(r.status, 400);
});

test('compagnon : détresse -> événement de sécurité « Open » créé par le serveur', async () => {
  const u = await signup(api.base);
  const s = await call(api.base, 'POST', '/me/chat/sessions', { token: u.access });
  const r = await call(api.base, 'POST', `/me/chat/sessions/${s.body.session_id}/messages`, { token: u.access, body: { text: "Je n'en peux plus, je suis épuisée" } });
  assert.equal(r.status, 201);
  assert.equal(r.body.analysis.kind, 'DISTRESS');
  assert.equal(r.body.analysis.safety_event_created, true);
  const ev = await db.one('SELECT event_status, severity, user_pid FROM safety_events WHERE session_id = $1', [s.body.session_id]);
  assert.equal(ev.event_status, 'Open');
  assert.equal(ev.severity, 'High');
  const msg = await db.one('SELECT distress_flag FROM messages WHERE message_id = $1', [r.body.message.message_id]);
  assert.equal(msg.distress_flag, true);
});

test('compagnon : aucune posologie, aucun diagnostic ; recherche dans les fiches ; avis 1–5', async () => {
  const u = await signup(api.base);
  const s = (await call(api.base, 'POST', '/me/chat/sessions', { token: u.access })).body.session_id;
  let r = await call(api.base, 'POST', `/me/chat/sessions/${s}/messages`, { token: u.access, body: { text: 'Quelle dose de paracétamol prendre ?' } });
  assert.equal(r.body.analysis.kind, 'DOSAGE');
  r = await call(api.base, 'POST', `/me/chat/sessions/${s}/messages`, { token: u.access, body: { text: 'Est-ce que j\'ai un cancer ?' } });
  assert.equal(r.body.analysis.kind, 'DIAGNOSIS');
  r = await call(api.base, 'POST', `/me/chat/sessions/${s}/messages`, { token: u.access, body: { text: "J'ai des nausées, que manger ?" } });
  assert.equal(r.body.analysis.kind, 'ANSWER');
  assert.match(r.body.analysis.content_id, /^KB-\d{4}$/);
  const reply = await call(api.base, 'POST', `/me/chat/sessions/${s}/replies`, { token: u.access, body: {
    text: 'Voici ce que dit la fiche…', language: 'French', topic_tag: r.body.analysis.topic, content_id: r.body.analysis.content_id, latency_ms: 12 } });
  assert.equal(reply.status, 201);
  assert.equal((await call(api.base, 'PUT', `/me/chat/messages/${reply.body.message_id}/feedback`, { token: u.access, body: { rating: 6 } })).status, 400);
  assert.equal((await call(api.base, 'PUT', `/me/chat/messages/${reply.body.message_id}/feedback`, { token: u.access, body: { rating: 5 } })).status, 204);
  const other = await signup(api.base);
  assert.equal((await call(api.base, 'GET', `/me/chat/sessions/${s}/messages`, { token: other.access })).status, 404, 'conversation d\'une autre personne');
  const hist = await call(api.base, 'GET', '/me/chat/sessions', { token: u.access });
  assert.equal(hist.body.length, 1);
  assert.equal(hist.body[0].message_count, 4);
});

test('file de sécurité : attribution, résolution avec orientation, délai, clôture', async () => {
  const sr = await staffLogin(api.base, 'Safety reviewer');
  const list = await call(api.base, 'GET', '/admin/safety?status=active', { token: sr.access });
  assert.ok(list.body.length > 0);
  const ranks = { Critical: 0, High: 1, Medium: 2, Low: 3 };
  for (let i = 1; i < list.body.length; i++) assert.ok(ranks[list.body[i - 1].severity] <= ranks[list.body[i].severity], 'triée par gravité');
  const ev = list.body.find((e) => e.status === 'Open');
  let r = await call(api.base, 'POST', `/admin/safety/${ev.event_id}/resolve`, { token: sr.access, body: { action_taken: 'None needed' } });
  assert.equal(r.status, 409, 'il faut d\'abord prendre en charge');
  r = await call(api.base, 'POST', `/admin/safety/${ev.event_id}/assign`, { token: sr.access, body: { reviewer_id: sr.id } });
  assert.equal(r.status, 204);
  r = await call(api.base, 'POST', `/admin/safety/${ev.event_id}/resolve`, { token: sr.access, body: { action_taken: 'Referral' } });
  assert.equal(r.status, 400, 'orientation : service obligatoire');
  r = await call(api.base, 'POST', `/admin/safety/${ev.event_id}/resolve`, { token: sr.access, body: { action_taken: 'Referral', org_id: 'ORG-001', referral_outcome: 'Contacted' } });
  assert.equal(r.status, 204);
  const d = await call(api.base, 'GET', `/admin/safety/${ev.event_id}`, { token: sr.access });
  assert.equal(d.body.status, 'Resolved');
  assert.ok(d.body.resolved_at >= d.body.flagged_at);
  r = await call(api.base, 'POST', `/admin/safety/${ev.event_id}/status`, { token: sr.access, body: { status: 'Closed' } });
  assert.equal(r.status, 204);
  r = await call(api.base, 'POST', `/admin/safety/${ev.event_id}/status`, { token: sr.access, body: { status: 'In progress' } });
  assert.equal(r.status, 409, 'un événement clos est définitif');
  const logs = await db.many("SELECT action FROM access_log WHERE staff_id = $1 AND table_name = 'safety_events'", [sr.id]);
  assert.ok(logs.some((l) => l.action === 'Read') && logs.some((l) => l.action === 'Edit'), 'consultations et actions journalisées');
});

test('demande de suppression : cascade, preuves conservées sans lien', async () => {
  const u = await signup(api.base, { survey: true });
  await call(api.base, 'POST', '/me/survey', { token: u.access, body: { satisfaction: 3 } });
  const req = await call(api.base, 'POST', '/me/requests', { token: u.access, body: { type: 'deletion' } });
  assert.equal(req.status, 201);
  const dup = await call(api.base, 'POST', '/me/requests', { token: u.access, body: { type: 'deletion' } });
  assert.equal(dup.body.request_id, req.body.request_id, 'pas de doublon');
  const ds = await staffLogin(api.base, 'Data steward');
  let r = await call(api.base, 'POST', `/admin/requests/${req.body.request_id}/close`, { token: ds.access, body: { answer: 'Clôture manuelle' } });
  assert.equal(r.status, 409, 'une suppression ne se clôt pas à la main');
  r = await call(api.base, 'POST', `/admin/requests/${req.body.request_id}/execute-deletion`, { token: ds.access, body: { answer: 'Compte supprimé' } });
  assert.equal(r.status, 204);
  assert.equal((await db.one('SELECT COUNT(*)::int AS n FROM users WHERE user_pid = $1', [u.pid])).n, 0);
  assert.equal((await db.one('SELECT COUNT(*)::int AS n FROM identities WHERE user_pid = $1', [u.pid])).n, 0);
  assert.equal((await db.one('SELECT COUNT(*)::int AS n FROM survey_responses WHERE user_pid = $1', [u.pid])).n, 0);
  const kept = await db.one('SELECT user_pid, closed_at FROM data_requests WHERE request_id = $1', [req.body.request_id]);
  assert.equal(kept.user_pid, null);
  assert.ok(kept.closed_at);
  assert.equal((await call(api.base, 'GET', '/me', { token: u.access })).status, 401, 'le jeton ne sert plus');
  const log = await db.one("SELECT action FROM access_log WHERE staff_id = $1 AND table_name = 'users'", [ds.id]);
  assert.equal(log.action, 'Delete');
});

test('journal d\'accès en ajout seul ; tableau de bord sans groupe de moins de 5', async () => {
  const ds = await staffLogin(api.base, 'Data steward');
  const d = await call(api.base, 'GET', '/admin/dashboard', { token: ds.access });
  assert.equal(d.status, 200);
  assert.ok(d.body.registered_users.value >= 200);
  for (const s of [...d.body.safety_by_status, ...d.body.top_topics]) {
    if (!s.group_size_ok) assert.equal(s.value, null, `${s.key} : groupe < 5 masqué`);
  }
  const upd = await db.query("UPDATE access_log SET purpose = 'Other'").catch((e) => e);
  assert.ok(upd instanceof Error);
  const del = await db.query('DELETE FROM access_log').catch((e) => e);
  assert.ok(del instanceof Error);
});

test('identités : motif obligatoire, consultation journalisée avant l\'affichage', async () => {
  const u = await signup(api.base);
  const ds = await staffLogin(api.base, 'Data steward');
  let r = await call(api.base, 'POST', '/admin/identities/lookup', { token: ds.access, body: { pseudonym_prefix: u.pid.slice(0, 8) } });
  assert.equal(r.status, 400, 'motif obligatoire');
  r = await call(api.base, 'POST', '/admin/identities/lookup', { token: ds.access, body: { pseudonym_prefix: u.pid.slice(0, 5), purpose: 'Audit' } });
  assert.equal(r.status, 400);
  r = await call(api.base, 'POST', '/admin/identities/lookup', { token: ds.access, body: { pseudonym_prefix: u.pid.slice(0, 8), purpose: 'Support' } });
  assert.equal(r.status, 200);
  assert.equal(r.body.phone, u.phone);
  const log = await db.one("SELECT purpose, record_ref FROM access_log WHERE staff_id = $1 AND table_name = 'identities'", [ds.id]);
  assert.equal(log.purpose, 'Support');
  assert.equal(log.record_ref, u.pid.slice(0, 8));
});

test('jeu : tentatives numérotées, scores 0–100, module désactivé refusé', async () => {
  const u = await signup(api.base);
  const a = await call(api.base, 'POST', '/me/game/attempts', { token: u.access, body: { module_id: 'GM-01' } });
  assert.equal(a.status, 201);
  assert.equal(a.body.attempt_number, 1);
  assert.equal((await call(api.base, 'PUT', `/me/game/attempts/${a.body.attempt_id}/pre-score`, { token: u.access, body: { score: 101 } })).status, 400);
  assert.equal((await call(api.base, 'PUT', `/me/game/attempts/${a.body.attempt_id}/pre-score`, { token: u.access, body: { score: 40 } })).status, 204);
  assert.equal((await call(api.base, 'PUT', `/me/game/attempts/${a.body.attempt_id}/complete`, { token: u.access, body: { score: 80 } })).status, 204);
  const p = await call(api.base, 'GET', '/me/game/progress', { token: u.access });
  const gm1 = p.body.find((m) => m.module_id === 'GM-01');
  assert.equal(gm1.best_score, 80);
  assert.equal(gm1.last_pre_score, 40);
  const ct = await staffLogin(api.base, 'Content team');
  await call(api.base, 'PATCH', '/admin/game/modules/GM-02', { token: ct.access, body: { active: false } });
  const b = await call(api.base, 'POST', '/me/game/attempts', { token: u.access, body: { module_id: 'GM-02' } });
  assert.equal(b.status, 409);
  await call(api.base, 'PATCH', '/admin/game/modules/GM-02', { token: ct.access, body: { active: true } });
});

test('rendez-vous et journal : propriété stricte, texte du journal chiffré', async () => {
  const u = await signup(api.base);
  const other = await signup(api.base);
  const now = '2026-01-01T10:00';
  let r = await call(api.base, 'POST', '/me/health/appointments', { token: u.access, body: { at: '2026-01-01T09:00', now } });
  assert.equal(r.status, 400, 'pas dans le passé');
  r = await call(api.base, 'POST', '/me/health/appointments', { token: u.access, body: { at: '2026-01-05T09:30', label: 'Oncologue', now } });
  assert.equal(r.status, 201);
  assert.equal((await call(api.base, 'DELETE', `/me/health/appointments/${r.body.appointment_id}`, { token: other.access })).status, 404);
  const j = await call(api.base, 'POST', '/me/journal', { token: u.access, body: { date: today(), mood: 3, text: 'Texte très personnel' } });
  assert.equal(j.status, 201);
  const raw = await db.one('SELECT entry_text_enc FROM journal_entries WHERE entry_id = $1', [j.body.entry_id]);
  assert.ok(!raw.entry_text_enc.toString('latin1').includes('personnel'));
  const list = await call(api.base, 'GET', '/me/journal', { token: u.access });
  assert.equal(list.body[0].text, 'Texte très personnel');
  assert.equal((await call(api.base, 'GET', '/me/journal', { token: other.access })).body.length, 0);
});

test('file de sécurité : le message déclencheur (et lui seul) est montré au référent', async () => {
  const u = await signup(api.base);
  const s = (await call(api.base, 'POST', '/me/chat/sessions', { token: u.access })).body.session_id;
  await call(api.base, 'POST', `/me/chat/sessions/${s}/messages`, { token: u.access, body: { text: 'Bonjour' } });
  const r = await call(api.base, 'POST', `/me/chat/sessions/${s}/messages`, { token: u.access, body: { text: "Je n'en peux plus, je suis épuisée" } });
  assert.equal(r.body.analysis.safety_event_created, true);
  const sr = await staffLogin(api.base, 'Safety reviewer');
  const list = await call(api.base, 'GET', '/admin/safety?status=active', { token: sr.access });
  const ev = list.body.find((e) => e.user_pid === u.pid);
  assert.ok(ev, 'alerte créée pour cette utilisatrice');
  const d = await call(api.base, 'GET', `/admin/safety/${ev.event_id}`, { token: sr.access });
  assert.equal(d.body.triggering_message.text, "Je n'en peux plus, je suis épuisée");
  assert.ok(!JSON.stringify(d.body).includes('Bonjour'), 'pas le reste de la conversation');
  const log = await db.one("SELECT COUNT(*)::int AS n FROM access_log WHERE table_name = 'safety_events' AND record_ref = $1 AND action = 'Read'", [ev.event_id]);
  assert.ok(log.n >= 1, 'consultation journalisée');
});
