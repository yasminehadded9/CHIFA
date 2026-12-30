package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.ConsentRecord;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rôles complémentaires de la section 2, via l'API (droits vérifiés par le serveur) :
 *  - relecteur clinique : ÉVALUATION des réponses du compagnon (sans identité) ;
 *  - équipe contenu : MODULES DU JEU (activation, scores agrégés, masqués sous 5 joueuses) ;
 *  - responsable des données : REGISTRE DES CONSENTEMENTS et IDENTITÉS (motif obligatoire,
 *    consultation journalisée par le serveur AVANT le déchiffrement).
 */
public class BackofficeDataDao {

    public static class Answer {
        public String messageId, question, answer, language, topic, contentId, at;
        public Integer userFeedback;
        public String verdict, comment, reviewer;
    }

    public static class Answers {
        public final List<Answer> list = new ArrayList<>();
        public final Map<String, Integer> verdictCounts = new LinkedHashMap<>();
    }

    public static class ModuleStats {
        public String moduleId, title, topic;
        public boolean active;
        public boolean statsShown;      // false : moins de 5 joueuses
        public int players, completed;
        public Double avgPre, avgPost;
    }

    public static class Identity {
        public String userPid, phone, displayName;
        public List<ConsentRecord> consents = new ArrayList<>();
    }

    private final Context context;
    private final ApiClient api;

    public BackofficeDataDao(Context context) {
        this.context = context.getApplicationContext();
        api = ApiClient.get(context);
    }

    // ====================================================== Évaluation des réponses

    public Answers answers(boolean reviewed) {
        JSONObject r = api.getObject("/admin/answers?reviewed=" + reviewed, ApiClient.Auth.STAFF);
        Answers out = new Answers();
        for (JSONObject o : Json.objects(r.optJSONArray("answers"))) {
            Answer a = new Answer();
            a.messageId = Json.str(o, "message_id");
            a.question = Json.str(o, "question");
            a.answer = Json.str(o, "answer");
            a.language = Json.str(o, "language");
            a.topic = Json.str(o, "topic");
            a.contentId = Json.str(o, "content_id");
            a.at = Json.str(o, "at");
            a.userFeedback = Json.integer(o, "user_feedback");
            a.verdict = Json.str(o, "verdict");
            a.comment = Json.str(o, "comment");
            a.reviewer = Json.str(o, "reviewer");
            out.list.add(a);
        }
        JSONObject counts = r.optJSONObject("verdict_counts");
        for (String v : DbSchema.ANSWER_VERDICTS) out.verdictCounts.put(v, Json.integer(counts, v, 0));
        return out;
    }

    public void review(String messageId, String verdict, String comment) {
        api.put("/admin/answers/" + ApiClient.q(messageId) + "/review",
                Json.obj("verdict", verdict, "comment", comment == null || comment.trim().isEmpty() ? null : comment.trim()),
                ApiClient.Auth.STAFF);
    }

    // ============================================================ Modules du jeu

    public List<ModuleStats> modules() {
        List<ModuleStats> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray("/admin/game/modules", ApiClient.Auth.STAFF))) {
            ModuleStats s = new ModuleStats();
            s.moduleId = Json.str(o, "module_id");
            s.title = Json.str(o, "title");
            s.topic = Json.str(o, "topic");
            s.active = Json.bool(o, "active", true);
            s.statsShown = Json.bool(o, "stats_shown", false);
            s.players = Json.integer(o, "players", 0);
            s.completed = Json.integer(o, "completed", 0);
            s.avgPre = Json.number(o, "avg_pre");
            s.avgPost = Json.number(o, "avg_post");
            list.add(s);
        }
        return list;
    }

    public void setModuleActive(String moduleId, boolean active) {
        api.patch("/admin/game/modules/" + ApiClient.q(moduleId), Json.obj("active", active), ApiClient.Auth.STAFF);
        try {
            com.example.chifaa.network.CatalogSync.sync(context);   // la copie locale suit
        } catch (RuntimeException ignored) {
            // mise à jour à la prochaine synchronisation
        }
    }

    // ======================================================= Registre des consentements

    /** Effectifs par finalité et par statut : {finalité -> {statut -> nombre}}. */
    public Map<String, Map<String, Integer>> consentRegister() {
        JSONObject r = api.getObject("/admin/consents/register", ApiClient.Auth.STAFF);
        Map<String, Map<String, Integer>> m = new LinkedHashMap<>();
        Iterator<String> purposes = r.keys();
        while (purposes.hasNext()) {
            String p = purposes.next();
            JSONObject row = r.optJSONObject(p);
            Map<String, Integer> counts = new LinkedHashMap<>();
            Iterator<String> statuses = row.keys();
            while (statuses.hasNext()) {
                String st = statuses.next();
                counts.put(st, row.optInt(st, 0));
            }
            m.put(p, counts);
        }
        return m;
    }

    // ================================================================= Identités

    /**
     * @param prefix  au moins 8 caractères du pseudonyme
     * @param purpose Support, Safety follow-up ou Audit (obligatoire)
     * @throws com.example.chifaa.network.ApiException pseudonym_not_unique (404), pseudonym_too_short (400)
     */
    public Identity lookup(String prefix, String purpose) {
        JSONObject r = api.postObject("/admin/identities/lookup",
                Json.obj("pseudonym_prefix", prefix, "purpose", purpose), ApiClient.Auth.STAFF);
        Identity id = new Identity();
        id.userPid = Json.str(r, "user_pid");
        id.phone = Json.str(r, "phone");
        id.displayName = Json.str(r, "display_name");
        id.consents = MyDataDao.consents(r.optJSONArray("consents"));
        return id;
    }

    // ==================================================== Jeu de données fictif

    /** Volumes : users, kb_items, organisations, messages. */
    public Map<String, Integer> datasetCounts() {
        JSONObject r = api.getObject("/admin/dataset", ApiClient.Auth.STAFF);
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String k : new String[]{"users", "kb_items", "organisations", "messages",
                "consents", "health_checkins", "safety_events", "survey_responses"}) m.put(k, Json.integer(r, k, 0));
        return m;
    }
}
