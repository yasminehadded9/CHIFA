package com.example.chifaa.backoffice;

import java.time.Duration;
import java.time.Instant;

/**
 * B3 — Règles de la file de sécurité (Java pur, testé en JUnit).
 *
 *  Cycle d'un événement :
 *      Open ──(attribution à un référent)──► In progress ──(action menée)──► Resolved ──► Closed
 *                                                 ▲                              │
 *                                                 └──────────(réouverture)───────┘
 *  - "Resolved" exige une action menée ; si l'action est "Referral" (orientation),
 *    il faut aussi le service visé et la suite de l'orientation.
 *  - resolved_at est posé au passage à "Resolved" ; le délai de résolution est CALCULÉ
 *    (resolved_at - flagged_at), jamais stocké (cahier des charges).
 *  - "Closed" est définitif.
 */
public final class SafetyRules {

    private SafetyRules() { }

    public static final String OPEN = "Open";
    public static final String IN_PROGRESS = "In progress";
    public static final String RESOLVED = "Resolved";
    public static final String CLOSED = "Closed";

    public static final String REFERRAL = "Referral";
    public static final String OUTCOME_NA = "N/A";

    /** Rang de gravité pour le tri : Critical (0) en premier, Low (3) en dernier. */
    public static int severityRank(String severity) {
        if ("Critical".equals(severity)) return 0;
        if ("High".equals(severity)) return 1;
        if ("Medium".equals(severity)) return 2;
        return 3;
    }

    /** Expression SQL équivalente, pour trier directement dans la requête. */
    public static final String SQL_SEVERITY_RANK = "CASE severity WHEN 'Critical' THEN 0 WHEN 'High' THEN 1 "
            + "WHEN 'Medium' THEN 2 ELSE 3 END";

    /** Les événements encore à traiter passent avant les autres. */
    public static final String SQL_STATUS_RANK = "CASE event_status WHEN 'Open' THEN 0 WHEN 'In progress' THEN 1 "
            + "WHEN 'Resolved' THEN 2 ELSE 3 END";

    public static boolean isActive(String status) {
        return OPEN.equals(status) || IN_PROGRESS.equals(status);
    }

    /** Transitions autorisées entre statuts. */
    public static boolean canTransition(String from, String to) {
        if (OPEN.equals(from)) return IN_PROGRESS.equals(to);
        if (IN_PROGRESS.equals(from)) return RESOLVED.equals(to);
        if (RESOLVED.equals(from)) return CLOSED.equals(to) || IN_PROGRESS.equals(to);
        return false;   // Closed : définitif
    }

    public enum ResolveResult { OK, NO_REVIEWER, NO_ACTION, NO_ORG, NO_OUTCOME }

    /**
     * Contrôle avant de passer un événement à "Resolved".
     * @param reviewerId référent attribué (obligatoire)
     * @param action     action menée (code ACTIONS_TAKEN)
     * @param orgId      service vers lequel l'utilisatrice a été orientée (si Referral)
     * @param outcome    suite de l'orientation (si Referral : différente de N/A)
     */
    public static ResolveResult validateResolution(String reviewerId, String action, String orgId, String outcome) {
        if (reviewerId == null) return ResolveResult.NO_REVIEWER;
        if (action == null) return ResolveResult.NO_ACTION;
        if (REFERRAL.equals(action)) {
            if (orgId == null) return ResolveResult.NO_ORG;
            if (outcome == null || OUTCOME_NA.equals(outcome)) return ResolveResult.NO_OUTCOME;
        }
        return ResolveResult.OK;
    }

    /** Suite de l'orientation à enregistrer : N/A quand il n'y a pas eu d'orientation. */
    public static String outcomeToStore(String action, String outcome) {
        return REFERRAL.equals(action) ? outcome : OUTCOME_NA;
    }

    /** Délai en minutes entre deux horodatages ISO UTC ("2026-11-26T10:00:00Z"), ou -1 si illisible. */
    public static long minutesBetween(String startIso, String endIso) {
        try {
            long m = Duration.between(Instant.parse(startIso), Instant.parse(endIso)).toMinutes();
            return m < 0 ? -1 : m;
        } catch (Exception e) {
            return -1;
        }
    }

    /** {jours, heures, minutes} d'une durée en minutes (pour l'affichage "2 j 3 h", "45 min"). */
    public static long[] split(long minutes) {
        return new long[]{minutes / 1440, (minutes % 1440) / 60, minutes % 60};
    }
}
