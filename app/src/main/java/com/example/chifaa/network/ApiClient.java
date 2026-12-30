package com.example.chifaa.network;

import android.content.Context;

import com.example.chifaa.BuildConfig;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Client HTTPS de l'API CHIFAA (section 6 : HTTPS, jetons à durée limitée).
 *
 *  - HTTPS uniquement, avec ÉPINGLAGE du certificat du serveur (assets/chifaa_api_cert.pem,
 *    copié automatiquement au premier lancement du serveur) : aucune autre autorité n'est acceptée.
 *  - Jeton d'accès envoyé dans l'en-tête Authorization ; s'il a expiré (401), le client
 *    le renouvelle une fois avec le jeton de renouvellement, puis rejoue la requête.
 *  - Appels BLOQUANTS : à lancer hors du fil d'affichage (voir Async).
 */
public final class ApiClient {

    public enum Auth { NONE, USER, STAFF }

    public static final String CERT_ASSET = "chifaa_api_cert.pem";
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 20000;

    private static volatile ApiClient instance;
    private static final Object REFRESH_LOCK = new Object();

    private final Context context;
    private final String baseUrl;
    private SSLSocketFactory socketFactory;

    private ApiClient(Context context, String baseUrl) {
        this.context = context.getApplicationContext();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    public static ApiClient get(Context context) {
        if (instance == null) {
            synchronized (ApiClient.class) {
                if (instance == null) instance = new ApiClient(context, BuildConfig.API_BASE_URL);
            }
        }
        return instance;
    }

    public String baseUrl() {
        return baseUrl;
    }

    // ------------------------------------------------------------- raccourcis

    public JSONObject getObject(String path, Auth auth) { return (JSONObject) call("GET", path, null, auth); }
    public JSONArray getArray(String path, Auth auth) { return (JSONArray) call("GET", path, null, auth); }
    public Object post(String path, JSONObject body, Auth auth) { return call("POST", path, body, auth); }
    public JSONObject postObject(String path, JSONObject body, Auth auth) { return (JSONObject) call("POST", path, body, auth); }
    public Object put(String path, JSONObject body, Auth auth) { return call("PUT", path, body, auth); }
    public Object patch(String path, JSONObject body, Auth auth) { return call("PATCH", path, body, auth); }
    public Object delete(String path, Auth auth) { return call("DELETE", path, null, auth); }

    /** Encode un paramètre d'URL. */
    public static String q(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    // ----------------------------------------------------------------- appel

    /**
     * @return JSONObject, JSONArray, ou null (204 / 304)
     * @throws ApiException erreur de l'API (status >= 400) ou réseau (status 0)
     */
    public Object call(String method, String path, JSONObject body, Auth auth) {
        try {
            return send(method, path, body, auth);
        } catch (ApiException e) {
            // Jeton d'accès expiré (ou pas encore obtenu après un redémarrage) : renouvellement puis nouvel essai
            boolean renewable = e.status == 401 && ("token_expired".equals(e.code) || "missing_token".equals(e.code));
            if (renewable && auth != Auth.NONE) {
                refreshTokens(auth == Auth.USER ? TokenStore.Account.USER : TokenStore.Account.STAFF);
                return send(method, path, body, auth);
            }
            throw e;
        }
    }

    private Object send(String method, String path, JSONObject body, Auth auth) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(baseUrl + path).openConnection();
            if (!(c instanceof HttpsURLConnection)) {
                throw new ApiException(-1, "https_required", "Connexion non chiffrée refusée", null);
            }
            ((HttpsURLConnection) c).setSSLSocketFactory(sslFactory());
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setUseCaches(false);
            // HttpURLConnection ne connaît pas PATCH : le serveur accepte l'en-tête de substitution
            if ("PATCH".equals(method)) {
                c.setRequestMethod("POST");
                c.setRequestProperty("X-HTTP-Method-Override", "PATCH");
            } else {
                c.setRequestMethod(method);
            }
            c.setRequestProperty("Accept", "application/json");
            if (auth != Auth.NONE) {
                String token = TokenStore.access(auth == Auth.USER ? TokenStore.Account.USER : TokenStore.Account.STAFF);
                if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null || "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method)) {
                byte[] bytes = (body == null ? "{}" : body.toString()).getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = c.getResponseCode();
            String text = read(status >= 400 ? c.getErrorStream() : c.getInputStream());
            if (status >= 400) throw error(status, text);
            if (status == 204 || status == 304 || text.isEmpty()) return null;
            return new JSONTokener(text).nextValue();
        } catch (ApiException e) {
            throw e;
        } catch (IOException e) {
            throw ApiException.network(e);
        } catch (JSONException e) {
            throw new ApiException(-1, "invalid_response", "Réponse du serveur illisible", null);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream is = in; ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = is.read(b)) > 0) buf.write(b, 0, n);
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static ApiException error(int status, String text) {
        try {
            JSONObject o = new JSONObject(text);
            return new ApiException(status, o.optString("error", "http_" + status),
                    o.optString("message", ""), o.optJSONObject("details"));
        } catch (JSONException e) {
            return new ApiException(status, "http_" + status, text, null);
        }
    }

    // ----------------------------------------------------- renouvellement

    /** Échange le jeton de renouvellement contre une nouvelle paire ; sinon la session est fermée. */
    private void refreshTokens(TokenStore.Account account) {
        synchronized (REFRESH_LOCK) {
            String refresh = TokenStore.refresh(context, account);
            if (refresh == null) {
                throw new ApiException(401, ApiException.SESSION_EXPIRED, "Session expirée", null);
            }
            try {
                JSONObject body = new JSONObject().put("refresh_token", refresh);
                JSONObject r = (JSONObject) send("POST", "/auth/refresh", body, Auth.NONE);
                TokenStore.save(context, account, r.getString("access_token"), r.getString("refresh_token"));
            } catch (ApiException e) {
                if (e.status == 401) TokenStore.clear(context, account);
                throw e.status == 401 ? new ApiException(401, ApiException.SESSION_EXPIRED, "Session expirée", null) : e;
            } catch (JSONException e) {
                throw new ApiException(-1, "invalid_response", "Réponse du serveur illisible", null);
            }
        }
    }

    /** Session ouverte au démarrage de l'appli : obtient un jeton d'accès à partir du jeton stocké. */
    public boolean resume(TokenStore.Account account) {
        if (TokenStore.access(account) != null) return true;
        if (!TokenStore.hasSession(context, account)) return false;
        refreshTokens(account);
        return true;
    }

    // ------------------------------------------------- épinglage du certificat

    private synchronized SSLSocketFactory sslFactory() {
        if (socketFactory != null) return socketFactory;
        try (InputStream in = context.getAssets().open(CERT_ASSET)) {
            Certificate cert = CertificateFactory.getInstance("X.509").generateCertificate(in);
            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            ks.load(null, null);
            ks.setCertificateEntry("chifaa-api", cert);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(ks);
            SSLContext ssl = SSLContext.getInstance("TLS");
            ssl.init(null, tmf.getTrustManagers(), null);
            socketFactory = ssl.getSocketFactory();
            return socketFactory;
        } catch (IOException e) {
            throw new ApiException(0, ApiException.CERTIFICATE_MISSING,
                    "Certificat du serveur absent : lancez le serveur puis recompilez l'application", null);
        } catch (Exception e) {
            throw new ApiException(-1, "tls_error", "Certificat du serveur invalide", null);
        }
    }
}
