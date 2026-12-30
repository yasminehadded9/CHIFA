package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.SafetyEvent;
import com.example.chifaa.models.StaffMember;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * File des événements de sécurité (B3) via l'API. Le serveur trie par gravité, applique les
 * transitions autorisées (Open -> In progress -> Resolved -> Closed, réouverture possible) et
 * journalise chaque consultation et chaque action (motif « Safety follow-up »).
 */
public class SafetyDao {

    public static final String FILTER_ACTIVE = "active";

    private final ApiClient api;

    public SafetyDao(Context context) {
        api = ApiClient.get(context);
    }

    /** @param status FILTER_ACTIVE, un statut, ou null (tous) ; @param reviewer code ou null */
    public List<SafetyEvent> list(String status, String reviewer) {
        StringBuilder path = new StringBuilder("/admin/safety?");
        if (status != null) path.append("status=").append(ApiClient.q(status)).append('&');
        if (reviewer != null) path.append("reviewer=").append(ApiClient.q(reviewer));
        List<SafetyEvent> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray(path.toString(), ApiClient.Auth.STAFF))) list.add(event(o));
        return list;
    }

    public int countActive() {
        return list(FILTER_ACTIVE, null).size();
    }

    /** Détail (la consultation est journalisée par le serveur) avec le SEUL message déclencheur. */
    public SafetyEvent get(String eventId) {
        JSONObject o = api.getObject("/admin/safety/" + ApiClient.q(eventId), ApiClient.Auth.STAFF);
        SafetyEvent e = event(o);
        JSONObject trig = o.optJSONObject("triggering_message");
        if (trig != null) {
            e.triggerText = Json.str(trig, "text");
            e.triggerLanguage = Json.str(trig, "language");
        }
        return e;
    }

    public List<StaffMember> referents() {
        List<StaffMember> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray("/admin/safety/referents", ApiClient.Auth.STAFF))) {
            list.add(StaffDao.member(o));
        }
        return list;
    }

    public void assign(String eventId, String reviewerId) {
        api.post("/admin/safety/" + ApiClient.q(eventId) + "/assign", Json.obj("reviewer_id", reviewerId), ApiClient.Auth.STAFF);
    }

    public void resolve(String eventId, String action, String orgId, String outcome) {
        api.post("/admin/safety/" + ApiClient.q(eventId) + "/resolve",
                Json.obj("action_taken", action, "org_id", orgId, "referral_outcome", outcome), ApiClient.Auth.STAFF);
    }

    public void updateOutcome(String eventId, String outcome) {
        api.put("/admin/safety/" + ApiClient.q(eventId) + "/outcome", Json.obj("referral_outcome", outcome), ApiClient.Auth.STAFF);
    }

    public void changeStatus(String eventId, String newStatus) {
        api.post("/admin/safety/" + ApiClient.q(eventId) + "/status", Json.obj("status", newStatus), ApiClient.Auth.STAFF);
    }

    static SafetyEvent event(JSONObject o) {
        SafetyEvent e = new SafetyEvent();
        e.eventId = Json.str(o, "event_id");
        e.userPid = Json.str(o, "user_pid");
        e.sessionId = Json.str(o, "session_id");
        e.reviewerId = Json.str(o, "reviewer_id");
        e.orgId = Json.str(o, "org_id");
        e.orgName = Json.str(o, "org_name");
        e.triggerType = Json.str(o, "trigger_type");
        e.severity = Json.str(o, "severity");
        e.actionTaken = Json.str(o, "action_taken");
        e.status = Json.str(o, "status");
        e.flaggedAt = Json.str(o, "flagged_at");
        e.resolvedAt = Json.str(o, "resolved_at");
        e.referralOutcome = Json.str(o, "referral_outcome");
        return e;
    }
}
