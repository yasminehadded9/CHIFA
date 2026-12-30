package com.example.chifaa.network;

import org.json.JSONObject;

/**
 * Erreur renvoyée par l'API (ou réseau injoignable).
 * code : code stable de l'API (ex. "health_consent_required"), ou "network_error".
 */
public class ApiException extends RuntimeException {

    public static final String NETWORK = "network_error";
    public static final String SESSION_EXPIRED = "session_expired";
    public static final String CERTIFICATE_MISSING = "certificate_missing";

    public final int status;          // code HTTP (0 = pas de réponse du serveur)
    public final String code;
    public final JSONObject details;  // facultatif (ex. attempts_left, retry_after)

    public ApiException(int status, String code, String message, JSONObject details) {
        super(message);
        this.status = status;
        this.code = code == null ? "unknown" : code;
        this.details = details;
    }

    public static ApiException network(Exception cause) {
        ApiException e = new ApiException(0, NETWORK, "Serveur injoignable", null);
        e.initCause(cause);
        return e;
    }

    /** Toute exception devient une ApiException (pour un affichage homogène). */
    public static ApiException wrap(Throwable t) {
        if (t instanceof ApiException) return (ApiException) t;
        ApiException e = new ApiException(-1, "client_error", t.getMessage(), null);
        e.initCause(t);
        return e;
    }

    public boolean isNetwork() { return status == 0; }
    public boolean is(String expected) { return code.equals(expected); }
    /**
     * Session fermée ou jeton refusé : il faut se reconnecter.
     * Un 401 de connexion (mauvais mot de passe, mauvais code) n'en est pas un.
     */
    public boolean isSessionExpired() {
        if (status != 401) return false;
        return !"bad_credentials".equals(code);
    }

    public int detailInt(String key, int fallback) {
        return details == null ? fallback : details.optInt(key, fallback);
    }

    public String detailString(String key) {
        return details == null || details.isNull(key) ? null : details.optString(key, null);
    }
}
