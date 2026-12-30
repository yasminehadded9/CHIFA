package com.example.chifaa.models;

/** Un événement de sécurité (table safety_events), vu par le back-office. */
public class SafetyEvent {
    public String eventId;
    public String userPid;          // pseudonyme (UUID) ; null si le compte a été supprimé
    public String sessionId;
    public String reviewerId;       // référent attribué
    public String orgId;            // service d'orientation
    public String orgName;
    public String triggerType;
    public String severity;
    public String actionTaken;
    public String status;
    public String flaggedAt;        // ISO UTC
    public String resolvedAt;       // ISO UTC
    public String referralOutcome;
    /** Seul message déclencheur montré au référent (null si la conversation a été supprimée). */
    public String triggerText;
    public String triggerLanguage;

    /** Identifiant court affiché ("SE-3F9A2C"). */
    public String shortId() {
        return "SE-" + eventId.substring(0, Math.min(6, eventId.length())).toUpperCase(java.util.Locale.US);
    }
}
