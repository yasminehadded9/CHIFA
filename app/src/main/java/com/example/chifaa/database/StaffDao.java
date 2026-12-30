package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.StaffHome;
import com.example.chifaa.models.StaffMember;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;
import com.example.chifaa.network.TokenStore;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Équipe CHIFAA (B1) via l'API : connexion (mot de passe bcrypt vérifié par le serveur +
 * double authentification simulée), comptes et rôles.
 * Le serveur bloque un compte 5 minutes après 5 mots de passe faux et ferme la session
 * après 15 minutes d'inactivité.
 */
public class StaffDao {

    private final Context context;
    private final ApiClient api;

    public StaffDao(Context context) {
        this.context = context.getApplicationContext();
        api = ApiClient.get(context);
    }

    // ------------------------------------------------------------ connexion

    /** Vrai s'il n'existe encore aucun administrateur actif (premier lancement). */
    public boolean setupNeeded() {
        return Json.bool(api.getObject("/auth/staff/setup", ApiClient.Auth.NONE), "setup_needed", false);
    }

    /** Crée le premier administrateur (refusé par le serveur s'il en existe déjà un). */
    public StaffMember setupAdmin(String login, String password) {
        return member(api.postObject("/auth/staff/setup", Json.obj("login", login, "password", password), ApiClient.Auth.NONE));
    }

    /** Étape 1 : mot de passe. Renvoie le défi de double authentification (code simulé). */
    public AccountDao.Challenge login(String login, String password) {
        JSONObject r = api.postObject("/auth/staff/login", Json.obj("login", login, "password", password), ApiClient.Auth.NONE);
        AccountDao.Challenge c = new AccountDao.Challenge();
        c.id = Json.str(r, "challenge_id");
        c.simulatedCode = Json.str(r, "simulated_code");
        c.expiresIn = Json.integer(r, "expires_in", 300);
        return c;
    }

    /** Étape 2 : code de double authentification -> session de l'équipe (jetons). */
    public StaffMember verifyMfa(String challengeId, String code) {
        JSONObject r = api.postObject("/auth/staff/mfa", Json.obj("challenge_id", challengeId, "code", code), ApiClient.Auth.NONE);
        TokenStore.save(context, TokenStore.Account.STAFF, Json.str(r, "access_token"), Json.str(r, "refresh_token"));
        return member(r);
    }

    /** Compte connecté, rôle relu dans la base (un administrateur a pu le changer). */
    public StaffMember me() {
        return member(api.getObject("/admin/me", ApiClient.Auth.STAFF));
    }

    public void logout() {
        String refresh = TokenStore.refresh(context, TokenStore.Account.STAFF);
        try {
            if (refresh != null) api.post("/auth/logout", Json.obj("refresh_token", refresh), ApiClient.Auth.NONE);
        } finally {
            TokenStore.clear(context, TokenStore.Account.STAFF);
        }
    }

    // ------------------------------------------------------------- comptes

    public List<StaffMember> list() {
        List<StaffMember> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray("/admin/staff", ApiClient.Auth.STAFF))) list.add(member(o));
        return list;
    }

    /** @throws com.example.chifaa.network.ApiException login_taken (409), weak_password (400) */
    public StaffMember create(String role, String login, String password) {
        return member(api.postObject("/admin/staff", Json.obj("role", role, "login", login, "password", password), ApiClient.Auth.STAFF));
    }

    /** Jamais de suppression : désactivation (sessions fermées immédiatement par le serveur). */
    public void setActive(String staffId, boolean active) {
        api.patch("/admin/staff/" + ApiClient.q(staffId), Json.obj("active", active), ApiClient.Auth.STAFF);
    }

    // ------------------------------------------------- profil (libre-service)

    /**
     * Chaque membre change LUI-MÊME son mot de passe (l'administrateur ne le peut pas).
     * @throws com.example.chifaa.network.ApiException wrong_current_password, weak_password, same_password (400)
     */
    public void changePassword(String current, String next) {
        api.post("/admin/me/password", Json.obj("current_password", current, "new_password", next), ApiClient.Auth.STAFF);
    }

    // ------------------------------------------------- accueil et notifications

    /** Accueil adapté au rôle : chiffres, pastilles des tuiles, rappels, notifications. */
    public StaffHome home() {
        return parseHome(api.getObject("/admin/home", ApiClient.Auth.STAFF));
    }

    /** Marque toutes les notifications du membre comme lues. */
    public void markNotificationsRead() {
        api.post("/admin/notifications/read", new JSONObject(), ApiClient.Auth.STAFF);
    }

    static StaffHome parseHome(JSONObject o) {
        StaffHome h = new StaffHome();
        h.role = Json.str(o, "role");
        JSONObject c = o.optJSONObject("chart");
        if (c != null) {
            StaffHome.Chart ch = new StaffHome.Chart();
            ch.key = Json.str(c, "key");
            ch.value = Json.integer(c, "value", 0);
            org.json.JSONArray series = c.optJSONArray("series");
            for (int i = 0; series != null && i < series.length(); i++) ch.series.add(series.optInt(i));
            ch.delta = c.isNull("delta") || !c.has("delta") ? null : c.optInt("delta");
            ch.avgDays = Json.number(c, "avg_days");
            ch.staffActive = c.has("staff_active") && !c.isNull("staff_active") ? c.optInt("staff_active") : null;
            for (JSONObject x : Json.objects(c.optJSONArray("chips"))) {
                StaffHome.Chip chip = new StaffHome.Chip();
                chip.key = Json.str(x, "key");
                chip.value = Json.number(x, "value");
                ch.chips.add(chip);
            }
            h.chart = ch;
        }
        JSONObject t = o.optJSONObject("todo");
        if (t != null) {
            h.todo = new StaffHome.Todo();
            h.todo.kind = Json.str(t, "kind");
            h.todo.count = Json.integer(t, "count", 0);
            h.todo.refId = Json.str(t, "ref_id");
        }
        for (JSONObject x : Json.objects(o.optJSONArray("stats"))) h.stats.add(stat(x));
        JSONObject b = o.optJSONObject("badges");
        if (b != null) {
            java.util.Iterator<String> keys = b.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                h.badges.put(k, b.optInt(k, 0));
            }
        }
        for (JSONObject x : Json.objects(o.optJSONArray("reminders"))) {
            StaffHome.Reminder r = new StaffHome.Reminder();
            r.kind = Json.str(x, "kind");
            r.count = Json.integer(x, "count", 0);
            h.reminders.add(r);
        }
        for (JSONObject x : Json.objects(o.optJSONArray("latest"))) {
            StaffHome.Alert a = new StaffHome.Alert();
            a.eventId = Json.str(x, "event_id");
            a.severity = Json.str(x, "severity");
            a.triggerType = Json.str(x, "trigger_type");
            a.status = Json.str(x, "status");
            a.flaggedAt = Json.str(x, "flagged_at");
            a.reviewerId = Json.str(x, "reviewer_id");
            h.latest.add(a);
        }
        if (o.optJSONArray("kpis") != null) {
            h.kpis = new ArrayList<>();
            for (JSONObject x : Json.objects(o.optJSONArray("kpis"))) {
                StaffHome.Stat st = stat(x);
                st.masked = !Json.bool(x, "group_size_ok", true);
                st.tone = "info";
                h.kpis.add(st);
            }
        }
        for (JSONObject x : Json.objects(o.optJSONArray("notifications"))) {
            StaffHome.Notification n = new StaffHome.Notification();
            n.id = Json.str(x, "id");
            n.kind = Json.str(x, "kind");
            n.refId = Json.str(x, "ref_id");
            n.detail = Json.str(x, "detail");
            n.createdAt = Json.str(x, "created_at");
            n.read = Json.bool(x, "read", false);
            h.notifications.add(n);
        }
        h.unread = Json.integer(o, "unread", 0);
        return h;
    }

    private static StaffHome.Stat stat(JSONObject x) {
        StaffHome.Stat st = new StaffHome.Stat();
        st.key = Json.str(x, "key");
        st.value = Json.number(x, "value");
        st.tone = Json.str(x, "tone");
        return st;
    }

    static StaffMember member(JSONObject o) {
        StaffMember m = new StaffMember();
        m.staffId = Json.str(o, "staff_id");
        m.login = Json.str(o, "login");
        m.role = Json.str(o, "role");
        m.mfaEnabled = Json.bool(o, "mfa_enabled", true);
        m.active = Json.bool(o, "active", true);
        m.createdAt = Json.str(o, "created_at");
        return m;
    }
}
