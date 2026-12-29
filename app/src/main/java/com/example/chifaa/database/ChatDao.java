package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.ChatMessage;
import com.example.chifaa.models.ChatSessionSummary;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.ApiException;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Compagnon conversationnel (M5) via l'API.
 * La question est ANALYSÉE PAR LE SERVEUR : en cas de détresse, c'est lui qui crée
 * l'événement de sécurité dans la base. L'appli rédige la réponse dans la bonne langue.
 */
public class ChatDao {

    /** Résultat de l'analyse d'une question par le serveur. */
    public static class Analysis {
        public String kind;            // DISTRESS, DOSAGE, DIAGNOSIS, ANSWER, NO_MATCH
        public String severity;        // High / Critical (détresse)
        public String language;        // langue détectée
        public String replyLanguage;   // langue de la réponse
        public String topic;
        public String contentId;       // fiche trouvée (ANSWER)
        public String contentTitle;
        public String contentLanguage;
        public String excerpt;
        public boolean safetyEventCreated;

        public boolean isDistress() { return "DISTRESS".equals(kind); }
    }

    public static class AskResult {
        public ChatMessage question;
        public Analysis analysis;
    }

    private final ApiClient api;

    public ChatDao(Context context) {
        api = ApiClient.get(context);
    }

    public String createSession() {
        return Json.str(api.postObject("/me/chat/sessions", null, ApiClient.Auth.USER), "session_id");
    }

    public void endSession(String sessionId) {
        api.post("/me/chat/sessions/" + ApiClient.q(sessionId) + "/end", null, ApiClient.Auth.USER);
    }

    /** Vrai si la conversation existe et appartient à l'utilisatrice connectée (vérifié par le serveur). */
    public boolean belongsTo(String sessionId) {
        try {
            getMessages(sessionId);
            return true;
        } catch (ApiException e) {
            if (e.status == 404) return false;
            throw e;
        }
    }

    public List<ChatSessionSummary> getSessions() {
        List<ChatSessionSummary> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray("/me/chat/sessions", ApiClient.Auth.USER))) {
            ChatSessionSummary s = new ChatSessionSummary();
            s.sessionId = Json.str(o, "session_id");
            s.startedAt = Json.str(o, "started_at");
            s.preview = Json.str(o, "preview");
            s.messageCount = Json.integer(o, "message_count", 0);
            s.hadDistress = Json.bool(o, "had_distress", false);
            list.add(s);
        }
        return list;
    }

    public List<ChatMessage> getMessages(String sessionId) {
        List<ChatMessage> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray("/me/chat/sessions/" + ApiClient.q(sessionId) + "/messages", ApiClient.Auth.USER))) {
            list.add(message(o, sessionId));
        }
        return list;
    }

    /** Envoie la question : le serveur l'enregistre, l'analyse et crée l'alerte si besoin. */
    public AskResult ask(String sessionId, String text) {
        JSONObject r = api.postObject("/me/chat/sessions/" + ApiClient.q(sessionId) + "/messages",
                Json.obj("text", text), ApiClient.Auth.USER);
        AskResult out = new AskResult();
        out.question = message(r.optJSONObject("message"), sessionId);
        JSONObject a = r.optJSONObject("analysis");
        Analysis an = new Analysis();
        an.kind = Json.str(a, "kind");
        an.severity = Json.str(a, "severity");
        an.language = Json.str(a, "language");
        an.replyLanguage = Json.str(a, "reply_language");
        an.topic = Json.str(a, "topic");
        an.contentId = Json.str(a, "content_id");
        an.contentTitle = Json.str(a, "content_title");
        an.contentLanguage = Json.str(a, "content_language");
        an.excerpt = Json.str(a, "excerpt");
        an.safetyEventCreated = Json.bool(a, "safety_event_created", false);
        out.analysis = an;
        return out;
    }

    /** Enregistre la réponse rédigée par l'appli ; renvoie son identifiant. */
    public String addReply(ChatMessage reply, int latencyMs) {
        JSONObject r = api.postObject("/me/chat/sessions/" + ApiClient.q(reply.sessionId) + "/replies", Json.obj(
                "text", reply.text, "language", reply.language, "topic_tag", reply.topicTag,
                "content_id", reply.contentId, "distress", reply.distress, "latency_ms", latencyMs), ApiClient.Auth.USER);
        reply.messageId = Json.str(r, "message_id");
        reply.timestamp = Json.str(r, "timestamp");
        return reply.messageId;
    }

    public void setFeedback(String messageId, int rating) {
        if (rating < 1 || rating > 5) throw new IllegalArgumentException("Note entre 1 et 5");
        api.put("/me/chat/messages/" + ApiClient.q(messageId) + "/feedback", Json.obj("rating", rating), ApiClient.Auth.USER);
    }

    private static ChatMessage message(JSONObject o, String sessionId) {
        ChatMessage m = new ChatMessage();
        m.messageId = Json.str(o, "message_id");
        m.sessionId = sessionId;
        m.role = Json.str(o, "role");
        m.text = Json.str(o, "text");
        m.timestamp = Json.str(o, "timestamp");
        m.contentId = Json.str(o, "content_id");
        m.contentTitle = Json.str(o, "content_title");
        m.topicTag = Json.str(o, "topic_tag");
        m.distress = Json.bool(o, "distress", false);
        m.feedback = Json.integer(o, "feedback");
        m.language = Json.str(o, "language");
        return m;
    }
}
