package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.network.Json;

import java.util.List;

/**
 * Enquête de satisfaction (M9) via l'API.
 * Le SERVEUR refuse l'enquête sans consentement « Survey » actif (403 survey_consent_required)
 * et rattache la réponse à ce consentement (consent_id).
 */
public class SurveyDao {

    public static final String CURRENT_WAVE = "W1";
    public static final String CONSENT_REQUIRED = "survey_consent_required";

    private final ApiClient api;

    public SurveyDao(Context context) {
        api = ApiClient.get(context);
    }

    /** Vrai si le consentement « Survey » est actif. */
    public boolean hasSurveyConsent() {
        try {
            api.getObject("/me/survey", ApiClient.Auth.USER);
            return true;
        } catch (ApiException e) {
            if (e.is(CONSENT_REQUIRED)) return false;
            throw e;
        }
    }

    /** Date de réponse à la vague en cours, ou null (pas encore répondu). */
    public String getAnswerDate() {
        return Json.str(api.getObject("/me/survey", ApiClient.Auth.USER), "answered_on");
    }

    public void save(String diagnosisBand, int satisfaction, List<String> unmetNeeds,
                     List<String> supportSources, String comment) {
        api.post("/me/survey", Json.obj(
                "time_since_diagnosis_band", diagnosisBand, "satisfaction", satisfaction,
                "unmet_needs", Json.array(unmetNeeds), "support_sources", Json.array(supportSources),
                "comment", comment == null || comment.trim().isEmpty() ? null : comment.trim()), ApiClient.Auth.USER);
    }
}
