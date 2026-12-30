'use strict';
/** Assemblage de l'API Express (sans démarrer le serveur : utilisé aussi par les tests). */
const express = require('express');
const path = require('path');
const fs = require('fs');
const YAML = require('yaml');
const swaggerUi = require('swagger-ui-express');
const auth = require('./lib/auth');
const crypto = require('./lib/crypto');
const { errorHandler, notFound } = require('./lib/errors');

function createApp(cfg) {
  auth.init(cfg);
  crypto.init(cfg);
  const app = express();
  app.disable('x-powered-by');
  app.set('etag', false);
  app.use(express.json({ limit: '100kb' }));

  // Android (HttpURLConnection) ne sait pas envoyer PATCH : POST + X-HTTP-Method-Override: PATCH
  app.use((req, res, next) => {
    if (req.method === 'POST' && String(req.get('X-HTTP-Method-Override') || '').toUpperCase() === 'PATCH') req.method = 'PATCH';
    next();
  });

  // En-têtes de sécurité et aucune mise en cache des réponses (données personnelles)
  app.use((req, res, next) => {
    res.set({
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'no-referrer',
      'Strict-Transport-Security': 'max-age=31536000',
    });
    next();
  });

  app.get('/health', (req, res) => res.json({ status: 'ok', service: 'chifaa-api' }));

  // Documentation OpenAPI (section 6) : fichier brut + interface Swagger
  const specPath = path.join(__dirname, '..', 'openapi.yaml');
  const spec = YAML.parse(fs.readFileSync(specPath, 'utf8'));
  app.get('/openapi.yaml', (req, res) => res.type('text/yaml').send(fs.readFileSync(specPath, 'utf8')));
  app.use('/docs', (req, res, next) => { res.set('Cache-Control', 'no-cache'); next(); }, swaggerUi.serve, swaggerUi.setup(spec));

  const api = express.Router();
  api.use('/auth', require('./routes/auth')(cfg));
  api.use('/catalog', require('./routes/catalog')());
  api.use('/me', auth.requireUser);
  api.use('/me/health', require('./routes/health')());
  api.use('/me/journal', require('./routes/health').journalRoutes());
  api.use('/me/chat', require('./routes/chat')());
  api.use('/me/game', require('./routes/activities').gameRoutes());
  api.use('/me/survey', require('./routes/activities').surveyRoutes());
  api.use('/me', require('./routes/me')());
  api.use('/admin', require('./routes/admin')());
  api.use((req, res, next) => next(notFound('route_not_found', `Route inconnue : ${req.method} ${req.path}`)));

  app.use('/api/v1', api);
  app.use((req, res) => res.status(404).json({ error: 'route_not_found', message: 'Route inconnue' }));
  app.use(errorHandler);
  return app;
}

module.exports = { createApp };
