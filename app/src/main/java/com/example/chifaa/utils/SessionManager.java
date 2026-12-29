package com.example.chifaa.utils;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.chifaa.network.TokenStore;

/**
 * Session de l'utilisatrice sur le téléphone.
 *  - le pseudonyme (user_pid) sert seulement à l'affichage ;
 *  - l'accès aux données passe par les jetons de l'API (TokenStore, jeton chiffré) :
 *    c'est le SERVEUR qui sait à qui appartient chaque donnée.
 */
public class SessionManager {

    private static final String PREFS_NAME = "chifaa_prefs";
    private static final String KEY_ONBOARDING_DONE = "onboarding_done";
    private static final String KEY_USER_PID = "user_pid";

    private final Context context;
    private final SharedPreferences prefs;

    public SessionManager(Context context) {
        this.context = context.getApplicationContext();
        prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ Onboarding

    public boolean isOnboardingDone() {
        return prefs.getBoolean(KEY_ONBOARDING_DONE, false);
    }

    public void setOnboardingDone(boolean done) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply();
    }

    // --------------------------------------------------------------- Session

    public void login(String userPid) {
        prefs.edit().putString(KEY_USER_PID, userPid).apply();
    }

    public void logout() {
        prefs.edit().remove(KEY_USER_PID).apply();
        TokenStore.clear(context, TokenStore.Account.USER);
    }

    /** Connectée = pseudonyme connu ET jeton de renouvellement présent. */
    public boolean isLoggedIn() {
        return getUserPid() != null && TokenStore.hasSession(context, TokenStore.Account.USER);
    }

    public String getUserPid() {
        return prefs.getString(KEY_USER_PID, null);
    }
}
