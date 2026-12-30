package com.example.chifaa.backoffice;

import java.util.Locale;

/**
 * B7 — Règle de petits effectifs (Java pur, testé en JUnit) :
 * aucun chiffre n'est affiché pour un groupe de moins de 5 personnes,
 * pour qu'on ne puisse pas reconnaître une utilisatrice à partir d'un indicateur.
 */
public final class DashboardRules {

    private DashboardRules() { }

    public static final int MIN_GROUP = 5;

    public static boolean isShown(int groupSize) {
        return groupSize >= MIN_GROUP;
    }

    /** Valeur affichée : le nombre, ou null s'il doit être masqué ("< 5"). */
    public static String count(int value, int groupSize) {
        return isShown(groupSize) ? String.valueOf(value) : null;
    }

    /** Moyenne sur 5 à une décimale ("4,2"), ou null si le groupe est trop petit. */
    public static String average(double avg, int groupSize, Locale locale) {
        return isShown(groupSize) ? String.format(locale, "%.1f", avg) : null;
    }
}
