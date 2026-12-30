package com.example.chifaa.models;

/** Une ligne du journal d'accès : qui, quoi, quand, pourquoi. */
public class AccessLogEntry {
    public String logId;
    public String staffId;
    public String table;
    public String recordRef;
    public String action;
    public String purpose;
    public String accessedAt;
}
