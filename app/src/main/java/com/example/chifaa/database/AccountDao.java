package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.SignupData;
import com.example.chifaa.models.UserProfile;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;
import com.example.chifaa.network.TokenStore;
import com.example.chifaa.utils.SessionManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * Compte de l'utilisatrice (M1, M2) via l'API.
 * Le téléphone n'est envoyé qu'au serveur, qui le chiffre et le hache ; il n'est jamais
 * stocké sur le téléphone. Appels bloquants : à lancer avec Async.
 */
public class AccountDao {

    /** Code SMS simulé reçu du serveur. */
    public static class Challenge {
        public String id;
        public String simulatedCode;   // affiché dans l'encadré « SMS simulé »
        public int expiresIn;
    }

    private final Context context;
    private final ApiClient api;

    public AccountDao(Context context) {
        this.context = context.getApplicationContext();
        this.api = ApiClient.get(context);
    }

    /** @param purpose "signup" (le numéro ne doit pas avoir de compte) ou "login" (il doit en avoir un) */
    public Challenge requestCode(String phone8, String purpose) {
        JSONObject r = api.postObject("/auth/otp", Json.obj("phone", phone8, "purpose", purpose), ApiClient.Auth.NONE);
        Challenge c = new Challenge();
        c.id = Json.str(r, "challenge_id");
        c.simulatedCode = Json.str(r, "simulated_code");
        c.expiresIn = Json.integer(r, "expires_in", 300);
        return c;
    }

    /** Inscription : crée le compte (profil, identité chiffrée, consentements) et ouvre la session. */
    public String signup(SignupData d, String challengeId, String code) {
        try {
            JSONObject consents = new JSONObject().put("service_at", d.serviceConsentAt);
            if (d.healthConsentAt != null) consents.put("health_at", d.healthConsentAt);
            if (d.surveyConsentAt != null) consents.put("survey_at", d.surveyConsentAt);
            JSONObject body = Json.obj(
                    "challenge_id", challengeId, "code", code,
                    "age_confirmed_18plus", d.ageConfirmed18plus,
                    "consents", consents,
                    "profile", Json.obj("age_band", d.ageBand, "governorate", d.governorate,
                            "preferred_language", d.preferredLanguage),
                    "display_name", d.displayName);
            return openSession(api.postObject("/auth/signup", body, ApiClient.Auth.NONE));
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** Connexion avec le code SMS : ouvre la session. */
    public String login(String challengeId, String code) {
        return openSession(api.postObject("/auth/login", Json.obj("challenge_id", challengeId, "code", code), ApiClient.Auth.NONE));
    }

    private String openSession(JSONObject r) {
        String pid = Json.str(r, "user_pid");
        TokenStore.save(context, TokenStore.Account.USER, Json.str(r, "access_token"), Json.str(r, "refresh_token"));
        new SessionManager(context).login(pid);
        return pid;
    }

    /** Déconnexion : la session est fermée sur le serveur, puis sur le téléphone. */
    public void logout() {
        String refresh = TokenStore.refresh(context, TokenStore.Account.USER);
        try {
            if (refresh != null) api.post("/auth/logout", Json.obj("refresh_token", refresh), ApiClient.Auth.NONE);
        } finally {
            new SessionManager(context).logout();
        }
    }

    /** Profil + prénom (déchiffré par le serveur pour elle seule) + consentements actifs. */
    public UserProfile getProfile() {
        JSONObject r = api.getObject("/me", ApiClient.Auth.USER);
        UserProfile p = new UserProfile();
        p.userPid = Json.str(r, "user_pid");
        p.ageBand = Json.str(r, "age_band");
        p.governorate = Json.str(r, "governorate");
        p.preferredLanguage = Json.str(r, "preferred_language");
        p.registrationDate = Json.str(r, "registration_date");
        p.displayName = Json.str(r, "display_name");
        p.givenConsents = Json.strings(r.optJSONArray("given_consents"));
        return p;
    }

    /** @param displayName prénom facultatif (null = l'effacer) ; chiffré par le serveur. */
    public void updateProfile(String ageBand, String governorate, String preferredLanguage, String displayName) {
        api.patch("/me/profile", Json.obj("age_band", ageBand, "governorate", governorate,
                "preferred_language", preferredLanguage, "display_name", displayName), ApiClient.Auth.USER);
    }

    public List<String> getGivenConsents() {
        return getProfile().givenConsents;
    }

    public boolean hasConsent(String purpose) {
        return getGivenConsents().contains(purpose);
    }
}
