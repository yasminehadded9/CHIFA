package com.example.chifaa.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Un bilan daté (health_checkins) et ses effets secondaires (checkin_side_effects).
 * v5 : humeur du jour (1 à 5) et intensité de chaque effet (1 léger, 2 modéré, 3 fort).
 */
public class Checkin {

    public String checkinId;
    public String date;                              // "YYYY-MM-DD"
    public List<String> sideEffects = new ArrayList<>(); // codes AppConstants.SIDE_EFFECTS ; vide = aucun effet
    /** Intensité par effet ; absente (null) pour les bilans enregistrés avant la v5. */
    public Map<String, Integer> intensities = new LinkedHashMap<>();
    /** Humeur 1–5, ou null (bilans d'avant la v5). */
    public Integer mood;

    /** Intensité d'un effet (0 s'il est absent ; 2 = « modéré » par défaut pour les anciens bilans). */
    public int intensityOf(String effect) {
        if (!sideEffects.contains(effect)) return 0;
        Integer i = intensities.get(effect);
        return i == null ? 2 : i;
    }

    /** Charge totale du jour : somme des intensités (sert au graphique). */
    public int totalIntensity() {
        int sum = 0;
        for (String e : sideEffects) sum += intensityOf(e);
        return sum;
    }
}
