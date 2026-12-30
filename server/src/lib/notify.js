'use strict';
/**
 * Notifications de l'équipe : chaque événement prévient le rôle (ou le membre) qui doit agir.
 *   kb_draft        nouvelle fiche ou nouvelle version à relire   -> Relecteur clinique
 *   kb_approved     fiche validée                                  -> Équipe contenu
 *   kb_retired      fiche retirée                                  -> Équipe contenu
 *   safety_new      nouvelle alerte de détresse                    -> Référent sécurité
 *   safety_assigned alerte attribuée par un collègue               -> le référent désigné
 *   request_new     demande de suppression ou de correction        -> Responsable des données
 * Aucune donnée personnelle : detail = titre de fiche, gravité ou type de demande.
 */
const db = require('../db');

async function toRole(role, kind, refId, detail, client = db.pool) {
  await client.query(
    'INSERT INTO staff_notifications (target_role, kind, ref_id, detail) VALUES ($1, $2, $3, $4)',
    [role, kind, refId === undefined || refId === null ? null : String(refId), detail ? String(detail).slice(0, 200) : null]);
}

async function toStaff(staffId, kind, refId, detail, client = db.pool) {
  await client.query(
    'INSERT INTO staff_notifications (target_staff, kind, ref_id, detail) VALUES ($1, $2, $3, $4)',
    [staffId, kind, refId === undefined || refId === null ? null : String(refId), detail ? String(detail).slice(0, 200) : null]);
}

/**
 * Les 30 dernières notifications d'un membre (son rôle ou lui-même) des 30 derniers jours,
 * avec l'état « lue » (un nouveau membre voit aussi les événements récents de son rôle).
 */
async function list(staff, limit = 30) {
  return db.many(
    `SELECT n.notification_id AS id, n.kind, n.ref_id, n.detail, n.created_at, (r.staff_id IS NOT NULL) AS read
       FROM staff_notifications n
       LEFT JOIN staff_notification_reads r ON r.notification_id = n.notification_id AND r.staff_id = $1
      WHERE (n.target_role = $2::varchar OR n.target_staff = $1::varchar)
        AND n.created_at >= now() - interval '30 days'
      ORDER BY n.created_at DESC LIMIT $3`, [staff.id, staff.role, limit]);
}

/** Marque comme lues les notifications données (ou toutes) ; seulement celles du membre. */
async function markRead(staff, ids) {
  const filter = Array.isArray(ids) && ids.length ? 'AND n.notification_id = ANY($3::uuid[])' : '';
  const params = [staff.id, staff.role];
  if (filter) params.push(ids);
  await db.query(
    `INSERT INTO staff_notification_reads (notification_id, staff_id)
     SELECT n.notification_id, $1::varchar FROM staff_notifications n
      WHERE (n.target_role = $2::varchar OR n.target_staff = $1::varchar) ${filter}
     ON CONFLICT DO NOTHING`, params);
}

module.exports = { toRole, toStaff, list, markRead };
