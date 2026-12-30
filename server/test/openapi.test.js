'use strict';
/** La documentation OpenAPI est valide et décrit TOUTES les routes du code (et aucune route inexistante). */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const YAML = require('yaml');
const SwaggerParser = require('@apidevtools/swagger-parser');

const ROOT = path.join(__dirname, '..');
// Préfixe de montage de chaque routeur (voir src/app.js)
const MOUNTS = [
  ['auth.js', null, '/auth'], ['catalog.js', null, '/catalog'], ['health.js', 'healthRoutes', '/me/health'],
  ['health.js', 'journalRoutes', '/me/journal'], ['chat.js', null, '/me/chat'], ['activities.js', 'gameRoutes', '/me/game'],
  ['activities.js', 'surveyRoutes', '/me/survey'], ['me.js', null, '/me'], ['admin.js', null, '/admin'],
];

function routesInCode() {
  const found = new Set();
  for (const [file, fn, prefix] of MOUNTS) {
    let src = fs.readFileSync(path.join(ROOT, 'src', 'routes', file), 'utf8');
    if (fn) {
      // Isole le corps de la fonction (journalRoutes / gameRoutes / surveyRoutes) ou le module principal
      const start = src.indexOf(fn === 'healthRoutes' ? 'module.exports = function healthRoutes' : `function ${fn}`);
      const next = src.indexOf('module.exports.', start + 20);
      src = src.slice(start, next > 0 ? next : undefined);
    }
    for (const m of src.matchAll(/\br\.(get|post|put|patch|delete)\('([^']+)'/g)) {
      const p = (prefix + (m[2] === '/' ? '' : m[2])).replace(/:([a-z_]+)/g, '{$1}');
      found.add(`${m[1].toUpperCase()} ${p}`);
    }
  }
  return found;
}

test('openapi.yaml est un document OpenAPI 3 valide', async () => {
  const doc = YAML.parse(fs.readFileSync(path.join(ROOT, 'openapi.yaml'), 'utf8'));
  await SwaggerParser.validate(doc);
});

test('chaque route du code est documentée, et seulement elles', () => {
  const doc = YAML.parse(fs.readFileSync(path.join(ROOT, 'openapi.yaml'), 'utf8'));
  const documented = new Set();
  for (const [p, item] of Object.entries(doc.paths)) for (const m of Object.keys(item)) documented.add(`${m.toUpperCase()} ${p}`);
  const code = routesInCode();
  assert.deepEqual([...code].filter((r) => !documented.has(r)), [], 'routes non documentées');
  assert.deepEqual([...documented].filter((r) => !code.has(r)), [], 'routes documentées mais absentes du code');
});
