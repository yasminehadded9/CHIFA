'use strict';
/**
 * Référentiels publics : bibliothèque (M4), annuaire (M6), modules du jeu (M8).
 * Lecture sans compte : ce sont des contenus validés, sans donnée personnelle.
 * L'application les garde en copie locale (SQLite) pour la lecture hors ligne et
 * se resynchronise au retour du réseau avec GET /catalog/sync.
 */
const express = require('express');
const crypto = require('crypto');
const db = require('../db');
const { notFound } = require('../lib/errors');

const KB_FIELDS = `content_id, title, topic, language, content_text, source_type, source_reference, evidence_level,
  local_applicability, content_version, approval_status, review_date, expiry_date, is_fictional,
  clinical_reviewer, superseded_by`;
const VISIBLE = `approval_status = 'Clinically approved' AND (expiry_date IS NULL OR expiry_date >= CURRENT_DATE)`;

async function organisations(where = '', params = []) {
  return db.many(
    `SELECT o.org_id, o.org_name, o.service_type, o.governorate, o.contact_phone, o.address, o.cost,
            o.verified_date, o.verification_method,
            COALESCE(array_agg(l.language ORDER BY l.language) FILTER (WHERE l.language IS NOT NULL), '{}') AS languages
       FROM organisations o LEFT JOIN organisation_languages l ON l.org_id = o.org_id
      ${where} GROUP BY o.org_id ORDER BY o.org_name`, params);
}

module.exports = function catalogRoutes() {
  const r = express.Router();

  /**
   * GET /catalog/sync?version=...
   * Tout le référentiel en un appel (quelques dizaines de fiches et de services).
   * version = empreinte du contenu : si l'appli a déjà la bonne version -> 304 (rien à télécharger).
   */
  r.get('/sync', async (req, res) => {
    const kb = await db.many(`SELECT ${KB_FIELDS} FROM kb_items WHERE ${VISIBLE} ORDER BY content_id`);
    const orgs = await organisations();
    const modules = await db.many('SELECT module_id, title, topic, active FROM game_modules ORDER BY module_id');
    // Numéros d'aide saisis par l'équipe CHIFAA (null tant qu'ils ne sont pas saisis)
    const helpRows = await db.many('SELECT resource_key, phone FROM help_resources');
    const help = { emergency: null, listening_line: null };
    for (const h of helpRows) help[h.resource_key] = h.phone;
    const version = crypto.createHash('sha256').update(JSON.stringify([kb, orgs, modules, help])).digest('hex').slice(0, 16);
    if (req.query.version === version) return res.status(304).end();
    res.json({ version, synced_at: new Date().toISOString(), kb_items: kb, organisations: orgs, game_modules: modules, help });
  });

  r.get('/kb', async (req, res) => {
    res.json(await db.many(`SELECT ${KB_FIELDS} FROM kb_items WHERE ${VISIBLE} ORDER BY content_id`));
  });

  r.get('/kb/:id', async (req, res) => {
    const k = await db.one(`SELECT ${KB_FIELDS} FROM kb_items WHERE content_id = $1 AND ${VISIBLE}`, [req.params.id]);
    if (!k) throw notFound('kb_not_found', 'Fiche introuvable ou non validée');
    res.json(k);
  });

  r.get('/organisations', async (req, res) => {
    const where = [];
    const params = [];
    if (req.query.governorate) { params.push(req.query.governorate); where.push(`o.governorate = $${params.length}`); }
    if (req.query.service_type) { params.push(req.query.service_type); where.push(`o.service_type = $${params.length}`); }
    res.json(await organisations(where.length ? `WHERE ${where.join(' AND ')}` : '', params));
  });

  r.get('/organisations/:id', async (req, res) => {
    const list = await organisations('WHERE o.org_id = $1', [req.params.id]);
    if (!list.length) throw notFound('org_not_found');
    res.json(list[0]);
  });

  r.get('/game/modules', async (req, res) => {
    res.json(await db.many('SELECT module_id, title, topic, active FROM game_modules WHERE active ORDER BY module_id'));
  });

  return r;
};

module.exports.organisations = organisations;
module.exports.KB_FIELDS = KB_FIELDS;
