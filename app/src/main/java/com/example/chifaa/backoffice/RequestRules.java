package com.example.chifaa.backoffice;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * B5 — Règles des demandes des utilisatrices (Java pur, testé en JUnit).
 *  - Une demande est "à traiter" tant que closed_at est vide.
 *  - La clôture exige une suite donnée (5 à 500 caractères) ; closed_at ≥ received_at.
 *  - Une demande de suppression ne se "clôt" pas à la main : on EXÉCUTE la suppression,
 *    qui la clôt dans la même transaction.
 *  - "INPDP notifiée" n'a de sens que pour un incident ou une fuite de données.
 */
public final class RequestRules {

    private RequestRules() { }

    public static final String ACCESS = "Access request";
    public static final String RECTIFICATION = "Rectification";
    public static final String DELETION = "Deletion request";
    public static final String CONSENT_WITHDRAWAL = "Consent withdrawal";
    public static final String INCIDENT = "Incident / breach";

    public static final int OUTCOME_MIN = 5, OUTCOME_MAX = 500;
    public static final int DETAIL_MIN = 10, DETAIL_MAX = 300;

    /** Préfixe du détail saisi par l'utilisatrice dans la colonne outcome (rectification). */
    public static final String DETAIL_PREFIX = "Demande : ";
    public static final String ANSWER_SEPARATOR = "\n→ ";

    /** Délai de traitement en jours : jusqu'à la clôture, ou jusqu'à aujourd'hui si en cours. */
    public static long delayDays(String receivedIso, String closedIso, LocalDate today) {
        try {
            LocalDate start = LocalDate.parse(receivedIso);
            LocalDate end = closedIso == null ? today : LocalDate.parse(closedIso);
            long d = ChronoUnit.DAYS.between(start, end);
            return d < 0 ? 0 : d;
        } catch (Exception e) {
            return -1;
        }
    }

    /** Vrai si la clôture manuelle est permise (la suppression passe par son exécution). */
    public static boolean canCloseManually(String type, boolean open) {
        return open && !DELETION.equals(type);
    }

    /** Vrai si la suppression peut être exécutée (compte encore lié à la demande). */
    public static boolean canExecuteDeletion(String type, boolean open, String userPid) {
        return open && DELETION.equals(type) && userPid != null;
    }

    public static boolean concernsInpdp(String type) {
        return INCIDENT.equals(type);
    }

    /** Suite enregistrée : on garde le détail d'origine de la demande, puis la réponse. */
    public static String mergeOutcome(String existing, String answer) {
        if (existing != null && existing.startsWith(DETAIL_PREFIX)) {
            return existing + ANSWER_SEPARATOR + answer;
        }
        return answer;
    }
}
