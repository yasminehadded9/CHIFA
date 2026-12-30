package com.example.chifaa.models;

/** Une demande de l'utilisatrice (table data_requests), traitée dans le back-office. */
public class DataRequest {

    public static final String ACCESS = "Access request";
    public static final String DELETION = "Deletion request";
    public static final String RECTIFICATION = "Rectification";
    public static final String CONSENT_WITHDRAWAL = "Consent withdrawal";

    public String requestId;   // REQ-001
    public String recordType;  // Access request, Deletion request, Consent withdrawal...
    public String receivedAt;  // YYYY-MM-DD
    public String closedAt;    // YYYY-MM-DD ou null (en cours)
    public String outcome;
    public String userPid;     // null si le compte a été supprimé (la demande reste comme preuve)
    public String handledBy;   // code du membre de l'équipe qui traite
    public boolean inpdpNotified;

    public boolean isOpen() { return closedAt == null; }
}
