'use strict';
/**
 * Compagnon conversationnel (M5).
 * La question est analysée CÔTÉ SERVEUR (lib/companion.js) : la détection de détresse
 * crée l'événement de sécurité dans la base même si l'application était modifiée.
 * L'application rédige ensuite la réponse dans la langue de la question (textes traduits)
 * et l'enregistre avec POST .../replies.
 */
const express = require('express');
const db = require('../db');
const v = require('../lib/validation');
const notify = require('../lib/notify');
const C = require('../lib/constants');
const companion = require('../lib/companion');
const { notFound, bad } = require('../lib/errors');
const { uuid } = require('./health');

const kbVersion = () => `KB-${v.todayUtc().replace(/-/g, '')}`;

/** Fiches visibles par les utilisatrices : approuvées et non expirées (M4). */
async function visibleKb() {
  return db.many(
    `SELECT content_id, title, topic, language, content_text FROM kb_items
      WHERE approval_status = 'Clinically approved' AND (expiry_date IS NULL OR expiry_date >= CURRENT_DATE)
      ORDER BY content_id`);
}

async function ownSession(client, sessionId, userPid) {
  const s = (await client.query('SELECT session_id, ended_at FROM chat_sessions WHERE session_id = $1 AND user_pid = $2',
    [uuid(sessionId), userPid])).rows[0];
  if (!s) throw notFound('session_not_found', 'Conversation introuvable');
  return s;
}

const MESSAGE_FIELDS = `m.message_id, m.session_id, m.sender_role AS role, m.message_text AS text,
  m.message_timestamp AS timestamp, m.content_id, k.title AS content_title, m.topic_tag,
  m.distress_flag AS distress, m.user_feedback AS feedback, m.detected_language AS language`;

module.exports = function chatRoutes() {
  const r = express.Router();

  r.post('/sessions', async (req, res) => {
    const s = await db.one(
      "INSERT INTO chat_sessions (user_pid, channel, started_at) VALUES ($1, 'App', now()) RETURNING session_id, started_at",
      [req.userPid]);
    res.status(201).json(s);
  });

  r.post('/sessions/:id/end', async (req, res) => {
    await ownSession(db.pool, req.params.id, req.userPid);
    await db.query('UPDATE chat_sessions SET ended_at = now() WHERE session_id = $1 AND ended_at IS NULL', [req.params.id]);
    res.status(204).end();
  });

  /** Historique : sessions non vides, avec la première question et la présence de détresse. */
  r.get('/sessions', async (req, res) => {
    const rows = await db.many(
      `SELECT s.session_id, s.started_at,
              (SELECT m.message_text FROM messages m WHERE m.session_id = s.session_id AND m.sender_role = 'User'
                ORDER BY m.message_timestamp LIMIT 1) AS preview,
              (SELECT COUNT(*) FROM messages m WHERE m.session_id = s.session_id)::int AS message_count,
              COALESCE((SELECT bool_or(m.distress_flag) FROM messages m WHERE m.session_id = s.session_id), FALSE) AS had_distress
         FROM chat_sessions s WHERE s.user_pid = $1 ORDER BY s.started_at DESC`, [req.userPid]);
    res.json(rows.filter((x) => x.message_count > 0));
  });

  r.get('/sessions/:id/messages', async (req, res) => {
    await ownSession(db.pool, req.params.id, req.userPid);
    res.json(await db.many(
      `SELECT ${MESSAGE_FIELDS} FROM messages m LEFT JOIN kb_items k ON k.content_id = m.content_id
        WHERE m.session_id = $1 ORDER BY m.message_timestamp, m.sender_role DESC`, [req.params.id]));
  });

  /**
   * POST /me/chat/sessions/{id}/messages { text }
   * Enregistre la question, l'analyse et crée l'événement de sécurité en cas de détresse.
   * Réponse : le message enregistré + l'analyse (type, fiche trouvée, extrait, langue de réponse).
   */
  r.post('/sessions/:id/messages', async (req, res) => {
    const text = v.text(req.body.text, 'text', { max: 2000 });
    const started = Date.now();
    const items = await visibleKb();
    const a = companion.analyze(text, items);
    const user = await db.one('SELECT preferred_language FROM users WHERE user_pid = $1', [req.userPid]);
    const distress = a.kind === 'DISTRESS';
    const out = await db.tx(async (client) => {
      await ownSession(client, req.params.id, req.userPid);
      const msg = (await client.query(
        `INSERT INTO messages (session_id, sender_role, message_timestamp, message_text, detected_language, topic_tag, distress_flag)
         VALUES ($1, 'User', now(), $2, $3, $4, $5)
         RETURNING message_id, message_timestamp AS timestamp`,
        [req.params.id, text, a.language, a.topic, distress])).rows[0];
      let eventId = null;
      if (distress) {
        eventId = (await client.query(
          `INSERT INTO safety_events (user_pid, session_id, trigger_type, severity, action_taken, event_status, flagged_at)
           VALUES ($1, $2, $3, $4, 'Resource shared', 'Open', now()) RETURNING event_id`,
          [req.userPid, req.params.id, a.severity === 'Critical' ? 'Self-harm mention' : 'Distress keyword', a.severity])).rows[0].event_id;
        // Le référent sécurité est prévenu tout de suite (gravité seulement, aucun texte)
        await notify.toRole('Safety reviewer', 'safety_new', eventId, a.severity, client);
      }
      return { msg, eventId };
    });
    res.status(201).json({
      message: { message_id: out.msg.message_id, role: 'User', text, timestamp: out.msg.timestamp,
        topic_tag: a.topic, distress, language: a.language },
      analysis: {
        kind: a.kind,
        severity: a.severity || null,
        language: a.language,
        reply_language: companion.replyLanguage(a.language, user && user.preferred_language),
        topic: a.topic,
        content_id: a.item ? a.item.content_id : null,
        content_title: a.item ? a.item.title : null,
        content_language: a.item ? a.item.language : null,
        excerpt: a.excerpt || null,
        safety_event_created: Boolean(out.eventId),
        analysis_ms: Date.now() - started,
      },
    });
  });

  /**
   * POST /me/chat/sessions/{id}/replies
   * { text, language, topic_tag, content_id?, distress, latency_ms } : réponse du compagnon.
   */
  r.post('/sessions/:id/replies', async (req, res) => {
    const b = req.body || {};
    const text = v.text(b.text, 'text', { max: 4000 });
    const language = v.oneOf(b.language, C.LANGUAGES, 'language');
    const latency = v.int(b.latency_ms, 'latency_ms', { min: 0, max: 600000, optional: true });
    const topic = v.text(b.topic_tag, 'topic_tag', { max: 50, optional: true });
    const contentId = b.content_id ? String(b.content_id) : null;
    if (contentId && !/^KB-\d{4}$/.test(contentId)) throw bad('invalid_value', 'content_id invalide');
    const row = await db.tx(async (client) => {
      await ownSession(client, req.params.id, req.userPid);
      return (await client.query(
        `INSERT INTO messages (session_id, content_id, sender_role, message_timestamp, message_text, detected_language,
                               topic_tag, distress_flag, response_latency_ms, kb_version)
         VALUES ($1, $2, 'AI', now(), $3, $4, $5, $6, $7, $8)
         RETURNING message_id, message_timestamp AS timestamp`,
        [req.params.id, contentId, text, language, topic, b.distress === true, latency, kbVersion()])).rows[0];
    });
    res.status(201).json(row);
  });

  /** PUT /me/chat/messages/{id}/feedback { rating: 1–5 } : seulement les réponses du compagnon, ses sessions. */
  r.put('/messages/:id/feedback', async (req, res) => {
    const rating = v.int(req.body.rating, 'rating', { min: 1, max: 5 });
    const out = await db.query(
      `UPDATE messages m SET user_feedback = $3 FROM chat_sessions s
        WHERE m.message_id = $1 AND m.sender_role = 'AI' AND s.session_id = m.session_id AND s.user_pid = $2`,
      [uuid(req.params.id), req.userPid, rating]);
    if (!out.rowCount) throw notFound('message_not_found');
    res.status(204).end();
  });

  return r;
};

module.exports.visibleKb = visibleKb;
