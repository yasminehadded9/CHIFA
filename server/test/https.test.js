'use strict';
/** HTTPS entre l'application et l'API (section 6) : certificat pour 10.0.2.2, TLS 1.2 minimum. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const os = require('os');
const path = require('path');
const https = require('https');
const crypto = require('crypto');
const { ensureCertificate } = require('../src/tls');
const { createApp } = require('../src/app');

test('certificat : localhost, 127.0.0.1 et 10.0.2.2 (émulateur Android) ; connexion TLS vérifiée', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'chifaa-tls-'));
  const keyFile = path.join(dir, 'server.key');
  const certFile = path.join(dir, 'server.crt');
  assert.equal(await ensureCertificate(keyFile, certFile), true);
  assert.equal(await ensureCertificate(keyFile, certFile), false, 'ne remplace pas un certificat existant');
  const x509 = new crypto.X509Certificate(fs.readFileSync(certFile));
  assert.match(x509.subjectAltName, /IP Address:10\.0\.2\.2/);
  assert.match(x509.subjectAltName, /DNS:localhost/);
  assert.ok(new Date(x509.validTo) > new Date(Date.now() + 365 * 86400000));

  const app = createApp({ jwtSecret: 'x'.repeat(32), dataKey: crypto.randomBytes(32), phoneHashKey: crypto.randomBytes(32),
    accessTokenSeconds: 900, userRefreshDays: 30, staffIdleMinutes: 15, simulatedSms: true });
  const server = https.createServer({ key: fs.readFileSync(keyFile), cert: fs.readFileSync(certFile), minVersion: 'TLSv1.2' }, app);
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const port = server.address().port;
  const get = (opts) => new Promise((resolve, reject) => {
    const req = https.get({ host: '127.0.0.1', port, path: '/health', ...opts }, (res) => {
      let body = '';
      res.on('data', (c) => { body += c; });
      res.on('end', () => resolve({ status: res.statusCode, body, headers: res.headers }));
    });
    req.on('error', reject);
  });
  try {
    const ok = await get({ ca: fs.readFileSync(certFile) });
    assert.equal(ok.status, 200);
    assert.equal(ok.headers['strict-transport-security'], 'max-age=31536000');
    assert.equal(ok.headers['cache-control'], 'no-store');
    await assert.rejects(get({}), 'un client sans le certificat épinglé refuse la connexion');
    await assert.rejects(get({ ca: fs.readFileSync(certFile), maxVersion: 'TLSv1.1', minVersion: 'TLSv1' }));
  } finally {
    server.close();
    fs.rmSync(dir, { recursive: true, force: true });
  }
});
