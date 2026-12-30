package com.example.chifaa.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Accueil du back-office adapté au rôle (GET /admin/home).
 * Aucune donnée personnelle : des compteurs, des gravités, des titres de fiches.
 */
public class StaffHome {

    /** Un chiffre clé. tone : alert | warn | ok | info (couleur de la carte). */
    public static class Stat {
        public String key;
        public Double value;        // null : pas de donnée, ou groupe de moins de 5 (masqué)
        public String tone;
        public boolean masked;      // indicateur B7 masqué (moins de 5 personnes)
    }

    /** Rappel calculé par le serveur (services à revérifier, fiches qui expirent…). */
    public static class Reminder {
        public String kind;
        public int count;
    }

    /** Alerte ouverte (référent sécurité) : gravité, type, date — jamais le texte du message. */
    public static class Alert {
        public String eventId, severity, triggerType, status, flaggedAt, reviewerId;
    }

    /** Notification : kb_draft, kb_approved, kb_retired, safety_new, safety_assigned, request_new. */
    public static class Notification {
        public String id, kind, refId, detail, createdAt;
        public boolean read;
    }

    public String role;
    public final List<Stat> stats = new ArrayList<>();
    public final Map<String, Integer> badges = new LinkedHashMap<>();
    public final List<Reminder> reminders = new ArrayList<>();
    public final List<Alert> latest = new ArrayList<>();
    public List<Stat> kpis;            // null : rôle sans le droit « seeStats »
    public final List<Notification> notifications = new ArrayList<>();
    public int unread;

    public int badge(String tile) {
        Integer n = badges.get(tile);
        return n == null ? 0 : n;
    }
}
