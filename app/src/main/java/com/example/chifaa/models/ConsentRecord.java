package com.example.chifaa.models;

/** Un enregistrement de la table consents. */
public class ConsentRecord {

    public String consentId;      // CS-00001
    public String purpose;        // Service use, Health data, Survey...
    public String version;        // v1.0
    public String status;         // Given, Withdrawn, Expired
    public String givenAt;        // ISO 8601 UTC
    public String withdrawnAt;    // ISO 8601 UTC ou null
    public String captureMethod;  // In-app...

    public boolean isGiven() { return "Given".equals(status); }
}
