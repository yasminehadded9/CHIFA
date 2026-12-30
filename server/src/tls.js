'use strict';
/**
 * Certificat HTTPS du serveur de démonstration.
 * Créé au premier lancement (auto-signé, 2 ans) pour localhost, 127.0.0.1 et 10.0.2.2
 * (adresse du PC vue depuis l'émulateur Android). La CLÉ PRIVÉE reste dans le dossier de
 * secrets (jamais dans le dépôt). Le CERTIFICAT public est copié dans l'application
 * (app/src/main/assets/chifaa_api_cert.pem) : l'appli ne fait confiance qu'à lui (épinglage).
 */
const fs = require('fs');
const path = require('path');
const selfsigned = require('selfsigned');

async function ensureCertificate(keyFile, certFile, extraHosts = []) {
  if (fs.existsSync(keyFile) && fs.existsSync(certFile)) return false;
  fs.mkdirSync(path.dirname(keyFile), { recursive: true });
  const notBefore = new Date(Date.now() - 24 * 3600 * 1000);
  const notAfter = new Date(notBefore);
  notAfter.setFullYear(notAfter.getFullYear() + 2);
  const altNames = [
    { type: 2, value: 'localhost' },
    { type: 7, ip: '127.0.0.1' },
    { type: 7, ip: '10.0.2.2' },
    ...extraHosts.map((h) => (/^\d+\.\d+\.\d+\.\d+$/.test(h) ? { type: 7, ip: h } : { type: 2, value: h })),
  ];
  const pems = await selfsigned.generate([{ name: 'commonName', value: 'chifaa-api' }, { name: 'organizationName', value: 'CHIFAA (démo)' }], {
    keyType: 'rsa', keySize: 2048, algorithm: 'sha256', notBeforeDate: notBefore, notAfterDate: notAfter,
    extensions: [
      { name: 'basicConstraints', cA: false },
      { name: 'keyUsage', digitalSignature: true, keyEncipherment: true },
      { name: 'extKeyUsage', serverAuth: true },
      { name: 'subjectAltName', altNames },
    ],
  });
  fs.writeFileSync(keyFile, pems.private, { mode: 0o600 });
  fs.writeFileSync(certFile, pems.cert);
  return true;
}

module.exports = { ensureCertificate };
