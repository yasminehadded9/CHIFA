package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.Checkin;
import com.example.chifaa.models.HealthProfile;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.network.Json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Espace santé (M3) via l'API.
 * Le SERVEUR refuse toute lecture ou écriture sans consentement « Health data » actif
 * (403 health_consent_required) : la règle ne dépend pas de l'application.
 */
public class HealthDao {

    public static final String CONSENT_REQUIRED = "health_consent_required";

    private final ApiClient api;

    public HealthDao(Context context) {
        api = ApiClient.get(context);
    }

    /** Version du consentement santé actif, ou null s'il n'est pas donné. */
    public String getHealthConsentVersion() {
        try {
            return Json.str(api.getObject("/me/health", ApiClient.Auth.USER), "consent_version");
        } catch (ApiException e) {
            if (e.is(CONSENT_REQUIRED)) return null;
            throw e;
        }
    }

    public boolean hasHealthConsent() {
        return getHealthConsentVersion() != null;
    }

    /** Parcours déclaré, ou null s'il n'a jamais été rempli. */
    public HealthProfile getProfile() {
        Object r = api.call("GET", "/me/health/profile", null, ApiClient.Auth.USER);
        if (!(r instanceof JSONObject)) return null;
        JSONObject o = (JSONObject) r;
        HealthProfile p = new HealthProfile();
        p.cancerType = Json.str(o, "cancer_type");
        p.carePhase = Json.str(o, "care_phase");
        p.diagnosisPeriodBand = Json.str(o, "diagnosis_period_band");
        p.diagnosisYear = Json.integer(o, "diagnosis_year");
        p.facilityType = Json.str(o, "facility_type");
        p.fertilityInterest = Json.bool(o, "fertility_info_interest");
        p.treatments = Json.strings(o.optJSONArray("treatments"));
        p.updatedAt = Json.str(o, "updated_at");
        return p;
    }

    public void saveProfile(HealthProfile p) {
        api.put("/me/health/profile", Json.obj(
                "cancer_type", p.cancerType, "care_phase", p.carePhase,
                "diagnosis_period_band", p.diagnosisPeriodBand, "diagnosis_year", p.diagnosisYear,
                "facility_type", p.facilityType, "fertility_info_interest", p.fertilityInterest,
                "treatments", Json.array(p.treatments)), ApiClient.Auth.USER);
    }

    public boolean checkinExists(String date) {
        return getCheckinOn(date) != null;
    }

    /**
     * @param intensities effet -> 0 (aucun) à 3 (fort) ; 0 n'est pas enregistré
     * @param mood humeur 1 à 5
     * @throws ApiException checkin_exists (409) si un bilan existe déjà ce jour-là
     */
    public void addCheckin(String date, Map<String, Integer> intensities, int mood) {
        JSONObject map = new JSONObject();
        try {
            for (Map.Entry<String, Integer> e : intensities.entrySet()) map.put(e.getKey(), e.getValue());
        } catch (org.json.JSONException ex) {
            throw new IllegalArgumentException(ex);
        }
        api.post("/me/health/checkins", Json.obj("date", date, "mood", mood, "intensities", map), ApiClient.Auth.USER);
    }

    /** Tous les bilans, du plus récent au plus ancien. */
    public List<Checkin> getCheckins() {
        return parse(api.getArray("/me/health/checkins", ApiClient.Auth.USER));
    }

    public Checkin getCheckinOn(String date) {
        List<Checkin> list = parse(api.getArray("/me/health/checkins?date=" + ApiClient.q(date), ApiClient.Auth.USER));
        return list.isEmpty() ? null : list.get(0);
    }

    public List<Checkin> getCheckinsSince(String fromDate) {
        return parse(api.getArray("/me/health/checkins?since=" + ApiClient.q(fromDate), ApiClient.Auth.USER));
    }

    public void deleteCheckin(String checkinId) {
        api.delete("/me/health/checkins/" + ApiClient.q(checkinId), ApiClient.Auth.USER);
    }

    static List<Checkin> parse(JSONArray a) {
        List<Checkin> list = new ArrayList<>();
        for (JSONObject o : Json.objects(a)) {
            Checkin c = new Checkin();
            c.checkinId = Json.str(o, "checkin_id");
            c.date = Json.str(o, "date");
            c.mood = Json.integer(o, "mood");
            for (JSONObject e : Json.objects(o.optJSONArray("side_effects"))) {
                String effect = Json.str(e, "side_effect");
                c.sideEffects.add(effect);
                Integer intensity = Json.integer(e, "intensity");
                if (intensity != null) c.intensities.put(effect, intensity);
            }
            list.add(c);
        }
        return list;
    }
}
