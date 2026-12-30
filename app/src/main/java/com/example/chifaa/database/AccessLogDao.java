package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.models.AccessLogEntry;
import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Journal d'accès (B6). Les entrées sont écrites AUTOMATIQUEMENT par le serveur à chaque
 * consultation ou action sensible ; la table est en ajout seul. L'appli ne fait que lire.
 */
public class AccessLogDao {

    public static final int LIST_LIMIT = 300;
    public static final String READ = "Read", EXPORT = "Export", EDIT = "Edit", DELETE = "Delete";
    public static final String SAFETY = "Safety follow-up", SUPPORT = "Support", ANALYSIS = "Analysis",
            MAINTENANCE = "Maintenance", AUDIT = "Audit", OTHER = "Other";

    private final ApiClient api;

    public AccessLogDao(Context context) {
        api = ApiClient.get(context);
    }

    /** 300 dernières lignes (filtre facultatif par action et mot-clé). */
    public List<AccessLogEntry> list(String action, String keyword) {
        StringBuilder path = new StringBuilder("/admin/access-log?");
        if (action != null) path.append("action=").append(ApiClient.q(action)).append('&');
        if (keyword != null && !keyword.trim().isEmpty()) path.append("q=").append(ApiClient.q(keyword.trim()));
        List<AccessLogEntry> list = new ArrayList<>();
        for (JSONObject o : Json.objects(api.getArray(path.toString(), ApiClient.Auth.STAFF))) {
            AccessLogEntry e = new AccessLogEntry();
            e.logId = Json.str(o, "log_id");
            e.staffId = Json.str(o, "staff_id");
            e.table = Json.str(o, "table_name");
            e.recordRef = Json.str(o, "record_ref");
            e.action = Json.str(o, "action");
            e.purpose = Json.str(o, "purpose");
            e.accessedAt = Json.str(o, "accessed_at");
            list.add(e);
        }
        return list;
    }
}
