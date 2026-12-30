package com.example.chifaa.network;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.chifaa.utils.CryptoUtils;

import java.util.Base64;

/**
 * Jetons de l'API.
 *  - Jeton d'accès (15 min) : en mémoire seulement.
 *  - Jeton de renouvellement : sur le téléphone, CHIFFRÉ avec une clé du Keystore Android
 *    (AES-256-GCM, CryptoUtils) : il n'est jamais stocké en clair.
 * Deux comptes possibles : l'utilisatrice et le membre de l'équipe (back-office).
 */
public final class TokenStore {

    public enum Account { USER, STAFF }

    private static final String PREFS = "chifaa_tokens";
    private static final Object LOCK = new Object();
    private static String userAccess;
    private static String staffAccess;

    private TokenStore() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(Account a) {
        return a == Account.USER ? "user_refresh" : "staff_refresh";
    }

    public static void save(Context c, Account a, String access, String refresh) {
        synchronized (LOCK) {
            if (a == Account.USER) userAccess = access; else staffAccess = access;
            String enc;
            try {
                enc = Base64.getEncoder().encodeToString(CryptoUtils.encrypt(refresh));
            } catch (Exception e) {
                throw new IllegalStateException("Chiffrement du jeton impossible", e);
            }
            prefs(c).edit().putString(key(a), enc).apply();
        }
    }

    public static String access(Account a) {
        synchronized (LOCK) {
            return a == Account.USER ? userAccess : staffAccess;
        }
    }

    public static String refresh(Context c, Account a) {
        String enc = prefs(c).getString(key(a), null);
        if (enc == null) return null;
        try {
            return CryptoUtils.decrypt(Base64.getDecoder().decode(enc));
        } catch (Exception e) {
            return null;   // clé du Keystore perdue : il faudra se reconnecter
        }
    }

    public static boolean hasSession(Context c, Account a) {
        return prefs(c).contains(key(a));
    }

    public static void clear(Context c, Account a) {
        synchronized (LOCK) {
            if (a == Account.USER) userAccess = null; else staffAccess = null;
            prefs(c).edit().remove(key(a)).apply();
        }
    }
}
