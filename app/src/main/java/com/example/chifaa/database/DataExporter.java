package com.example.chifaa.database;

import android.content.Context;

import com.example.chifaa.network.ApiClient;
import com.example.chifaa.network.Json;
import com.example.chifaa.utils.DateUtils;
import com.example.chifaa.utils.ExportFormat;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Export « Mes données » (M7, portabilité) : le serveur rassemble toutes les données de
 * l'utilisatrice (santé seulement avec le consentement) et trace l'export ; l'appli produit
 * le fichier JSON ou CSV (ExportFormat).
 */
public class DataExporter {

    private final ApiClient api;

    public DataExporter(Context context) {
        api = ApiClient.get(context);
    }

    public String exportJson() {
        Export e = fetch("json");
        return ExportFormat.toJson(e.meta, e.sections);
    }

    public String exportCsv() {
        Export e = fetch("csv");
        return ExportFormat.toCsv(e.meta, e.sections);
    }

    static final class Export {
        final Map<String, String> meta = new LinkedHashMap<>();
        final Map<String, List<Map<String, String>>> sections = new LinkedHashMap<>();
    }

    private Export fetch(String format) {
        JSONObject r = api.getObject("/me/export?format=" + format, ApiClient.Auth.USER);
        return parse(r);
    }

    static Export parse(JSONObject r) {
        Export e = new Export();
        JSONObject meta = r.optJSONObject("meta");
        for (String k : keys(meta)) e.meta.put(k, Json.str(meta, k));
        for (JSONObject section : Json.objects(r.optJSONArray("sections"))) {
            List<Map<String, String>> rows = new ArrayList<>();
            for (JSONObject row : Json.objects(section.optJSONArray("rows"))) {
                Map<String, String> m = new LinkedHashMap<>();
                for (String k : keys(row)) m.put(k, Json.str(row, k));
                rows.add(m);
            }
            e.sections.put(Json.str(section, "name"), rows);
        }
        return e;
    }

    private static List<String> keys(JSONObject o) {
        List<String> list = new ArrayList<>();
        if (o == null) return list;
        Iterator<String> it = o.keys();
        while (it.hasNext()) list.add(it.next());
        return list;
    }

    public static String fileName(String extension) {
        return "chifaa_mes_donnees_" + DateUtils.todayUtc() + "." + extension;
    }
}
