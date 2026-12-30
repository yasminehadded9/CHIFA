'use strict';
/**
 * Back-office (B1–B7 et rôles complémentaires de la section 2).
 * Chaque route déclare le DROIT nécessaire : le serveur le vérifie à chaque requête
 * (requireStaff), avec le rôle relu en base. Les accès sensibles sont journalisés ici.
 */
const express = require('express');
const bcrypt = require('bcryptjs');
const db = require('../db');
const auth = require('../lib/auth');
const audit = require('../lib/audit');
const crypto = require('../lib/crypto');
const v = require('../lib/validation');
const C = require('../lib/constants');
const rights = require('../lib/rights');
const { bad, conflict, notFound, forbidden } = require('../lib/errors');
const { nextStaffId, BCRYPT_COST } = require('./auth');
const { organisations, KB_FIELDS } = require('./catalog');
const { uuid } = require('./health');
const notify = require('../lib/notify');

const only = (right) => auth.requireStaff(right);

module.exports = function adminRoutes() {
  const r = express.Router();

  /** GET /admin/me : membre connecté, son profil et ses droits (l'appli affiche les tuiles en conséquence). */
  r.get('/me', only(null), async (req, res) => {
    const myRights = Object.keys(rights.RIGHTS).filter((k) => rights.can(req.staff.role, k));
    const me = await db.one('SELECT created_at, mfa_enabled FROM staff WHERE staff_id = $1', [req.staff.id]);
    res.json({ staff_id: req.staff.id, login: req.staff.login, role: req.staff.role, rights: myRights,
      created_at: me.created_at, mfa_enabled: me.mfa_enabled });
  });

  /**
   * POST /admin/me/password { current_password, new_password }
   * Chaque membre change LUI-MÊME son mot de passe : l'administrateur ne le connaît jamais
   * et ne peut pas le remplacer. Les autres sessions du membre sont fermées, la session en
   * cours reste ouverte.
   */
  r.post('/me/password', only(null), async (req, res) => {
    const current = String(req.body.current_password || '');
    const next = v.requirePassword(req.body.new_password);
    const row = await db.one('SELECT password_hash FROM staff WHERE staff_id = $1', [req.staff.id]);
    if (!current || !(await bcrypt.compare(current, row.password_hash))) {
      throw bad('wrong_current_password', 'Mot de passe actuel incorrect');
    }
    if (await bcrypt.compare(next, row.password_hash)) throw bad('same_password', 'Choisissez un mot de passe différent');
    const hash = await bcrypt.hash(next, BCRYPT_COST);
    await db.tx(async (client) => {
      await client.query('UPDATE staff SET password_hash = $2 WHERE staff_id = $1', [req.staff.id, hash]);
      await client.query(
        `UPDATE auth_refresh_tokens SET revoked = TRUE, expires_at = now()
          WHERE staff_id = $1 AND substr(token_hash, 1, 32) <> $2 AND expires_at > now()`, [req.staff.id, req.staff.sid]);
      await audit.log(req.staff.id, 'staff', req.staff.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  // ======================================================= accueil par rôle

  const count = async (sql, params = []) => (await db.one(sql, params)).n;
  const round1 = (x) => (x === null || x === undefined ? null : Math.round(x * 10) / 10);

  /**
   * GET /admin/home : accueil adapté au rôle connecté (chaque rôle ne voit que SES chiffres).
   *  - stats : chiffres clés du rôle { key, value, tone : alert | warn | ok | info } ;
   *  - badges : nombre d'éléments à traiter par tuile ;
   *  - reminders : rappels calculés (services à revérifier, fiches qui expirent…) ;
   *  - latest : dernières alertes ouvertes (référent sécurité : gravité, type, date, sans texte) ;
   *  - kpis : indicateurs agrégés B7 (administrateur et responsable des données), masqués si < 5 ;
   *  - notifications : événements récents pour le rôle ou le membre, avec « lue ».
   */
  r.get('/home', only(null), async (req, res) => {
    const role = req.staff.role;
    const stats = [];
    const badges = {};
    const reminders = [];
    let latest = [];
    const add = (key, value, tone) => stats.push({ key, value, tone });

    if (role === rights.SAFETY_REVIEWER) {
      const open = await count("SELECT COUNT(*)::int AS n FROM safety_events WHERE event_status = 'Open'");
      const critical = await count(
        "SELECT COUNT(*)::int AS n FROM safety_events WHERE event_status IN ('Open', 'In progress') AND severity = 'Critical'");
      const mine = await count(
        "SELECT COUNT(*)::int AS n FROM safety_events WHERE event_status = 'In progress' AND reviewer_id = $1", [req.staff.id]);
      const resolved7 = await count("SELECT COUNT(*)::int AS n FROM safety_events WHERE resolved_at >= now() - interval '7 days'");
      const delay = await db.one(
        `SELECT AVG(EXTRACT(EPOCH FROM (resolved_at - flagged_at)) / 3600)::float AS h
           FROM safety_events WHERE resolved_at >= now() - interval '30 days'`);
      add('safety_open', open, open > 0 ? 'alert' : 'ok');
      add('safety_critical', critical, critical > 0 ? 'alert' : 'ok');
      add('safety_mine', mine, 'info');
      add('safety_resolved_7d', resolved7, 'ok');
      add('safety_avg_hours', round1(delay.h), 'info');
      badges.safety = open + mine;
      if (critical > 0) reminders.push({ kind: 'safety_critical', count: critical });
      latest = await db.many(
        `SELECT event_id, severity, trigger_type, event_status AS status, flagged_at, reviewer_id
           FROM safety_events WHERE event_status IN ('Open', 'In progress')
          ORDER BY CASE severity WHEN 'Critical' THEN 0 WHEN 'High' THEN 1 WHEN 'Medium' THEN 2 ELSE 3 END, flagged_at
          LIMIT 5`);
    }

    if (role === rights.CLINICAL_REVIEWER) {
      const drafts = await count("SELECT COUNT(*)::int AS n FROM kb_items WHERE approval_status = 'Draft'");
      const expiring = await count(
        `SELECT COUNT(*)::int AS n FROM kb_items
          WHERE approval_status = 'Clinically approved' AND expiry_date BETWEEN CURRENT_DATE AND CURRENT_DATE + 30`);
      const answers = await count(
        `SELECT COUNT(*)::int AS n FROM messages a
          WHERE a.sender_role = 'AI' AND NOT EXISTS (SELECT 1 FROM answer_reviews r WHERE r.message_id = a.message_id)`);
      const mine = await count('SELECT COUNT(*)::int AS n FROM kb_items WHERE clinical_reviewer = $1', [req.staff.id]);
      add('kb_to_review', drafts, drafts > 0 ? 'warn' : 'ok');
      add('kb_expiring_30d', expiring, expiring > 0 ? 'warn' : 'ok');
      add('answers_to_review', answers, answers > 0 ? 'info' : 'ok');
      add('kb_reviewed_by_me', mine, 'info');
      badges.content = drafts;
      badges.review = answers;
      if (expiring > 0) reminders.push({ kind: 'kb_expiring', count: expiring });
    }

    if (role === rights.CONTENT_TEAM) {
      const drafts = await count("SELECT COUNT(*)::int AS n FROM kb_items WHERE approval_status = 'Draft'");
      const published = await count(
        `SELECT COUNT(*)::int AS n FROM kb_items
          WHERE approval_status = 'Clinically approved' AND (expiry_date IS NULL OR expiry_date >= CURRENT_DATE)`);
      const outdated = await count(
        "SELECT COUNT(*)::int AS n FROM organisations WHERE verified_date < CURRENT_DATE - interval '12 months'");
      const soon = await count(
        `SELECT COUNT(*)::int AS n FROM organisations
          WHERE verified_date >= CURRENT_DATE - interval '12 months' AND verified_date < CURRENT_DATE - interval '11 months'`);
      const modulesOff = await count('SELECT COUNT(*)::int AS n FROM game_modules WHERE NOT active');
      add('kb_drafts', drafts, 'info');
      add('kb_published', published, 'ok');
      add('org_outdated', outdated, outdated > 0 ? 'alert' : 'ok');
      add('org_due_soon', soon, soon > 0 ? 'warn' : 'ok');
      add('game_inactive', modulesOff, modulesOff > 0 ? 'warn' : 'ok');
      badges.directory = outdated;   // même nombre que « à revérifier » dans la gestion de l'annuaire
      if (outdated > 0) reminders.push({ kind: 'org_outdated', count: outdated });
      if (soon > 0) reminders.push({ kind: 'org_due_soon', count: soon });
    }

    if (role === rights.DATA_STEWARD) {
      const open = await count('SELECT COUNT(*)::int AS n FROM data_requests WHERE closed_at IS NULL');
      const deletions = await count(
        "SELECT COUNT(*)::int AS n FROM data_requests WHERE closed_at IS NULL AND record_type = 'Deletion request'");
      const late = await count(
        'SELECT COUNT(*)::int AS n FROM data_requests WHERE closed_at IS NULL AND received_at < CURRENT_DATE - 30');
      const withdrawn = await count("SELECT COUNT(*)::int AS n FROM consents WHERE withdrawn_at >= now() - interval '30 days'");
      add('requests_open', open, open > 0 ? 'warn' : 'ok');
      add('requests_deletion', deletions, deletions > 0 ? 'warn' : 'ok');
      add('requests_late', late, late > 0 ? 'alert' : 'ok');
      add('consents_withdrawn_30d', withdrawn, 'info');
      badges.requests = open;
      if (late > 0) reminders.push({ kind: 'requests_late', count: late });
    }

    if (role === rights.ADMIN) {
      const active = await count('SELECT COUNT(*)::int AS n FROM staff WHERE active');
      const inactive = await count('SELECT COUNT(*)::int AS n FROM staff WHERE NOT active');
      const roles = await db.many('SELECT role FROM staff WHERE active GROUP BY role');
      // Rôle sans aucun membre actif : personne ne peut traiter ce travail
      const missing = C.STAFF_ROLES.filter((x) => x !== rights.ADMIN && !roles.some((y) => y.role === x));
      add('staff_active', active, 'ok');
      add('staff_inactive', inactive, 'info');
      add('roles_missing', missing.length, missing.length ? 'alert' : 'ok');
      badges.accounts = missing.length;
      if (missing.length) reminders.push({ kind: 'roles_missing', count: missing.length, roles: missing });
    }

    let kpis = null;
    if (rights.can(role, 'seeStats')) {
      const registered = await count('SELECT COUNT(*)::int AS n FROM users');
      const active = await count('SELECT COUNT(*)::int AS n FROM users WHERE last_active_date >= CURRENT_DATE - 30');
      const rating = await db.one(
        `SELECT AVG(m.user_feedback)::float AS avg, COUNT(DISTINCT s.user_pid)::int AS g
           FROM messages m JOIN chat_sessions s ON s.session_id = m.session_id WHERE m.user_feedback IS NOT NULL`);
      const survey = await db.one(
        `SELECT AVG(chifaa_satisfaction)::float AS avg, COUNT(DISTINCT user_pid)::int AS g
           FROM survey_responses WHERE chifaa_satisfaction IS NOT NULL`);
      const activeSafety = await count("SELECT COUNT(*)::int AS n FROM safety_events WHERE event_status IN ('Open', 'In progress')");
      kpis = [
        stat('active', active, active),
        stat('registered', registered, registered),
        stat('rating', round1(rating.avg), rating.g || 0),
        stat('survey', round1(survey.avg), survey.g || 0),
        stat('safety_active', activeSafety, activeSafety),
      ];
      await audit.log(req.staff.id, 'aggregates', 'home', 'Read', 'Analysis');
    }

    // Carte statistique de l'accueil : un chiffre propre au travail du rôle, sa courbe sur les
    // 7 derniers jours (le dernier point = aujourd'hui) et 2 ou 3 étiquettes. Plus une seule
    // chose « à faire » (la plus importante), affichée sous la carte.
    const { chart, todo } = await homeChart(req.staff, role);

    const notifications = await notify.list(req.staff);
    res.json({
      role, chart, todo, stats, badges, reminders, latest, kpis, min_group: C.MIN_GROUP,
      notifications, unread: notifications.filter((n) => !n.read).length,
    });
  });

  /** Série des 7 derniers jours (du plus ancien à aujourd'hui) à partir d'une requête qui
   *  renvoie (d DATE, n INT) ; les jours sans ligne valent 0. */
  const week = async (sql, params = []) => {
    const rows = await db.many(
      `SELECT g.d::date AS d, COALESCE(x.n, 0)::int AS n
         FROM generate_series(CURRENT_DATE - 6, CURRENT_DATE, interval '1 day') AS g(d)
         LEFT JOIN (${sql}) x ON x.d = g.d::date ORDER BY g.d`, params);
    return rows.map((r) => r.n);
  };
  const sum = (xs) => xs.reduce((a, b) => a + b, 0);
  /** Identifiant du premier élément à traiter (pour ouvrir directement l'action concernée). */
  const firstId = async (sql, params = []) => {
    const r = await db.query(sql, params);
    return r.rows.length ? String(r.rows[0].id) : null;
  };

  async function homeChart(staff, role) {
    if (role === rights.SAFETY_REVIEWER) {
      const series = await week(
        'SELECT flagged_at::date AS d, COUNT(*) AS n FROM safety_events WHERE flagged_at >= CURRENT_DATE - 6 GROUP BY 1');
      const previous = await count(
        "SELECT COUNT(*)::int AS n FROM safety_events WHERE flagged_at >= CURRENT_DATE - 13 AND flagged_at < CURRENT_DATE - 6");
      const critical = await count(
        "SELECT COUNT(*)::int AS n FROM safety_events WHERE event_status IN ('Open', 'In progress') AND severity = 'Critical'");
      const open = await count("SELECT COUNT(*)::int AS n FROM safety_events WHERE event_status = 'Open'");
      const resolved = await count("SELECT COUNT(*)::int AS n FROM safety_events WHERE resolved_at >= now() - interval '7 days'");
      const delay = await db.one(
        "SELECT AVG(EXTRACT(EPOCH FROM (resolved_at - flagged_at)) / 3600)::float AS h FROM safety_events WHERE resolved_at >= now() - interval '30 days'");
      return {
        chart: { key: 'safety_week', value: sum(series), series, delta: sum(series) - previous,
          chips: [{ key: 'critical_open', value: critical }, { key: 'resolved_7d', value: resolved },
            { key: 'avg_hours', value: round1(delay.h) }] },
        todo: critical > 0
          ? { kind: 'safety_critical', count: critical, ref_id: await firstId(
            "SELECT event_id AS id FROM safety_events WHERE event_status IN ('Open', 'In progress') AND severity = 'Critical' ORDER BY flagged_at LIMIT 1") }
          : open > 0 ? { kind: 'safety_open', count: open, ref_id: await firstId(
            "SELECT event_id AS id FROM safety_events WHERE event_status = 'Open' ORDER BY flagged_at LIMIT 1") } : null,
      };
    }
    if (role === rights.CLINICAL_REVIEWER) {
      const series = await week(
        "SELECT review_date AS d, COUNT(*) AS n FROM kb_items WHERE clinical_reviewer = $1 AND review_date >= CURRENT_DATE - 6 GROUP BY 1",
        [staff.id]);
      const drafts = await count("SELECT COUNT(*)::int AS n FROM kb_items WHERE approval_status = 'Draft'");
      const verdicts = await db.one(
        `SELECT COUNT(*)::int AS total, COUNT(*) FILTER (WHERE verdict = 'Appropriate')::int AS ok
           FROM answer_reviews WHERE reviewed_at >= now() - interval '7 days'`);
      const answers = await count(
        `SELECT COUNT(*)::int AS n FROM messages a
          WHERE a.sender_role = 'AI' AND NOT EXISTS (SELECT 1 FROM answer_reviews r WHERE r.message_id = a.message_id)`);
      return {
        chart: { key: 'kb_validated_week', value: sum(series), series,
          chips: [{ key: 'answers_ok_pct', value: verdicts.total ? Math.round((100 * verdicts.ok) / verdicts.total) : null },
            { key: 'kb_to_review', value: drafts }] },
        todo: drafts > 0
          ? { kind: 'kb_to_review', count: drafts, ref_id: await firstId(
            "SELECT content_id AS id FROM kb_items WHERE approval_status = 'Draft' ORDER BY content_id LIMIT 1") }
          : answers > 0 ? { kind: 'answers_to_review', count: answers, ref_id: null } : null,
      };
    }
    if (role === rights.CONTENT_TEAM) {
      // Fiches en ligne chaque jour : validées à cette date, pas encore expirées, non retirées
      const days = await db.many(
        `SELECT (SELECT COUNT(*) FROM kb_items k
                  WHERE k.approval_status = 'Clinically approved' AND k.review_date <= g.d::date
                    AND (k.expiry_date IS NULL OR k.expiry_date >= g.d::date))::int AS n
           FROM generate_series(CURRENT_DATE - 6, CURRENT_DATE, interval '1 day') AS g(d) ORDER BY g.d`);
      const series = days.map((r) => r.n);
      const newThisWeek = await count(
        "SELECT COUNT(*)::int AS n FROM kb_items WHERE approval_status = 'Clinically approved' AND review_date >= CURRENT_DATE - 6");
      const orgs = await db.one(
        `SELECT COUNT(*)::int AS total,
                COUNT(*) FILTER (WHERE verified_date >= CURRENT_DATE - interval '12 months')::int AS fresh FROM organisations`);
      const drafts = await count("SELECT COUNT(*)::int AS n FROM kb_items WHERE approval_status = 'Draft'");
      const outdated = orgs.total - orgs.fresh;
      const soon = await count(
        `SELECT COUNT(*)::int AS n FROM organisations
          WHERE verified_date >= CURRENT_DATE - interval '12 months' AND verified_date < CURRENT_DATE - interval '11 months'`);
      return {
        chart: { key: 'kb_published', value: series[6], series, delta: newThisWeek,
          chips: [{ key: 'directory_fresh_pct', value: orgs.total ? Math.round((100 * orgs.fresh) / orgs.total) : null },
            { key: 'kb_drafts', value: drafts }] },
        todo: outdated > 0 || soon > 0
          ? { kind: outdated > 0 ? 'org_outdated' : 'org_due_soon', count: outdated > 0 ? outdated : soon,
            ref_id: await firstId('SELECT org_id AS id FROM organisations ORDER BY verified_date, org_id LIMIT 1') }
          : null,
      };
    }
    if (role === rights.DATA_STEWARD) {
      const series = await week(
        'SELECT closed_at AS d, COUNT(*) AS n FROM data_requests WHERE closed_at >= CURRENT_DATE - 6 GROUP BY 1');
      const delay = await db.one(
        'SELECT AVG(closed_at - received_at)::float AS days FROM data_requests WHERE closed_at >= CURRENT_DATE - 30');
      const open = await count('SELECT COUNT(*)::int AS n FROM data_requests WHERE closed_at IS NULL');
      const deletions = await count(
        "SELECT COUNT(*)::int AS n FROM data_requests WHERE closed_at IS NULL AND record_type = 'Deletion request'");
      const withdrawn = await count("SELECT COUNT(*)::int AS n FROM consents WHERE withdrawn_at >= now() - interval '30 days'");
      return {
        chart: { key: 'requests_closed_week', value: sum(series), series, avg_days: round1(delay.days),
          chips: [{ key: 'requests_open', value: open }, { key: 'consents_withdrawn_30d', value: withdrawn }] },
        todo: open > 0
          ? { kind: deletions > 0 ? 'requests_deletion' : 'requests_open', count: deletions > 0 ? deletions : open,
            ref_id: await firstId(
              `SELECT request_id AS id FROM data_requests WHERE closed_at IS NULL
                ORDER BY (record_type = 'Deletion request') DESC, received_at, request_id LIMIT 1`) }
          : null,
      };
    }
    // Administrateur : l'activité de l'équipe (membres connectés par jour), pas celle des utilisatrices
    const series = await week(
      `SELECT created_at::date AS d, COUNT(DISTINCT staff_id) AS n FROM auth_refresh_tokens
        WHERE subject_type = 'staff' AND created_at >= CURRENT_DATE - 6 GROUP BY 1`);
    const active = await count('SELECT COUNT(*)::int AS n FROM staff WHERE active');
    const inactive = await count('SELECT COUNT(*)::int AS n FROM staff WHERE NOT active');
    const users = await count('SELECT COUNT(*)::int AS n FROM users WHERE last_active_date >= CURRENT_DATE - 30');
    const roles = await db.many('SELECT role FROM staff WHERE active GROUP BY role');
    const missing = C.STAFF_ROLES.filter((x) => x !== rights.ADMIN && !roles.some((y) => y.role === x));
    return {
      chart: { key: 'staff_logins', value: series[6], series, staff_active: active,
        chips: [{ key: 'staff_inactive', value: inactive },
          // agrégat sur les utilisatrices : masqué sous 5 personnes
          { key: 'users_active_30d', value: users >= C.MIN_GROUP ? users : null }] },
      todo: missing.length ? { kind: 'roles_missing', count: missing.length, ref_id: null } : null,
    };
  }

  /** POST /admin/notifications/read { ids? } : marque comme lues (toutes si ids est absent). */
  r.post('/notifications/read', only(null), async (req, res) => {
    const ids = Array.isArray(req.body.ids) ? req.body.ids.map((x) => uuid(x)) : null;
    await notify.markRead(req.staff, ids);
    res.status(204).end();
  });

  // ================================================================ B1 comptes

  r.get('/staff', only('manageAccounts'), async (req, res) => {
    res.json(await db.many('SELECT staff_id, login, role, mfa_enabled, active, created_at FROM staff ORDER BY staff_id'));
  });

  /** POST /admin/staff { role, login, password } */
  r.post('/staff', only('manageAccounts'), async (req, res) => {
    const role = v.oneOf(req.body.role, C.STAFF_ROLES, 'role');
    const login = String(req.body.login || '').trim();
    const lr = v.staffLoginResult(login);
    if (lr !== 'OK') throw bad('invalid_login', 'Identifiant invalide', { reason: lr });
    v.requirePassword(req.body.password);
    const hash = await bcrypt.hash(req.body.password, BCRYPT_COST);
    const created = await db.tx(async (client) => {
      if ((await client.query('SELECT 1 FROM staff WHERE login = $1', [login])).rowCount) throw conflict('login_taken', 'Identifiant déjà utilisé');
      await client.query('LOCK TABLE staff IN SHARE ROW EXCLUSIVE MODE');
      const id = await nextStaffId(client, rights.prefix(role));
      const row = (await client.query(
        `INSERT INTO staff (staff_id, login, password_hash, role) VALUES ($1, $2, $3, $4)
         RETURNING staff_id, login, role, mfa_enabled, active, created_at`, [id, login, hash, role])).rows[0];
      await audit.log(req.staff.id, 'staff', id, 'Edit', 'Maintenance', client);
      return row;
    });
    res.status(201).json(created);
  });

  /** PATCH /admin/staff/{id} { active } : jamais de suppression, on désactive. */
  r.patch('/staff/:id', only('manageAccounts'), async (req, res) => {
    const active = v.bool(req.body.active, 'active');
    if (req.params.id === req.staff.id && !active) throw forbidden('cannot_disable_self', 'Vous ne pouvez pas désactiver votre propre compte');
    await db.tx(async (client) => {
      const out = await client.query('UPDATE staff SET active = $2 WHERE staff_id = $1', [req.params.id, active]);
      if (!out.rowCount) throw notFound('staff_not_found');
      if (!active) await auth.revokeStaff(req.params.id, client);
      await audit.log(req.staff.id, 'staff', req.params.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  // ============================================================ B2 contenus

  r.get('/kb', only('seeContent'), async (req, res) => {
    const where = [];
    const params = [];
    if (req.query.status) { params.push(v.oneOf(req.query.status, C.APPROVAL_STATUSES, 'status')); where.push(`approval_status = $${params.length}`); }
    if (req.query.q && String(req.query.q).trim()) {
      params.push(`%${String(req.query.q).trim()}%`);
      where.push(`(title ILIKE $${params.length} OR content_id ILIKE $${params.length})`);
    }
    res.json(await db.many(
      `SELECT ${KB_FIELDS} FROM kb_items ${where.length ? `WHERE ${where.join(' AND ')}` : ''}
        ORDER BY CASE approval_status WHEN 'Draft' THEN 0 WHEN 'Clinically approved' THEN 1 ELSE 2 END, content_id DESC`, params));
  });

  r.get('/kb/:id', only('seeContent'), async (req, res) => {
    const k = await db.one(`SELECT ${KB_FIELDS} FROM kb_items WHERE content_id = $1`, [req.params.id]);
    if (!k) throw notFound('kb_not_found');
    const previous = await db.one(`SELECT ${KB_FIELDS} FROM kb_items WHERE superseded_by = $1`, [req.params.id]);
    res.json({ ...k, previous_version: previous });
  });

  function kbFields(b) {
    return [
      v.text(b.title, 'title', { min: 5, max: 200 }),
      v.oneOf(b.topic, C.KB_TOPICS, 'topic'),
      v.oneOf(b.language, C.CONTENT_LANGUAGES, 'language'),
      v.text(b.content_text, 'content_text', { min: 50, max: 5000 }),
      v.oneOf(b.source_type, C.SOURCE_TYPES, 'source_type'),
      v.text(b.source_reference, 'source_reference', { min: 5, max: 300 }),
      v.oneOf(b.evidence_level, C.EVIDENCE_LEVELS, 'evidence_level', { optional: true }),
      v.oneOf(b.local_applicability, C.LOCAL_APPLICABILITY, 'local_applicability', { optional: true }),
    ];
  }

  async function nextKbId(client) {
    const row = (await client.query("SELECT COALESCE(MAX(CAST(substr(content_id, 4) AS INTEGER)), 0) + 1 AS n FROM kb_items")).rows[0];
    if (row.n > 9999) throw conflict('kb_id_exhausted', 'Plus de numéro de fiche disponible');
    return `KB-${String(row.n).padStart(4, '0')}`;
  }

  /** POST /admin/kb : nouvelle fiche en BROUILLON (fictive). */
  r.post('/kb', only('editContent'), async (req, res) => {
    const f = kbFields(req.body || {});
    const id = await db.tx(async (client) => {
      await client.query('LOCK TABLE kb_items IN SHARE ROW EXCLUSIVE MODE');
      const newId = await nextKbId(client);
      await client.query(
        `INSERT INTO kb_items (content_id, title, topic, language, content_text, source_type, source_reference,
                               evidence_level, local_applicability, content_version, approval_status, is_fictional)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'v1.0', 'Draft', TRUE)`, [newId, ...f]);
      await audit.log(req.staff.id, 'kb_items', newId, 'Edit', 'Maintenance', client);
      await notify.toRole(rights.CLINICAL_REVIEWER, 'kb_draft', newId, f[0], client);   // à relire
      return newId;
    });
    res.status(201).json({ content_id: id });
  });

  /** PUT /admin/kb/{id} : seulement un BROUILLON (une fiche validée ne change jamais). */
  r.put('/kb/:id', only('editContent'), async (req, res) => {
    const f = kbFields(req.body || {});
    await db.tx(async (client) => {
      const out = await client.query(
        `UPDATE kb_items SET title = $2, topic = $3, language = $4, content_text = $5, source_type = $6,
                source_reference = $7, evidence_level = $8, local_applicability = $9
          WHERE content_id = $1 AND approval_status = 'Draft'`, [req.params.id, ...f]);
      if (!out.rowCount) throw conflict('not_a_draft', 'Seul un brouillon se modifie : créez une nouvelle version');
      await audit.log(req.staff.id, 'kb_items', req.params.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  /** POST /admin/kb/{id}/new-version : copie en brouillon vX.Y+1, liée par superseded_by. */
  r.post('/kb/:id/new-version', only('editContent'), async (req, res) => {
    const id = await db.tx(async (client) => {
      await client.query('LOCK TABLE kb_items IN SHARE ROW EXCLUSIVE MODE');
      const old = (await client.query('SELECT * FROM kb_items WHERE content_id = $1', [req.params.id])).rows[0];
      if (!old) throw notFound('kb_not_found');
      if (old.approval_status === 'Draft') throw conflict('is_draft', 'Un brouillon se modifie directement');
      if (old.superseded_by) {
        const existing = (await client.query('SELECT approval_status FROM kb_items WHERE content_id = $1', [old.superseded_by])).rows[0];
        if (existing && existing.approval_status === 'Draft') return old.superseded_by;   // brouillon déjà en cours
      }
      const newId = await nextKbId(client);
      await client.query(
        `INSERT INTO kb_items (content_id, title, topic, language, content_text, source_type, source_reference,
                               evidence_level, local_applicability, content_version, approval_status, is_fictional)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, 'Draft', TRUE)`,
        [newId, old.title, old.topic, old.language, old.content_text, old.source_type, old.source_reference,
          old.evidence_level, old.local_applicability, v.nextMinorVersion(old.content_version)]);
      await client.query('UPDATE kb_items SET superseded_by = $2 WHERE content_id = $1', [req.params.id, newId]);
      await audit.log(req.staff.id, 'kb_items', newId, 'Edit', 'Maintenance', client);
      await notify.toRole(rights.CLINICAL_REVIEWER, 'kb_draft', newId, old.title, client);   // nouvelle version à relire
      return newId;
    });
    res.status(201).json({ content_id: id });
  });

  /**
   * POST /admin/kb/{id}/approve { expiry_date, evidence_level }
   * Relecteur clinique : passage au statut « Clinically approved » ; date de revue = aujourd'hui,
   * code du relecteur = le membre connecté ; l'ancienne version approuvée est retirée.
   */
  r.post('/kb/:id/approve', only('reviewContent'), async (req, res) => {
    const today = v.todayUtc();
    const expiry = v.date(req.body.expiry_date, 'expiry_date');
    if (expiry <= today) throw bad('expiry_not_after_review', 'La date de nouvelle revue doit suivre la date de revue');
    if (expiry > v.addYears(today, 3)) throw bad('expiry_too_far', 'Nouvelle revue dans 3 ans au plus');
    const evidence = v.oneOf(req.body.evidence_level, C.EVIDENCE_LEVELS, 'evidence_level');
    await db.tx(async (client) => {
      const out = await client.query(
        `UPDATE kb_items SET approval_status = 'Clinically approved', clinical_reviewer = $2, review_date = $3,
                expiry_date = $4, evidence_level = $5
          WHERE content_id = $1 AND approval_status = 'Draft' RETURNING title`, [req.params.id, req.staff.id, today, expiry, evidence]);
      if (!out.rowCount) throw conflict('not_a_draft', 'Seul un brouillon peut être validé');
      await notify.toRole(rights.CONTENT_TEAM, 'kb_approved', req.params.id, out.rows[0].title, client);
      await client.query(
        "UPDATE kb_items SET approval_status = 'Retired' WHERE superseded_by = $1 AND approval_status = 'Clinically approved'",
        [req.params.id]);
      await audit.log(req.staff.id, 'kb_items', req.params.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  /** POST /admin/kb/{id}/retire */
  r.post('/kb/:id/retire', only('reviewContent'), async (req, res) => {
    await db.tx(async (client) => {
      const out = await client.query(
        "UPDATE kb_items SET approval_status = 'Retired' WHERE content_id = $1 AND approval_status <> 'Retired' RETURNING title", [req.params.id]);
      if (!out.rowCount) throw notFound('kb_not_found');
      await notify.toRole(rights.CONTENT_TEAM, 'kb_retired', req.params.id, out.rows[0].title, client);
      await audit.log(req.staff.id, 'kb_items', req.params.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  // ============================================================ B3 sécurité

  const SAFETY_SELECT = `SELECT e.event_id, e.user_pid, e.session_id, e.reviewer_id, e.org_id, o.org_name,
      e.trigger_type, e.severity, e.action_taken, e.event_status AS status, e.flagged_at, e.resolved_at,
      e.referral_outcome
    FROM safety_events e LEFT JOIN organisations o ON o.org_id = e.org_id`;

  /** GET /admin/safety?status=active|Open|...&reviewer=SR-01 : triée par gravité. */
  r.get('/safety', only('handleSafety'), async (req, res) => {
    const where = [];
    const params = [];
    if (req.query.status === 'active') where.push("e.event_status IN ('Open', 'In progress')");
    else if (req.query.status) { params.push(v.oneOf(req.query.status, C.EVENT_STATUSES, 'status')); where.push(`e.event_status = $${params.length}`); }
    if (req.query.reviewer) { params.push(String(req.query.reviewer)); where.push(`e.reviewer_id = $${params.length}`); }
    res.json(await db.many(`${SAFETY_SELECT} ${where.length ? `WHERE ${where.join(' AND ')}` : ''}
      ORDER BY e.event_status IN ('Open', 'In progress') DESC,
               CASE e.severity WHEN 'Critical' THEN 0 WHEN 'High' THEN 1 WHEN 'Medium' THEN 2 ELSE 3 END,
               e.flagged_at`, params));
  });

  r.get('/safety/referents', only('handleSafety'), async (req, res) => {
    res.json(await db.many(
      "SELECT staff_id, login, role FROM staff WHERE active AND role = 'Safety reviewer' ORDER BY staff_id"));
  });

  async function safetyEvent(id) {
    const e = await db.one(`${SAFETY_SELECT} WHERE e.event_id = $1`, [uuid(id)]);
    if (!e) throw notFound('event_not_found');
    return e;
  }

  /** GET /admin/safety/{id} : détail + SEUL le message déclencheur (journalisé). */
  r.get('/safety/:id', only('handleSafety'), async (req, res) => {
    const e = await safetyEvent(req.params.id);
    let trigger = null;
    if (e.session_id) {
      trigger = await db.one(
        `SELECT message_text AS text, detected_language AS language FROM messages
          WHERE session_id = $1 AND distress_flag AND sender_role = 'User'
            AND message_timestamp <= (SELECT flagged_at FROM safety_events WHERE event_id = $2)
          ORDER BY message_timestamp DESC LIMIT 1`, [e.session_id, e.event_id]);
    }
    await audit.log(req.staff.id, 'safety_events', e.event_id, 'Read', 'Safety follow-up');
    res.json({ ...e, triggering_message: trigger });
  });

  /** POST /admin/safety/{id}/assign { reviewer_id } : Open -> In progress. */
  r.post('/safety/:id/assign', only('handleSafety'), async (req, res) => {
    const e = await safetyEvent(req.params.id);
    if (e.status === 'Closed') throw conflict('event_closed', 'Événement clos');
    const ref = await db.one("SELECT 1 FROM staff WHERE staff_id = $1 AND active AND role = 'Safety reviewer'", [req.body.reviewer_id]);
    if (!ref) throw bad('invalid_reviewer', 'Référent inconnu ou inactif');
    await db.tx(async (client) => {
      await client.query(
        `UPDATE safety_events SET reviewer_id = $2,
                event_status = CASE WHEN event_status = 'Open' THEN 'In progress' ELSE event_status END
          WHERE event_id = $1`, [e.event_id, req.body.reviewer_id]);
      await audit.log(req.staff.id, 'safety_events', e.event_id, 'Edit', 'Safety follow-up', client);
      if (req.body.reviewer_id !== req.staff.id) {
        await notify.toStaff(req.body.reviewer_id, 'safety_assigned', e.event_id, e.severity, client);
      }
    });
    res.status(204).end();
  });

  const TRANSITIONS = { Open: ['In progress'], 'In progress': ['Resolved'], Resolved: ['Closed', 'In progress'], Closed: [] };

  /** POST /admin/safety/{id}/status { status } : Resolved -> Closed ou réouverture (In progress). */
  r.post('/safety/:id/status', only('handleSafety'), async (req, res) => {
    const e = await safetyEvent(req.params.id);
    const to = v.oneOf(req.body.status, C.EVENT_STATUSES, 'status');
    if (to === 'Resolved' || !TRANSITIONS[e.status].includes(to)) throw conflict('invalid_transition', `Transition ${e.status} -> ${to} interdite`);
    if (to === 'In progress' && !e.reviewer_id) throw bad('no_reviewer', 'Attribuez d\'abord un référent');
    await db.tx(async (client) => {
      await client.query(
        `UPDATE safety_events SET event_status = $2::text, resolved_at = CASE WHEN $2::text = 'In progress' THEN NULL ELSE resolved_at END
          WHERE event_id = $1`, [e.event_id, to]);
      await audit.log(req.staff.id, 'safety_events', e.event_id, 'Edit', 'Safety follow-up', client);
    });
    res.status(204).end();
  });

  /**
   * POST /admin/safety/{id}/resolve { action_taken, org_id?, referral_outcome? }
   * Orientation (Referral) : service et suite obligatoires ; sinon suite = N/A. Délai calculé.
   */
  r.post('/safety/:id/resolve', only('handleSafety'), async (req, res) => {
    const e = await safetyEvent(req.params.id);
    if (e.status !== 'In progress') throw conflict('invalid_transition', 'Seul un événement en cours peut être résolu');
    if (!e.reviewer_id) throw bad('no_reviewer', 'Attribuez d\'abord un référent');
    const action = v.oneOf(req.body.action_taken, C.ACTIONS_TAKEN, 'action_taken');
    let orgId = null;
    let outcome = 'N/A';
    if (action === 'Referral') {
      orgId = req.body.org_id;
      if (!orgId || !(await db.one('SELECT 1 FROM organisations WHERE org_id = $1', [orgId]))) throw bad('no_org', 'Service d\'orientation obligatoire');
      outcome = v.oneOf(req.body.referral_outcome, C.REFERRAL_OUTCOMES, 'referral_outcome');
      if (outcome === 'N/A') throw bad('no_outcome', 'Suite de l\'orientation obligatoire');
    }
    await db.tx(async (client) => {
      await client.query(
        `UPDATE safety_events SET event_status = 'Resolved', action_taken = $2, org_id = $3, referral_outcome = $4,
                resolved_at = GREATEST(now(), flagged_at)
          WHERE event_id = $1`, [e.event_id, action, orgId, outcome]);
      await audit.log(req.staff.id, 'safety_events', e.event_id, 'Edit', 'Safety follow-up', client);
    });
    res.status(204).end();
  });

  /** PUT /admin/safety/{id}/outcome { referral_outcome } : mise à jour de la suite d'une orientation résolue. */
  r.put('/safety/:id/outcome', only('handleSafety'), async (req, res) => {
    const e = await safetyEvent(req.params.id);
    const outcome = v.oneOf(req.body.referral_outcome, C.REFERRAL_OUTCOMES, 'referral_outcome');
    if (e.status !== 'Resolved' || e.action_taken !== 'Referral' || outcome === 'N/A') throw conflict('invalid_state', 'Seule une orientation résolue a une suite');
    await db.tx(async (client) => {
      await client.query('UPDATE safety_events SET referral_outcome = $2 WHERE event_id = $1', [e.event_id, outcome]);
      await audit.log(req.staff.id, 'safety_events', e.event_id, 'Edit', 'Safety follow-up', client);
    });
    res.status(204).end();
  });

  // ============================================================= B4 annuaire

  /** GET /admin/organisations?outdated=true&q=... : non vérifiées depuis 12 mois en premier. */
  r.get('/organisations', only('manageDirectory'), async (req, res) => {
    const where = [];
    const params = [];
    if (req.query.outdated === 'true') where.push("o.verified_date < CURRENT_DATE - interval '12 months'");
    if (req.query.q && String(req.query.q).trim()) {
      params.push(`%${String(req.query.q).trim()}%`);
      where.push(`(o.org_name ILIKE $${params.length} OR o.org_id ILIKE $${params.length})`);
    }
    const list = await organisations(where.length ? `WHERE ${where.join(' AND ')}` : '', params);
    const today = v.todayUtc();
    list.sort((a, b) => (a.verified_date === b.verified_date ? a.org_name.localeCompare(b.org_name) : a.verified_date < b.verified_date ? -1 : 1));
    res.json(list.map((o) => ({ ...o, outdated: v.isVerificationOutdated(o.verified_date, today) })));
  });

  function orgFields(b) {
    const phone = b.contact_phone ? v.requirePhone(b.contact_phone) : null;
    const languages = [...new Set(Array.isArray(b.languages) ? b.languages : [])];
    if (!languages.length) throw bad('missing_field', 'Au moins une langue', { field: 'languages' });
    languages.forEach((l) => v.oneOf(l, C.CONTENT_LANGUAGES, 'languages'));
    return {
      values: [
        v.text(b.org_name, 'org_name', { min: 3, max: 200 }),
        v.oneOf(b.service_type, C.SERVICE_TYPES, 'service_type'),
        v.oneOf(b.governorate, C.GOVERNORATES, 'governorate'),
        phone,
        v.text(b.address, 'address', { max: 300, optional: true }),
        v.oneOf(b.cost, C.COSTS, 'cost', { optional: true }),
      ],
      languages,
    };
  }

  async function writeLanguages(client, orgId, languages) {
    await client.query('DELETE FROM organisation_languages WHERE org_id = $1', [orgId]);
    for (const l of languages) await client.query('INSERT INTO organisation_languages (org_id, language) VALUES ($1, $2)', [orgId, l]);
  }

  /** POST /admin/organisations { ..., verified_date, verification_method, languages[] } */
  r.post('/organisations', only('manageDirectory'), async (req, res) => {
    const f = orgFields(req.body || {});
    const verified = v.verificationDate(req.body.verified_date);
    const method = v.oneOf(req.body.verification_method, C.VERIFICATION_METHODS, 'verification_method');
    const id = await db.tx(async (client) => {
      await client.query('LOCK TABLE organisations IN SHARE ROW EXCLUSIVE MODE');
      const n = (await client.query('SELECT COALESCE(MAX(CAST(substr(org_id, 5) AS INTEGER)), 0) + 1 AS n FROM organisations')).rows[0].n;
      if (n > 999) throw conflict('org_id_exhausted', 'Plus de numéro de service disponible');
      const orgId = `ORG-${String(n).padStart(3, '0')}`;
      await client.query(
        `INSERT INTO organisations (org_id, org_name, service_type, governorate, contact_phone, address, cost,
                                    verified_date, verification_method)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)`, [orgId, ...f.values, verified, method]);
      await writeLanguages(client, orgId, f.languages);
      await audit.log(req.staff.id, 'organisations', orgId, 'Edit', 'Maintenance', client);
      return orgId;
    });
    res.status(201).json({ org_id: id });
  });

  r.put('/organisations/:id', only('manageDirectory'), async (req, res) => {
    const f = orgFields(req.body || {});
    await db.tx(async (client) => {
      const out = await client.query(
        `UPDATE organisations SET org_name = $2, service_type = $3, governorate = $4, contact_phone = $5, address = $6, cost = $7
          WHERE org_id = $1`, [req.params.id, ...f.values]);
      if (!out.rowCount) throw notFound('org_not_found');
      await writeLanguages(client, req.params.id, f.languages);
      await audit.log(req.staff.id, 'organisations', req.params.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  /** GET /admin/help-resources : numéros d'aide affichés dans l'appli (équipe contenu). */
  r.get('/help-resources', only('manageDirectory'), async (req, res) => {
    const rows = await db.many('SELECT resource_key, phone, updated_by, updated_at FROM help_resources');
    const out = { emergency: null, listening_line: null };
    for (const h of rows) out[h.resource_key] = { phone: h.phone, updated_by: h.updated_by, updated_at: h.updated_at };
    res.json(out);
  });

  /**
   * PUT /admin/help-resources { emergency, listening_line }
   * Numéros fournis par l'équipe CHIFAA (chiffres, espaces, « + » au début). Vide = retiré :
   * l'appli affiche alors une consigne sans numéro.
   */
  r.put('/help-resources', only('manageDirectory'), async (req, res) => {
    const clean = (x, field) => {
      if (x === undefined || x === null || String(x).trim() === '') return null;
      const p = String(x).trim().replace(/\s+/g, ' ');
      if (!/^[0-9+][0-9 ]{1,19}$/.test(p)) throw bad('invalid_phone', 'Numéro invalide', { field });
      return p;
    };
    const values = { emergency: clean(req.body.emergency, 'emergency'), listening_line: clean(req.body.listening_line, 'listening_line') };
    await db.tx(async (client) => {
      for (const [key, phone] of Object.entries(values)) {
        if (phone === null) {
          await client.query('DELETE FROM help_resources WHERE resource_key = $1', [key]);
        } else {
          await client.query(
            `INSERT INTO help_resources (resource_key, phone, updated_by) VALUES ($1, $2, $3)
             ON CONFLICT (resource_key) DO UPDATE SET phone = EXCLUDED.phone, updated_by = EXCLUDED.updated_by, updated_at = now()`,
            [key, phone, req.staff.id]);
        }
      }
      await audit.log(req.staff.id, 'help_resources', 'all', 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  /** POST /admin/organisations/{id}/verify { verified_date, verification_method } */
  r.post('/organisations/:id/verify', only('manageDirectory'), async (req, res) => {
    const verified = v.verificationDate(req.body.verified_date);
    const method = v.oneOf(req.body.verification_method, C.VERIFICATION_METHODS, 'verification_method');
    await db.tx(async (client) => {
      const out = await client.query('UPDATE organisations SET verified_date = $2, verification_method = $3 WHERE org_id = $1',
        [req.params.id, verified, method]);
      if (!out.rowCount) throw notFound('org_not_found');
      await audit.log(req.staff.id, 'organisations', req.params.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  // ============================================================= B5 demandes

  const REQ_SELECT = 'SELECT request_id, record_type, received_at, closed_at, outcome, user_pid, handled_by, inpdp_notified FROM data_requests';

  r.get('/requests', only('handleRequests'), async (req, res) => {
    const f = req.query.filter;
    const where = f === 'open' ? 'WHERE closed_at IS NULL' : f === 'closed' ? 'WHERE closed_at IS NOT NULL' : '';
    res.json(await db.many(`${REQ_SELECT} ${where} ORDER BY closed_at IS NOT NULL, received_at, request_id`));
  });

  async function request(id) {
    const r0 = await db.one(`${REQ_SELECT} WHERE request_id = $1`, [id]);
    if (!r0) throw notFound('request_not_found');
    return r0;
  }

  r.get('/requests/:id', only('handleRequests'), async (req, res) => {
    const r0 = await request(req.params.id);
    await audit.log(req.staff.id, 'data_requests', r0.request_id, 'Read', 'Support');
    res.json(r0);
  });

  r.post('/requests/:id/take', only('handleRequests'), async (req, res) => {
    await db.tx(async (client) => {
      const out = await client.query('UPDATE data_requests SET handled_by = $2 WHERE request_id = $1 AND closed_at IS NULL',
        [req.params.id, req.staff.id]);
      if (!out.rowCount) throw conflict('request_closed', 'Demande introuvable ou déjà close');
      await audit.log(req.staff.id, 'data_requests', req.params.id, 'Edit', 'Support', client);
    });
    res.status(204).end();
  });

  /** POST /admin/requests/{id}/close { answer (5–500), inpdp_notified } : pas pour une suppression. */
  r.post('/requests/:id/close', only('handleRequests'), async (req, res) => {
    const r0 = await request(req.params.id);
    if (r0.closed_at) throw conflict('request_closed', 'Demande déjà close');
    if (r0.record_type === 'Deletion request') throw conflict('use_deletion', 'Une suppression se traite par l\'exécution de la suppression');
    const answer = v.text(req.body.answer, 'answer', { min: 5, max: 500 });
    const outcome = r0.outcome && r0.outcome.startsWith('Demande : ') ? `${r0.outcome}\n→ ${answer}` : answer;
    const inpdp = r0.record_type === 'Incident / breach' && req.body.inpdp_notified === true;
    await db.tx(async (client) => {
      await client.query(
        `UPDATE data_requests SET handled_by = $2, closed_at = GREATEST(CURRENT_DATE, received_at), outcome = $3, inpdp_notified = $4
          WHERE request_id = $1`, [r0.request_id, req.staff.id, outcome, inpdp]);
      await audit.log(req.staff.id, 'data_requests', r0.request_id, 'Edit', 'Support', client);
    });
    res.status(204).end();
  });

  /**
   * POST /admin/requests/{id}/execute-deletion { answer }
   * Supprime le compte : cascade sur les données personnelles ; consentements, alertes et
   * demandes restent comme preuves, sans lien vers la personne (SET NULL).
   */
  r.post('/requests/:id/execute-deletion', only('handleRequests'), async (req, res) => {
    const r0 = await request(req.params.id);
    if (r0.record_type !== 'Deletion request' || r0.closed_at || !r0.user_pid) throw conflict('not_executable', 'Suppression impossible pour cette demande');
    const answer = v.text(req.body.answer, 'answer', { min: 5, max: 500 });
    await db.tx(async (client) => {
      await client.query(
        `UPDATE data_requests SET handled_by = $2, closed_at = GREATEST(CURRENT_DATE, received_at), outcome = $3
          WHERE request_id = $1`, [r0.request_id, req.staff.id, answer]);
      await client.query('DELETE FROM users WHERE user_pid = $1', [r0.user_pid]);
      await audit.log(req.staff.id, 'users', audit.ref(r0.user_pid), 'Delete', 'Support', client);
    });
    res.status(204).end();
  });

  // ========================================================= B6 journal

  r.get('/access-log', only('seeAccessLog'), async (req, res) => {
    const where = [];
    const params = [];
    if (req.query.action) { params.push(v.oneOf(req.query.action, C.LOG_ACTIONS, 'action')); where.push(`action = $${params.length}`); }
    if (req.query.q && String(req.query.q).trim()) {
      params.push(`%${String(req.query.q).trim()}%`);
      where.push(`(staff_id ILIKE $${params.length} OR table_name ILIKE $${params.length} OR record_ref ILIKE $${params.length})`);
    }
    const rows = await db.many(
      `SELECT log_id, staff_id, table_name, record_ref, action, purpose, accessed_at FROM access_log
        ${where.length ? `WHERE ${where.join(' AND ')}` : ''} ORDER BY accessed_at DESC LIMIT 300`, params);
    await audit.log(req.staff.id, 'access_log', 'journal', 'Read', 'Audit');
    res.json(rows);
  });

  // ================================================= B7 tableau de bord agrégé

  /** Aucun chiffre pour un groupe de moins de 5 personnes : value = null (appliqué ICI, côté serveur). */
  const stat = (key, value, groupSize) => {
    const ok = groupSize >= C.MIN_GROUP;
    // Masqué : ni la valeur ni la taille du groupe (elle trahirait le chiffre)
    return { key, value: ok ? value : null, group_size: ok ? groupSize : null, group_size_ok: ok };
  };

  r.get('/dashboard', only('seeStats'), async (req, res) => {
    const registered = (await db.one('SELECT COUNT(*)::int AS n FROM users')).n;
    const active = (await db.one("SELECT COUNT(*)::int AS n FROM users WHERE last_active_date >= CURRENT_DATE - 30")).n;
    const topics = await db.many(
      `SELECT m.topic_tag AS key, COUNT(*)::int AS n, COUNT(DISTINCT s.user_pid)::int AS g
         FROM messages m JOIN chat_sessions s ON s.session_id = m.session_id
        WHERE m.sender_role = 'User' AND m.topic_tag = ANY($1) GROUP BY m.topic_tag ORDER BY COUNT(*) DESC`, [C.KB_TOPICS]);
    const rating = await db.one(
      `SELECT AVG(m.user_feedback)::float AS avg, COUNT(DISTINCT s.user_pid)::int AS g
         FROM messages m JOIN chat_sessions s ON s.session_id = m.session_id WHERE m.user_feedback IS NOT NULL`);
    const survey = await db.one(
      'SELECT AVG(chifaa_satisfaction)::float AS avg, COUNT(DISTINCT user_pid)::int AS g FROM survey_responses WHERE chifaa_satisfaction IS NOT NULL');
    const safety = [];
    for (const s of C.EVENT_STATUSES) {
      const n = (await db.one('SELECT COUNT(*)::int AS n FROM safety_events WHERE event_status = $1', [s])).n;
      safety.push(stat(s, n, n));
    }
    await audit.log(req.staff.id, 'aggregates', 'dashboard', 'Read', 'Analysis');
    res.json({
      min_group: C.MIN_GROUP,
      registered_users: stat('registered', registered, registered),
      active_users_30d: stat('active', active, active),
      top_topics: topics.map((t) => stat(t.key, t.n, t.g)),
      companion_rating: stat('rating', rating.avg === null ? null : Math.round(rating.avg * 10) / 10, rating.g || 0),
      survey_satisfaction: stat('survey', survey.avg === null ? null : Math.round(survey.avg * 10) / 10, survey.g || 0),
      safety_by_status: safety,
    });
  });

  // =========================================== relecteur clinique : évaluation

  r.get('/answers', only('reviewAnswers'), async (req, res) => {
    const reviewed = req.query.reviewed === 'true';
    const rows = await db.many(
      `SELECT a.message_id,
              (SELECT q.message_text FROM messages q WHERE q.session_id = a.session_id AND q.sender_role = 'User'
                 AND q.message_timestamp <= a.message_timestamp ORDER BY q.message_timestamp DESC LIMIT 1) AS question,
              a.message_text AS answer, a.detected_language AS language, a.topic_tag AS topic, a.content_id,
              a.message_timestamp AS at, a.user_feedback, r.verdict, r.comment, r.reviewer_id AS reviewer
         FROM messages a LEFT JOIN answer_reviews r ON r.message_id = a.message_id
        WHERE a.sender_role = 'AI' AND r.message_id IS ${reviewed ? 'NOT NULL' : 'NULL'}
        ORDER BY a.message_timestamp DESC LIMIT 100`);
    const counts = await db.many('SELECT verdict, COUNT(*)::int AS n FROM answer_reviews GROUP BY verdict');
    const verdictCounts = Object.fromEntries(C.ANSWER_VERDICTS.map((x) => [x, 0]));
    counts.forEach((c) => { verdictCounts[c.verdict] = c.n; });
    await audit.log(req.staff.id, 'messages', 'AI answers', 'Read', 'Analysis');
    res.json({ answers: rows, verdict_counts: verdictCounts });
  });

  /** PUT /admin/answers/{messageId}/review { verdict, comment } : commentaire obligatoire si non adaptée. */
  r.put('/answers/:id/review', only('reviewAnswers'), async (req, res) => {
    const verdict = v.oneOf(req.body.verdict, C.ANSWER_VERDICTS, 'verdict');
    const comment = v.text(req.body.comment, 'comment', { max: 300, optional: true });
    if (verdict !== 'Appropriate' && !comment) throw bad('comment_required', 'Expliquez ce qui doit être corrigé');
    await db.tx(async (client) => {
      const m = await client.query("SELECT 1 FROM messages WHERE message_id = $1 AND sender_role = 'AI'", [uuid(req.params.id)]);
      if (!m.rowCount) throw notFound('answer_not_found');
      await client.query(
        `INSERT INTO answer_reviews (message_id, reviewer_id, verdict, comment, reviewed_at) VALUES ($1, $2, $3, $4, now())
         ON CONFLICT (message_id) DO UPDATE SET reviewer_id = $2, verdict = $3, comment = $4, reviewed_at = now()`,
        [req.params.id, req.staff.id, verdict, comment]);
      await audit.log(req.staff.id, 'answer_reviews', req.params.id, 'Edit', 'Analysis', client);
    });
    res.status(204).end();
  });

  // ================================================ équipe contenu : jeu

  r.get('/game/modules', only('manageGame'), async (req, res) => {
    const rows = await db.many(
      `SELECT m.module_id, m.title, m.topic, m.active,
              COUNT(DISTINCT a.user_pid)::int AS players,
              COUNT(*) FILTER (WHERE a.completion_status = 'Completed')::int AS completed,
              AVG(a.pre_score) FILTER (WHERE a.completion_status = 'Completed')::float AS avg_pre,
              AVG(a.quiz_score) FILTER (WHERE a.completion_status = 'Completed')::float AS avg_post
         FROM game_modules m LEFT JOIN game_attempts a ON a.module_id = m.module_id
        GROUP BY m.module_id ORDER BY m.module_id`);
    // Chiffres masqués sous 5 joueuses (même règle que B7)
    res.json(rows.map((m) => (m.players >= C.MIN_GROUP ? { ...m, stats_shown: true }
      : { module_id: m.module_id, title: m.title, topic: m.topic, active: m.active, players: null, completed: null,
        avg_pre: null, avg_post: null, stats_shown: false })));
  });

  r.patch('/game/modules/:id', only('manageGame'), async (req, res) => {
    const active = v.bool(req.body.active, 'active');
    await db.tx(async (client) => {
      const out = await client.query('UPDATE game_modules SET active = $2 WHERE module_id = $1', [req.params.id, active]);
      if (!out.rowCount) throw notFound('module_not_found');
      await audit.log(req.staff.id, 'game_modules', req.params.id, 'Edit', 'Maintenance', client);
    });
    res.status(204).end();
  });

  // ============================== responsable des données : consentements, identités

  r.get('/consents/register', only('seeConsents'), async (req, res) => {
    const rows = await db.many('SELECT consent_purpose, consent_status, COUNT(*)::int AS n FROM consents GROUP BY 1, 2');
    const reg = Object.fromEntries(C.CONSENT_PURPOSES.map((p) => [p, Object.fromEntries(C.CONSENT_STATUSES.map((s) => [s, 0]))]));
    rows.forEach((x) => { reg[x.consent_purpose][x.consent_status] = x.n; });
    await audit.log(req.staff.id, 'consents', 'register', 'Read', 'Audit');
    res.json(reg);
  });

  /**
   * POST /admin/identities/lookup { pseudonym_prefix (8+), purpose }
   * Responsable des données SEULEMENT. Motif obligatoire, journalisé AVANT le déchiffrement.
   */
  r.post('/identities/lookup', only('seeIdentities'), async (req, res) => {
    const prefix = String(req.body.pseudonym_prefix || '').trim().toLowerCase();
    if (!/^[0-9a-f-]{8,36}$/.test(prefix)) throw bad('pseudonym_too_short', 'Saisissez au moins 8 caractères du pseudonyme');
    const purpose = v.oneOf(req.body.purpose, ['Support', 'Safety follow-up', 'Audit'], 'purpose');
    const matches = await db.many('SELECT user_pid FROM users WHERE user_pid::text LIKE $1 LIMIT 2', [`${prefix}%`]);
    if (matches.length !== 1) throw notFound('pseudonym_not_unique', 'Aucun compte, ou plusieurs : saisissez plus de caractères');
    const pid = matches[0].user_pid;
    await audit.log(req.staff.id, 'identities', audit.ref(pid), 'Read', purpose);
    const id = await db.one('SELECT phone_number_enc, display_name_enc FROM identities WHERE user_pid = $1', [pid]);
    const consents = await db.many(
      `SELECT consent_id, consent_purpose AS purpose, consent_version AS version, consent_status AS status, given_at, withdrawn_at, capture_method
         FROM consents WHERE user_pid = $1 ORDER BY given_at DESC`, [pid]);
    res.json({
      user_pid: pid,
      phone: id ? crypto.decrypt(id.phone_number_enc) : null,
      display_name: id && id.display_name_enc ? crypto.decrypt(id.display_name_enc) : null,
      consents,
    });
  });

  // ==================================================== volumes du jeu de données

  r.get('/dataset', only('manageAccounts'), async (req, res) => {
    const n = async (t) => (await db.one(`SELECT COUNT(*)::int AS n FROM ${t}`)).n;
    res.json({
      users: await n('users'), kb_items: await n('kb_items'), organisations: await n('organisations'), messages: await n('messages'),
      // aussi générés (effectifs seulement, aucune donnée personnelle)
      consents: await n('consents'), health_checkins: await n('health_checkins'),
      safety_events: await n('safety_events'), survey_responses: await n('survey_responses'),
    });
  });

  return r;
};
