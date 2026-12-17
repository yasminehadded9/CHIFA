package com.example.chifaa.models;

/** Une fiche de la bibliothèque (table kb_items). */
public class KbItem {

    public String contentId;
    public String title;
    public String topic;
    public String language;
    public String contentText;
    public String sourceType;
    public String sourceReference;
    public String evidenceLevel;
    public String reviewDate;
    public String expiryDate;
    public String contentVersion;
    public boolean fictional;

    // Champs utilisés par le back-office (B2)
    public String approvalStatus;      // Draft, Clinically approved, Retired
    public String clinicalReviewer;    // code du relecteur (CR-01…)
    public String localApplicability;
    public String supersededBy;        // fiche qui remplace celle-ci
}
