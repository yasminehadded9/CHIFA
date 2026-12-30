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

    /** Étiquette de la carte statistique (ex. « 2 critiques en cours »). value null = masqué. */
    public static class Chip {
        public String key;
        public Double value;
    }

    /**
     * Carte statistique de l'accueil : un chiffre propre au travail du rôle et sa courbe
     * sur les 7 derniers jours (le dernier point = aujourd'hui).
     */
    public static class Chart {
        public String key;          // safety_week, kb_validated_week, kb_published, requests_closed_week, staff_logins
        public int value;
        public final List<Integer> series = new ArrayList<>();
        public Integer delta;       // écart avec la semaine précédente, ou nouveautés de la semaine
        public Double avgDays;      // délai moyen de traitement des demandes
        public Integer staffActive; // membres actifs (administrateur)
        public final List<Chip> chips = new ArrayList<>();
    }

    /** La chose la plus importante à faire, affichée sous la carte. */
    public static class Todo {
        public String kind;
        public int count;
        public String refId;   // l'élément à ouvrir directement (alerte, fiche, service, demande)
    }

    public String role;
    public Chart chart;
    public Todo todo;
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
