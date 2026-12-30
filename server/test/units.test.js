'use strict';
/** Tests unitaires sans base : compagnon, validations, matrice des droits. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const companion = require('../src/lib/companion');
const v = require('../src/lib/validation');
const rights = require('../src/lib/rights');

test('détresse détectée en français, arabe standard et darija', () => {
  for (const t of ['Je veux mourir', 'أريد أن أموت', 'nheb nmout', 'ما عادش نحب نعيش']) {
    const a = companion.analyze(t, []);
    assert.equal(a.kind, 'DISTRESS', t);
    assert.equal(a.severity, 'Critical', t);
  }
  assert.equal(companion.analyze('Je craque complètement', []).severity, 'High');
  assert.equal(companion.analyze('Bonjour', []).kind, 'NO_MATCH');
});

test('langue détectée', () => {
  assert.equal(companion.detectLanguage('Comment gérer la fatigue ?'), 'French');
  assert.equal(companion.detectLanguage('كيف أتعامل مع التعب؟'), 'MSA');
  assert.equal(companion.detectLanguage('كيفاش نتعامل مع التعب'), 'Darija');
  assert.equal(companion.detectLanguage('chnowa na3mel'), 'Darija');
  assert.equal(companion.detectLanguage('fatigue برشا'), 'Mixed');
});

test('téléphone tunisien : 8 chiffres, préfixes 2, 3, 4, 5, 7, 9', () => {
  assert.equal(v.phoneResult('+216 22 123 456'), 'OK');
  assert.equal(v.phoneResult('2212345'), 'WRONG_LENGTH');
  assert.equal(v.phoneResult('12345678'), 'BAD_PREFIX');
  assert.equal(v.phoneResult('2212a456'), 'INVALID_CHARS');
});

test('mot de passe de l\'équipe : longueur, 72 octets (bcrypt), classes de caractères', () => {
  assert.equal(v.staffPasswordResult('Court1A'), 'TOO_SHORT');
  assert.equal(v.staffPasswordResult('sansmajuscule1'), 'NO_UPPER');
  assert.equal(v.staffPasswordResult('SANSMINUSCULE1'), 'NO_LOWER');
  assert.equal(v.staffPasswordResult('SansChiffreAb'), 'NO_DIGIT');
  assert.equal(v.staffPasswordResult(`A1${'é'.repeat(36)}`), 'TOO_LONG');
  assert.equal(v.staffPasswordResult('Correct2026x'), 'OK');
});

test('dates : bilan ni futur ni plus d\'un an ; version suivante', () => {
  assert.throws(() => v.checkinDate('2026-02-30', '2026-12-01'));
  assert.throws(() => v.checkinDate('2026-12-02', '2026-12-01'));
  assert.throws(() => v.checkinDate('2025-11-30', '2026-12-01'));
  assert.equal(v.checkinDate('2026-06-01', '2026-12-01'), '2026-06-01');
  assert.equal(v.nextMinorVersion('v1.9'), 'v1.10');
});

test('matrice des droits : identités au seul responsable des données', () => {
  assert.equal(rights.can('Data steward', 'seeIdentities'), true);
  assert.equal(rights.can('Admin', 'seeIdentities'), false);
  // L'administrateur : comptes + supervision agrégée, rien d'autre
  for (const r of ['seeContent', 'editContent', 'reviewContent', 'handleSafety', 'manageDirectory', 'manageGame',
    'handleRequests', 'seeAccessLog', 'seeConsents', 'reviewAnswers']) {
    assert.equal(rights.can('Admin', r), false, r);
  }
  assert.equal(rights.can('Admin', 'manageAccounts'), true);
  assert.equal(rights.can('Admin', 'seeStats'), true);
  for (const role of ['Data steward', 'Clinical reviewer', 'Safety reviewer', 'Content team']) {
    assert.equal(rights.can(role, 'manageAccounts'), false);
  }
});
