package com.example.chifaa.database;

import android.content.Context;
import android.database.Cursor;

import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Jeu éducatif (M8) : tentatives et scores via l'API (table game_attempts du serveur).
 * Une tentative = quiz avant (pre_score) + quiz après (quiz_score).
 * La liste des modules actifs vient de la copie hors ligne (game_modules, synchronisée).
 */
public class GameDao {

    /** Statistiques d'un module pour l'utilisatrice connectée. */
    public static class Progress {
        public int attempts;          // tentatives terminées
        public Integer bestScore;     // meilleur score après le module (null si jamais terminé)
        public Integer lastPreScore;  // dernière tentative terminée : score avant...
        public Integer lastPostScore; // ... et score après
    }

    private final DatabaseHelper helper;
    private final ApiClient api;

    public GameDao(Context context) {
        helper = DatabaseHelper.getInstance(context);
        api = ApiClient.get(context);
    }

    /** Vrai si le module est actif (copie locale ; l'équipe contenu peut le désactiver). */
    public boolean isActive(String moduleId) {
        Cursor c = helper.getReadableDatabase().rawQuery("SELECT active FROM "
                + DbSchema.T_GAME_MODULES + " WHERE module_id = ?", new String[]{moduleId});
        boolean active = !c.moveToFirst() || c.getInt(0) == 1;
        c.close();
        return active;
    }

    /** Nouvelle tentative : renvoie son identifiant (refusée si le module est désactivé). */
    public String startAttempt(String moduleId) {
        return Json.str(api.postObject("/me/game/attempts", Json.obj("module_id", moduleId), ApiClient.Auth.USER), "attempt_id");
    }

    public void savePreScore(String attemptId, int score) {
        api.put("/me/game/attempts/" + ApiClient.q(attemptId) + "/pre-score", Json.obj("score", score), ApiClient.Auth.USER);
    }

    public void complete(String attemptId, int quizScore) {
        api.put("/me/game/attempts/" + ApiClient.q(attemptId) + "/complete", Json.obj("score", quizScore), ApiClient.Auth.USER);
    }

    /** Progression de chaque module actif (module_id -> progression). */
    public Map<String, Progress> getAllProgress() {
        Map<String, Progress> map = new LinkedHashMap<>();
        for (JSONObject o : Json.objects(api.getArray("/me/game/progress", ApiClient.Auth.USER))) {
            Progress p = new Progress();
            p.attempts = Json.integer(o, "attempts", 0);
            p.bestScore = Json.integer(o, "best_score");
            p.lastPreScore = Json.integer(o, "last_pre_score");
            p.lastPostScore = Json.integer(o, "last_post_score");
            map.put(Json.str(o, "module_id"), p);
        }
        return map;
    }

    public Progress getProgress(String moduleId) {
        Progress p = getAllProgress().get(moduleId);
        return p == null ? new Progress() : p;
    }
}
