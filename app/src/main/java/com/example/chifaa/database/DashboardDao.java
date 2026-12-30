package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Tableau de bord agrégé (B7) via l'API. Aucune donnée individuelle ; le SERVEUR masque
 * toute valeur d'un groupe de moins de 5 personnes (value = null, taille du groupe absente).
 */
public class DashboardDao {

    /** Un indicateur. groupSize = 0 quand le serveur l'a masqué (groupe < 5). */
    public static class Stat {
        public final String key;
        public final double value;
        public final int groupSize;

        public Stat(String key, double value, int groupSize) {
            this.key = key;
            this.value = value;
            this.groupSize = groupSize;
        }
    }

    public static class Dashboard {
        public Stat registered, active, companionRating, surveySatisfaction;
        public final List<Stat> topTopics = new ArrayList<>();
        public final List<Stat> safetyByStatus = new ArrayList<>();
    }

    private final ApiClient api;

    public DashboardDao(Context context) {
        api = ApiClient.get(context);
    }

    /** Tous les indicateurs en un appel (consultation journalisée par le serveur). */
    public Dashboard load() {
        JSONObject r = api.getObject("/admin/dashboard", ApiClient.Auth.STAFF);
        Dashboard d = new Dashboard();
        d.registered = stat(r.optJSONObject("registered_users"));
        d.active = stat(r.optJSONObject("active_users_30d"));
        d.companionRating = stat(r.optJSONObject("companion_rating"));
        d.surveySatisfaction = stat(r.optJSONObject("survey_satisfaction"));
        for (JSONObject o : Json.objects(r.optJSONArray("top_topics"))) d.topTopics.add(stat(o));
        for (JSONObject o : Json.objects(r.optJSONArray("safety_by_status"))) d.safetyByStatus.add(stat(o));
        return d;
    }

    static Stat stat(JSONObject o) {
        Double v = Json.number(o, "value");
        Integer g = Json.integer(o, "group_size");
        return new Stat(Json.str(o, "key"), v == null ? 0 : v, g == null ? 0 : g);
    }
}
