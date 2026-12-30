package com.example.chifaa.network;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import com.example.chifaa.database.DatabaseHelper;
import com.example.chifaa.database.DbSchema;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Synchronisation de la COPIE HORS LIGNE (section 6) : fiches validées, annuaire, modules du jeu.
 * GET /catalog/sync?version=… : si rien n'a changé, le serveur répond 304 et rien n'est téléchargé.
 * Sinon la copie locale est remplacée en une transaction (tout ou rien).
 * Appelée au démarrage et à chaque retour du réseau (ChifaaApp).
 */
public final class CatalogSync {

    private static final String PREFS = "chifaa_sync";
    private static final String KEY_VERSION = "catalog_version";
    private static final String KEY_SYNCED_AT = "catalog_synced_at";
    private static final String KEY_HELP_EMERGENCY = "help_emergency";
    private static final String KEY_HELP_LISTENING = "help_listening_line";
    private static final Object LOCK = new Object();

    private CatalogSync() { }

    /** @return true si la copie locale a été mise à jour, false si elle était déjà à jour. */
    public static boolean sync(Context context) {
        synchronized (LOCK) {
            SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String version = prefs.getString(KEY_VERSION, "");
            JSONObject r = (JSONObject) ApiClient.get(context).call("GET",
                    "/catalog/sync?version=" + ApiClient.q(version), null, ApiClient.Auth.NONE);
            if (r == null) {   // 304 : déjà à jour
                prefs.edit().putLong(KEY_SYNCED_AT, System.currentTimeMillis()).apply();
                return false;
            }
            replaceLocalCopy(DatabaseHelper.getInstance(context).getWritableDatabase(), r);
            // Numéros d'aide saisis par l'équipe CHIFAA (absents tant qu'ils ne sont pas saisis)
            JSONObject help = r.optJSONObject("help");
            prefs.edit().putString(KEY_HELP_EMERGENCY, help == null ? null : Json.str(help, "emergency"))
                    .putString(KEY_HELP_LISTENING, help == null ? null : Json.str(help, "listening_line")).apply();
            prefs.edit().putString(KEY_VERSION, r.optString("version"))
                    .putLong(KEY_SYNCED_AT, System.currentTimeMillis()).apply();
            Log.i("CHIFAA", "Copie hors ligne synchronisée : " + r.optJSONArray("kb_items").length() + " fiches, "
                    + r.optJSONArray("organisations").length() + " services");
            return true;
        }
    }

    /** Synchronisation en arrière-plan (pas d'erreur affichée si le réseau manque). */
    public static void syncInBackground(Context context) {
        final Context app = context.getApplicationContext();
        Async.background(() -> sync(app));
    }

    /** Numéro d'urgence fourni par l'équipe CHIFAA, ou null s'il n'est pas encore saisi. */
    public static String emergencyNumber(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_HELP_EMERGENCY, null);
    }

    /** Ligne d'écoute fournie par l'équipe CHIFAA, ou null. */
    public static String listeningLine(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_HELP_LISTENING, null);
    }

    /** Date de la dernière synchronisation réussie (0 = jamais). */
    public static long lastSync(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_SYNCED_AT, 0);
    }

    static void replaceLocalCopy(SQLiteDatabase db, JSONObject r) {
        db.beginTransaction();
        try {
            db.delete(DbSchema.T_ORG_LANGUAGES, null, null);
            db.delete(DbSchema.T_ORGANISATIONS, null, null);
            db.delete(DbSchema.T_KB_ITEMS, null, null);
            db.delete(DbSchema.T_GAME_MODULES, null, null);

            JSONArray kb = r.optJSONArray("kb_items");
            for (int i = 0; kb != null && i < kb.length(); i++) {
                JSONObject k = kb.optJSONObject(i);
                ContentValues v = new ContentValues();
                for (String col : new String[]{"content_id", "clinical_reviewer", "superseded_by", "title", "topic",
                        "content_text", "language", "source_type", "source_reference", "evidence_level",
                        "local_applicability", "content_version", "approval_status", "review_date", "expiry_date"}) {
                    String s = Json.str(k, col);
                    if (s == null) v.putNull(col); else v.put(col, s);
                }
                v.put("is_fictional", Json.bool(k, "is_fictional", true) ? 1 : 0);
                db.insertOrThrow(DbSchema.T_KB_ITEMS, null, v);
            }

            JSONArray orgs = r.optJSONArray("organisations");
            for (int i = 0; orgs != null && i < orgs.length(); i++) {
                JSONObject o = orgs.optJSONObject(i);
                ContentValues v = new ContentValues();
                for (String col : new String[]{"org_id", "org_name", "service_type", "governorate", "contact_phone",
                        "address", "cost", "verified_date", "verification_method"}) {
                    String s = Json.str(o, col);
                    if (s == null) v.putNull(col); else v.put(col, s);
                }
                db.insertOrThrow(DbSchema.T_ORGANISATIONS, null, v);
                for (String lang : Json.strings(o.optJSONArray("languages"))) {
                    ContentValues l = new ContentValues();
                    l.put("org_id", Json.str(o, "org_id"));
                    l.put("language", lang);
                    db.insertOrThrow(DbSchema.T_ORG_LANGUAGES, null, l);
                }
            }

            JSONArray modules = r.optJSONArray("game_modules");
            for (int i = 0; modules != null && i < modules.length(); i++) {
                JSONObject m = modules.optJSONObject(i);
                ContentValues v = new ContentValues();
                v.put("module_id", Json.str(m, "module_id"));
                v.put("title", Json.str(m, "title"));
                v.put("topic", Json.str(m, "topic"));
                v.put("active", Json.bool(m, "active", true) ? 1 : 0);
                db.insertOrThrow(DbSchema.T_GAME_MODULES, null, v);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
