package com.example.chifaa.backoffice;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.chifaa.network.TokenStore;

/**
 * Session du personnel, SÉPARÉE de celle des utilisatrices.
 *
 * La vraie session est tenue par le serveur : jeton d'accès de 15 minutes et session fermée
 * après 15 minutes d'inactivité ; le blocage après 5 mots de passe faux est aussi côté serveur.
 * Ici, on garde seulement l'identifiant et le rôle pour l'affichage, et le même délai
 * d'inactivité pour revenir à la connexion sans attendre une réponse du serveur.
 * Le rôle affiché ne donne aucun droit : l'API revérifie le rôle à chaque requête.
 */
public class StaffSession {

    public static final long TIMEOUT_MS = 15 * 60 * 1000;

    private static final String PREFS = "chifaa_staff_session";
    private final Context context;
    private final SharedPreferences prefs;

    public StaffSession(Context context) {
        this.context = context.getApplicationContext();
        prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void login(String staffId, String role) {
        prefs.edit().putString("staff_id", staffId).putString("role", role)
                .putLong("last_activity", System.currentTimeMillis()).apply();
    }

    /** Efface la session locale et les jetons de l'équipe. */
    public void logout() {
        prefs.edit().remove("staff_id").remove("role").remove("last_activity").apply();
        TokenStore.clear(context, TokenStore.Account.STAFF);
    }

    /** Vraie si une session existe, a des jetons ET n'a pas dépassé 15 min d'inactivité. */
    public boolean isValid() {
        if (getStaffId() == null || !TokenStore.hasSession(context, TokenStore.Account.STAFF)) return false;
        long last = prefs.getLong("last_activity", 0);
        return System.currentTimeMillis() - last < TIMEOUT_MS;
    }

    /** Prolonge la session (appelé à chaque écran du back-office). */
    public void touch() {
        prefs.edit().putLong("last_activity", System.currentTimeMillis()).apply();
    }

    public String getStaffId() { return prefs.getString("staff_id", null); }

    public String getRole() { return prefs.getString("role", null); }

    /** Met à jour le rôle si l'administrateur l'a changé (relu auprès de l'API). */
    public void setRole(String role) { prefs.edit().putString("role", role).apply(); }
}
